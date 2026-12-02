package com.freaky.iou.ui.home

import android.app.Application
import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.freaky.iou.ui.data.AppDatabase
import com.freaky.iou.ui.data.Database
import com.freaky.iou.ui.offline.GroupUser
import com.freaky.iou.ui.offline.PendingRequest
import com.freaky.iou.ui.offline.SyncAction
import com.freaky.iou.ui.offline.SyncWorker
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONObject

class HomeViewModel(application: Application) : AndroidViewModel(application) {
    private val appDb = AppDatabase.getInstance(application)

    var state by mutableStateOf(HomeState())
        private set

    init {
        observeCache()
        loadGroups()
        syncFcmToken()
    }

    private fun observeCache() {
        val uid = Database.currentUser?.uid
        val groupsFlow = if (uid != null) {
            appDb.groupDao().observeGroupsForUser(uid)
        } else {
            appDb.groupDao().observeAllGroups()
        }

        viewModelScope.launch {
            groupsFlow.collect { cachedGroups ->
                state = state.copy(groups = cachedGroups)
            }
        }
    }

    fun syncFcmToken(context: Context? = null) {
        FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
            viewModelScope.launch {
                val result = Database.updateUserToken(token)
                if (result.isFailure && context != null) {
                    val payload = JSONObject().apply {
                        put("token", token)
                    }.toString()

                    appDb.pendingRequestDao().enqueue(
                        PendingRequest(
                            actionType = SyncAction.UPDATE_FCM_TOKEN,
                            payload = payload
                        )
                    )
                    SyncWorker.enqueue(context)
                }
            }
        }
    }

    fun loadGroups() {
        viewModelScope.launch {
            val hasCache = state.groups.isNotEmpty()
            state = state.copy(isLoading = !hasCache, error = null)

            Database.getCurrentGroups().onSuccess { groups ->
                val creators = groups.map { it.creator }.filter { it.id.isNotBlank() }
                if (creators.isNotEmpty()) {
                    appDb.userDao().upsertAll(creators)
                }

                appDb.groupDao().upsertAll(groups)

                val uid = Database.currentUser?.uid
                if (uid != null) {
                    val freshIds = groups.map { it.id }.toSet()
                    val existingCached = appDb.groupDao().observeGroupsForUser(uid).first()

                    // Remove stale memberships if the user left or was removed from a group
                    existingCached
                        .filter { it.id !in freshIds }
                        .forEach { staleGroup ->
                            appDb.groupDao().removeUserFromGroup(staleGroup.id, uid)
                        }

                    appDb.groupDao().upsertGroupUsers(
                        groups.map { GroupUser(groupId = it.id, userId = uid) }
                    )
                }

                state = state.copy(isLoading = false)
            }.onFailure { throwable ->
                state = state.copy(
                    error = if (state.groups.isEmpty()) throwable.message else null,
                    isLoading = false
                )
            }
        }
    }
}