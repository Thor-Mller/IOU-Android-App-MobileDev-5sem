package com.freaky.iou.ui.group

import android.content.Context
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.freaky.iou.ui.data.AppDatabase
import com.freaky.iou.ui.data.Database
import com.freaky.iou.ui.data.models.Expense
import com.freaky.iou.ui.offline.ExpenseProvider
import com.freaky.iou.ui.offline.PendingRequest
import com.freaky.iou.ui.offline.SyncAction
import com.freaky.iou.ui.offline.SyncWorker
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.UUID

class GroupViewModel(
    private val groupId: UUID,
    private val appDb: AppDatabase
) : ViewModel() {

    var groupState by mutableStateOf(GroupState())
        private set

    init {
        observeCache()
        refresh()
    }

    private fun observeCache() {
        // 1. Observe cached group info
        viewModelScope.launch {
            appDb.groupDao().observeGroup(groupId).collect { cachedGroup ->
                if (cachedGroup != null) {
                    groupState.groupNameState.setTextAndPlaceCursorAtEnd(cachedGroup.name)
                    groupState = groupState.copy(group = cachedGroup)
                }
            }
        }

        val uid = Database.currentUser?.uid
        if (uid != null) {
            // 2. Observe cached current user
            viewModelScope.launch {
                appDb.userDao().observeUser(uid).collect { cachedUser ->
                    if (cachedUser != null) {
                        groupState = groupState.copy(currentUser = cachedUser)
                    }
                }
            }

            // 3. Combine cached expenses + cached user shares together
            viewModelScope.launch {
                combine(
                    appDb.expenseDao().observeExpenses(groupId),
                    appDb.expenseProviderDao().observeUserSharesInGroup(
                        userId = uid,
                        groupId = groupId
                    )
                ) { cachedExpenses, expenseProviders ->
                    val (active, archived) = cachedExpenses.partition { it.payed < it.amount }
                    val expenseById = cachedExpenses.associateBy { it.id }

                    val userShareMap: Map<Expense, Int> = expenseProviders
                        .mapNotNull { provider ->
                            expenseById[provider.expenseId]?.let { expense ->
                                expense to provider.shareAmount.toInt()
                            }
                        }
                        .toMap()

                    Triple(active, archived, userShareMap)
                }.collect { (active, archived, userShareMap) ->
                    groupState = groupState.copy(
                        activeExpenses = active,
                        archivedExpenses = archived,
                        userShares = userShareMap
                    )
                }
            }
        } else {
            // Fallback if uid is null: still observe expenses
            viewModelScope.launch {
                appDb.expenseDao().observeExpenses(groupId).collect { cachedExpenses ->
                    val (active, archived) = cachedExpenses.partition { it.payed < it.amount }
                    groupState = groupState.copy(
                        activeExpenses = active,
                        archivedExpenses = archived
                    )
                }
            }
        }
    }

    fun deleteExpense(expenseId: UUID, context: Context) {
        viewModelScope.launch {
            // 1. Remove from Room immediately (triggers observeCache -> UI updates right away)
            appDb.expenseDao().deleteById(expenseId)
            appDb.expenseProviderDao().deleteByExpenseId(expenseId)

            // 2. Queue the remote delete for background sync
            val payload = JSONObject().apply {
                put("expenseId", expenseId.toString())
            }.toString()

            appDb.pendingRequestDao().enqueue(
                PendingRequest(
                    actionType = SyncAction.DELETE_EXPENSE,
                    payload = payload
                )
            )

            // 3. Schedule WorkManager to sync when online
            SyncWorker.enqueue(context)
        }
    }

    fun refresh() {
        viewModelScope.launch {
            // Only show a full-screen spinner if we don't have cached data yet
            val hasCache = groupState.group != null ||
                    groupState.activeExpenses.isNotEmpty() ||
                    groupState.archivedExpenses.isNotEmpty()

            groupState = groupState.copy(isLoading = !hasCache, error = null)

            val groupDeferred = async { Database.getGroupData(groupId) }
            val expensesDeferred = async { Database.getExpensesInGroup(groupId) }
            val userSharesDeferred = async { Database.getUserShareAmountInGroup(groupId) }
            val currentUserDeferred = async { Database.getCurrentUser() }

            val currentUserResult = currentUserDeferred.await()
            val groupResult = groupDeferred.await()
            val expensesResult = expensesDeferred.await()
            val userSharesResult = userSharesDeferred.await()

            // Save successful fetches into Room (observeCache() updates the UI)
            groupResult.onSuccess { appDb.groupDao().upsert(it) }
            expensesResult.onSuccess { appDb.expenseDao().saveAll(it) }
            currentUserResult.onSuccess { appDb.userDao().upsert(it) }

            val currentUser = currentUserResult.getOrDefault(groupState.currentUser)

            userSharesResult.onSuccess { sharesMap ->
                if (currentUser.id.isNotBlank()) {
                    val providers = sharesMap.map { (expense, amount) ->
                        ExpenseProvider(
                            expenseId = expense.id,
                            userId = currentUser.id,
                            shareAmount = amount.toLong()
                        )
                    }
                    appDb.expenseProviderDao().upsertAll(providers)
                }
            }

            // Only show blocking error screen if offline AND nothing is cached
            val firstError = if (!hasCache && groupResult.isFailure && expensesResult.isFailure) {
                listOf(groupResult, expensesResult, userSharesResult, currentUserResult)
                    .firstNotNullOfOrNull { it.exceptionOrNull()?.message }
            } else {
                null
            }

            groupState = groupState.copy(
                userShares = userSharesResult.getOrDefault(groupState.userShares),
                error = firstError,
                isLoading = false,
                currentUser = currentUser
            )
        }
    }
}