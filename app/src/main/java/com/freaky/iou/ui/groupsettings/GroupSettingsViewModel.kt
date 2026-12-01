package com.freaky.iou.ui.groupsettings

import androidx.compose.foundation.text.input.clearText
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.freaky.iou.ui.data.Database
import com.freaky.iou.ui.data.models.User
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds

class GroupSettingsViewModel(val groupId: UUID) : ViewModel() {

    var state: GroupSettingsState by mutableStateOf(GroupSettingsState())
        private set

    var searchResults by mutableStateOf<List<User>>(emptyList())
        private set

    var isSearching by mutableStateOf(false)
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    @OptIn(FlowPreview::class)
    fun refresh() {
        viewModelScope.launch {
            val groupDeferred = async { Database.getGroupData(groupId) }
            val membersDeferred = async { Database.getUsersInGroup(groupId) }

            groupDeferred.await().onSuccess { group ->
                state.groupNameState.setTextAndPlaceCursorAtEnd(group.name)
            }

            membersDeferred.await().onSuccess { users ->
                state = state.copy(members = users)
            }

            snapshotFlow { state.usernameState.text.toString() }.debounce(300.milliseconds)
                .distinctUntilChanged().collectLatest { query ->
                    searchUsers(query)
                }
        }
    }

    suspend fun onSaveClicked(goBack: () -> Unit) {
        Database.updateGroup(groupId, state.groupNameState.text.toString())

        Database.getUsersInGroup(groupId).onSuccess { currentDbUsers ->
            val currentMemberIds = state.members.map { it.id }.toSet()
            val dbUserIds = currentDbUsers.map { it.id }.toSet()

            currentDbUsers.filter { it.id !in currentMemberIds }
                .forEach { Database.removeUserFromGroup(groupId, it.id) }

            state.members.filter { it.id !in dbUserIds }
                .forEach { Database.addUserToGroup(groupId, it.id) }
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

        Database.searchUsersByUsername(trimmed).onSuccess { users ->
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
        state = state.copy(
            members = state.members - member
        )
    }

    suspend fun onDeleteGroupClicked(goHome: () -> Unit) {
        Database.deleteGroup(groupId)
        goHome()
    }

}