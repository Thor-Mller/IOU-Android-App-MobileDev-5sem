package com.freaky.iou.ui.groupsettings

import android.content.Context
import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.freaky.iou.ui.data.AppDatabase
import com.freaky.iou.ui.data.Database
import com.freaky.iou.ui.data.models.User
import com.freaky.iou.ui.offline.GroupUser
import com.freaky.iou.ui.offline.PendingRequest
import com.freaky.iou.ui.offline.SyncAction
import com.freaky.iou.ui.offline.SyncWorker
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds

@OptIn(FlowPreview::class)
class GroupSettingsViewModel(
    val groupId: UUID,
    private val appDb: AppDatabase
) : ViewModel() {

    var state: GroupSettingsState by mutableStateOf(GroupSettingsState())
        private set

    var searchResults by mutableStateOf<List<User>>(emptyList())
        private set

    var isSearching by mutableStateOf(false)
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    init {
        loadFromCache()

        // Keep search collection in init so ON_RESUME refresh() doesn't spawn duplicate collectors
        viewModelScope.launch {
            snapshotFlow { state.usernameState.text.toString() }
                .debounce(300.milliseconds)
                .distinctUntilChanged()
                .collectLatest { query ->
                    searchUsers(query)
                }
        }
    }

    private fun loadFromCache() {
        viewModelScope.launch {
            val cachedGroup = appDb.groupDao().observeGroup(groupId).firstOrNull()
            if (cachedGroup != null && state.groupNameState.text.isEmpty()) {
                state.groupNameState.setTextAndPlaceCursorAtEnd(cachedGroup.name)
            }

            val cachedMembers = appDb.groupDao().observeUsersInGroup(groupId).first()
            if (cachedMembers.isNotEmpty() && state.members.isEmpty()) {
                state = state.copy(members = cachedMembers)
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val groupDeferred = async { Database.getGroupData(groupId) }
            val membersDeferred = async { Database.getUsersInGroup(groupId) }

            groupDeferred.await().onSuccess { group ->
                appDb.groupDao().upsert(group)
                if (state.groupNameState.text.isEmpty()) {
                    state.groupNameState.setTextAndPlaceCursorAtEnd(group.name)
                }
            }

            membersDeferred.await().onSuccess { users ->
                appDb.userDao().upsertAll(users)
                appDb.groupDao().upsertGroupUsers(
                    users.map { GroupUser(groupId = groupId, userId = it.id) }
                )
                if (state.members.isEmpty()) {
                    state = state.copy(members = users)
                }
            }
        }
    }

    suspend fun onSaveClicked(context: Context, goBack: () -> Unit) {
        val newName = state.groupNameState.text.toString()
        val cachedGroup = appDb.groupDao().observeGroup(groupId).firstOrNull()
        val cachedMembers = appDb.groupDao().observeUsersInGroup(groupId).first()

        val currentMemberIds = state.members.map { it.id }.toSet()
        val cachedMemberIds = cachedMembers.map { it.id }.toSet()

        val removedUsers = cachedMembers.filter { it.id !in currentMemberIds }
        val addedUsers = state.members.filter { it.id !in cachedMemberIds }

        var queuedAny = false

        // 1. Update group name locally + queue sync if changed
        if (cachedGroup == null || cachedGroup.name != newName) {
            if (cachedGroup != null) {
                appDb.groupDao().upsert(cachedGroup.copy(name = newName))
            }

            val payload = JSONObject().apply {
                put("groupId", groupId.toString())
                put("name", newName)
            }.toString()

            appDb.pendingRequestDao().enqueue(
                PendingRequest(actionType = SyncAction.UPDATE_GROUP, payload = payload)
            )
            queuedAny = true
        }

        // 2. Remove members locally + queue sync
        removedUsers.forEach { user ->
            appDb.groupDao().removeUserFromGroup(groupId, user.id)

            val payload = JSONObject().apply {
                put("groupId", groupId.toString())
                put("userId", user.id)
            }.toString()

            appDb.pendingRequestDao().enqueue(
                PendingRequest(actionType = SyncAction.REMOVE_USER_FROM_GROUP, payload = payload)
            )
            queuedAny = true
        }

        // 3. Add members locally + queue sync
        if (addedUsers.isNotEmpty()) {
            appDb.userDao().upsertAll(addedUsers)
            appDb.groupDao().upsertGroupUsers(
                addedUsers.map { GroupUser(groupId = groupId, userId = it.id) }
            )

            addedUsers.forEach { user ->
                val payload = JSONObject().apply {
                    put("groupId", groupId.toString())
                    put("userId", user.id)
                }.toString()

                appDb.pendingRequestDao().enqueue(
                    PendingRequest(actionType = SyncAction.ADD_USER_TO_GROUP, payload = payload)
                )
                queuedAny = true
            }
        }

        if (queuedAny) {
            SyncWorker.enqueue(context)
        }

        goBack()
    }

    private suspend fun searchUsers(query: String) {
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            searchResults = emptyList()
            isSearching = false
            return
        }

        isSearching = true
        errorMessage = null

        val existingIds = state.members.map { it.id }.toSet()
        val currentUid = Database.currentUser?.uid

        Database.searchUsersByUsername(trimmed).onSuccess { users ->
            appDb.userDao().upsertAll(users)
            searchResults = users.filter { it.id !in existingIds && it.id != currentUid }
        }.onFailure {
            // Offline fallback: search users already cached from other groups
            val cachedMatches = appDb.userDao().observeAllUsers().first().filter { user ->
                user.id !in existingIds &&
                        user.id != currentUid &&
                        user.username.contains(trimmed, ignoreCase = true)
            }
            searchResults = cachedMatches
            if (cachedMatches.isEmpty()) {
                errorMessage = "Offline — only previously seen users can be searched"
            }
        }

        isSearching = false
    }

    fun onAddMember(member: User) {
        if (state.members.any { it.id == member.id }) return

        state = state.copy(members = state.members + member)
        state.usernameState.clearText()
        searchResults = emptyList()
        errorMessage = null
    }

    fun removeMember(member: User) {
        state = state.copy(
            members = state.members - member
        )
    }

    suspend fun onDeleteGroupClicked(context: Context, goHome: () -> Unit) {
        appDb.groupDao().deleteById(groupId)

        val payload = JSONObject().apply {
            put("groupId", groupId.toString())
        }.toString()

        appDb.pendingRequestDao().enqueue(
            PendingRequest(actionType = SyncAction.DELETE_GROUP, payload = payload)
        )
        SyncWorker.enqueue(context)

        goHome()
    }
}