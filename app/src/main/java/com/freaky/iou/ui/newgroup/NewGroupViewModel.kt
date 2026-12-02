package com.freaky.iou.ui.newgroup

import android.app.Application
import androidx.compose.foundation.text.input.clearText
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.freaky.iou.ui.data.AppDatabase
import com.freaky.iou.ui.data.Database
import com.freaky.iou.ui.data.models.Group
import com.freaky.iou.ui.data.models.User
import com.freaky.iou.ui.offline.GroupUser
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds

@OptIn(FlowPreview::class)
class NewGroupViewModel(application: Application) : AndroidViewModel(application) {
    private val appDb = AppDatabase.getInstance(application)

    var state by mutableStateOf(NewGroupState())
        private set

    var searchResults by mutableStateOf<List<User>>(emptyList())
        private set

    var isSearching by mutableStateOf(false)
        private set

    var isCreating by mutableStateOf(false)
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    val isFormValid: Boolean by derivedStateOf {
        state.groupNameState.text.isNotBlank() && state.members.isNotEmpty() && !isCreating
    }

    init {
        viewModelScope.launch {
            snapshotFlow { state.usernameState.text.toString() }
                .debounce(300.milliseconds)
                .distinctUntilChanged()
                .collectLatest { query ->
                    searchUsers(query)
                }
        }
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

        Database.searchUsersByUsername(trimmed).onSuccess { users ->
            appDb.userDao().upsertAll(users)
            val existingIds = state.members.map { it.id }.toSet()
            val currentUid = Database.currentUser?.uid
            searchResults = users.filter { it.id !in existingIds && it.id != currentUid }
        }.onFailure { error ->
            errorMessage = error.message ?: "Failed to search users"
            searchResults = emptyList()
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
        state = state.copy(members = state.members - member)
    }

    fun createGroup(onSuccess: (UUID) -> Unit) {
        val groupName = state.groupNameState.text.toString().trim()
        if (groupName.isBlank() || state.members.isEmpty() || isCreating) return

        viewModelScope.launch {
            isCreating = true
            errorMessage = null

            val currentUid = Database.currentUser?.uid
            if (currentUid == null) {
                errorMessage = "You must be signed in to create a group."
                isCreating = false
                return@launch
            }

            Database.createGroup(groupName).onSuccess { groupId ->
                // Do NOT add currentUid remotely — CreateGroup already inserts you!
                val otherMembers = state.members
                    .filter { it.id != currentUid }
                    .distinctBy { it.id }

                val addResults = otherMembers.map { member ->
                    Database.addUserToGroup(groupId = groupId, userId = member.id)
                }

                val failed = addResults.firstOrNull { it.isFailure }
                if (failed != null) {
                    errorMessage = failed.exceptionOrNull()?.message ?: "Failed to add some members"
                } else {
                    // Cache group, creator, and member links in Room for immediate offline availability
                    val creator = Database.getCurrentUser().getOrNull()
                        ?: appDb.userDao().getUserById(currentUid)
                        ?: User(id = currentUid)

                    val allMembers = (otherMembers + creator).distinctBy { it.id }

                    appDb.userDao().upsertAll(allMembers)
                    appDb.groupDao().upsert(
                        Group(
                            id = groupId,
                            name = groupName,
                            creator = creator
                        )
                    )
                    appDb.groupDao().upsertGroupUsers(
                        allMembers.map { GroupUser(groupId = groupId, userId = it.id) }
                    )

                    onSuccess(groupId)
                }
            }.onFailure { error ->
                errorMessage = error.message ?: "Failed to create group"
            }

            isCreating = false
        }
    }
}