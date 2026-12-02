package com.freaky.iou.ui.groupsummary

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.freaky.iou.ui.data.AppDatabase
import com.freaky.iou.ui.data.Database
import com.freaky.iou.ui.offline.GroupUser
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.UUID

class GroupSummaryViewModel(
    private val groupId: UUID,
    private val appDb: AppDatabase
) : ViewModel() {

    var state by mutableStateOf(GroupSummaryState())
        private set

    init {
        observeCache()
    }

    private fun observeCache() {
        // Recalculates member totals whenever cached expenses or group members change
        viewModelScope.launch {
            combine(
                appDb.expenseDao().observeExpenses(groupId),
                appDb.groupDao().observeUsersInGroup(groupId)
            ) { expenses, cachedMembers ->
                val spentByUser = expenses.groupBy { it.user.id }
                    .mapValues { (_, paid) -> paid.sumOf { it.amount } }

                val members = cachedMembers
                    .map { member ->
                        MemberSpending(
                            userId = member.id,
                            username = member.username,
                            totalSpent = spentByUser[member.id] ?: 0
                        )
                    }
                    .sortedByDescending { it.totalSpent }

                expenses.sumOf { it.amount } to members
            }.collect { (totalSpent, members) ->
                state = state.copy(
                    totalSpent = totalSpent,
                    members = members
                )
            }
        }

        // Observes cached transactions (already ordered newest first by TransactionDao)
        viewModelScope.launch {
            appDb.transactionDao().observeTransactionsInGroup(groupId)
                .collect { cachedTransactions ->
                    state = state.copy(transactions = cachedTransactions)
                }
        }
    }

    // Loaded from the screen's ON_RESUME, which also fires on first display
    fun refresh() {
        viewModelScope.launch {
            val hasCache = state.members.isNotEmpty() ||
                    state.transactions.isNotEmpty() ||
                    state.totalSpent > 0

            state = state.copy(isLoading = !hasCache, error = null)

            val expensesDeferred = async { Database.getExpensesInGroup(groupId) }
            val membersDeferred = async { Database.getUsersInGroup(groupId) }
            val transactionsDeferred = async { Database.getTransactions(groupId) }

            val expensesResult = expensesDeferred.await()
            val membersResult = membersDeferred.await()
            val transactionsResult = transactionsDeferred.await()

            expensesResult.onSuccess { appDb.expenseDao().saveAll(it) }
            transactionsResult.onSuccess { appDb.transactionDao().upsertAll(it) }
            membersResult.onSuccess { users ->
                appDb.userDao().upsertAll(users)
                appDb.groupDao().upsertGroupUsers(
                    users.map { GroupUser(groupId = groupId, userId = it.id) }
                )
            }

            val allFailed = expensesResult.isFailure &&
                    membersResult.isFailure &&
                    transactionsResult.isFailure

            val firstError = if (!hasCache && allFailed) {
                listOf(expensesResult, membersResult, transactionsResult)
                    .firstNotNullOfOrNull { it.exceptionOrNull()?.message }
            } else {
                null
            }

            state = state.copy(
                error = firstError,
                isLoading = false
            )
        }
    }
}