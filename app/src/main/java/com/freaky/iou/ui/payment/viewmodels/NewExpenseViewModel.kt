package com.freaky.iou.ui.expense

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.freaky.iou.ui.data.AppDatabase
import com.freaky.iou.ui.data.Database
import com.freaky.iou.ui.data.models.Expense
import com.freaky.iou.ui.data.models.Group
import com.freaky.iou.ui.data.models.User
import com.freaky.iou.ui.offline.ExpenseProvider
import com.freaky.iou.ui.offline.GroupUser
import com.freaky.iou.ui.payment.states.ExpenseState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import java.math.RoundingMode
import java.util.UUID

class NewExpenseViewModel(
    private val appDb: AppDatabase,
    initialTitle: String = "",
    initialAmount: Int = 0,
    initialGroupId: UUID = UUID.randomUUID(),
    initialMembers: List<String> = listOfNotNull(Database.currentUser?.uid)
) : ViewModel() {

    companion object {
        // 10,000 basis points = 100.00% (100 bps = 1%)
        const val FULL_SPLIT_BPS = 10_000
    }

    var uiState by mutableStateOf(
        ExpenseState(
            title = initialTitle,
            groupId = initialGroupId,
            totalAmount = initialAmount,
            memberPercentages = splitEquallyBps(initialMembers)
        )
    )
        private set

    var isSaving by mutableStateOf(false)
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    var searchResults by mutableStateOf<List<User>>(emptyList())
        private set

    var selectedSearchUser by mutableStateOf(User())
        private set

    init {
        loadGroupMembers(initialGroupId)
    }

    fun loadGroupMembers(groupId: UUID) {
        viewModelScope.launch {
            // 1. Pre-populate split immediately from cached group members
            val cachedUsers = appDb.groupDao().observeUsersInGroup(groupId).first()
            if (cachedUsers.isNotEmpty()) {
                applyUsersToSplit(cachedUsers)
            }

            // 2. Refresh from remote and sync cache
            Database.getUsersInGroup(groupId).onSuccess { users ->
                appDb.userDao().upsertAll(users)
                appDb.groupDao().upsertGroupUsers(
                    users.map { GroupUser(groupId = groupId, userId = it.id) }
                )
                applyUsersToSplit(users)
            }
        }
    }

    private fun applyUsersToSplit(users: List<User>) {
        val memberIds = (uiState.getMembers() + users.map { it.id }).distinct()
        uiState = uiState.copy(
            memberPercentages = splitEquallyBps(memberIds),
            memberNamesToIds = uiState.memberNamesToIds + users.associate { it.username to it.id }
        )
    }

    fun onTitleChange(newTitle: String) {
        uiState = uiState.copy(title = newTitle)
    }

    fun onTotalAmountTextChange(text: String) {
        val normalized = text.trim().replace(',', '.')
        val cents = normalized.toBigDecimalOrNull()
            ?.movePointRight(2)
            ?.setScale(0, RoundingMode.HALF_UP)
            ?.toLong()
            ?.coerceIn(0L, Int.MAX_VALUE.toLong())
            ?.toInt()
            ?: 0
        uiState = uiState.copy(totalAmount = cents)
    }

    /**
     * Pass percentage in basis points (e.g., 5000 = 50.00%, 3333 = 33.33%).
     * Convert slider/text input to Int basis points on the screen before calling.
     */
    fun onMemberPercentageChange(memberId: String, basisPoints: Int) {
        val clamped = basisPoints.coerceIn(0, FULL_SPLIT_BPS)
        val updated = uiState.memberPercentages + (memberId to clamped)
        uiState = uiState.copy(memberPercentages = updated)
    }

    fun addDebtor(userId: String, username: String? = null) {
        val cleanId = userId.trim()
        if (cleanId.isBlank() || uiState.getMembers().contains(cleanId)) return

        val updatedMembers = uiState.getMembers() + cleanId
        val updatedMap = if (!username.isNullOrBlank()) {
            uiState.memberNamesToIds + (username to cleanId)
        } else {
            uiState.memberNamesToIds
        }

        uiState = uiState.copy(
            memberPercentages = splitEquallyBps(updatedMembers),
            memberNamesToIds = updatedMap
        )
    }

    fun removeDebtor(debtorUserId: String) {
        if (!uiState.getMembers().contains(debtorUserId)) return

        val remainingMembers = uiState.getMembers().filterNot { it == debtorUserId }
        uiState = uiState.copy(
            memberPercentages = splitEquallyBps(remainingMembers),
            memberNamesToIds = uiState.memberNamesToIds.filterValues { it != debtorUserId }
        )
    }

    fun submitExpense(onSuccess: (ExpenseState) -> Unit) {
        if (!uiState.isSplitValid || uiState.title.isBlank() || uiState.totalAmount <= 0) return
        if (isSaving) return

        viewModelScope.launch {
            isSaving = true
            errorMessage = null

            val exactShares = calculateExactShares(
                totalCents = uiState.totalAmount,
                memberBps = uiState.memberPercentages
            )

            val uid = Database.currentUser?.uid
            val currentUser = Database.getCurrentUser().getOrNull()
                ?: uid?.let { appDb.userDao().getUserById(it) }
                ?: User(id = uid.orEmpty())

            val currentUserShare = exactShares[currentUser.id] ?: 0
            val cleanTitle = uiState.title.trim()

            val expenseResult = Database.createExpense(
                name = cleanTitle,
                amount = uiState.totalAmount,
                groupId = uiState.groupId
            )

            expenseResult.fold(
                onSuccess = { expenseId ->
                    for ((memberId, shareCents) in exactShares) {
                        if (shareCents <= 0) continue

                        val result = Database.addDebtorToExpense(
                            expenseId = expenseId,
                            debtorUserId = memberId,
                            shareAmount = shareCents
                        )

                        if (result.isFailure) {
                            Database.deleteExpense(expenseId)
                            isSaving = false
                            errorMessage = result.exceptionOrNull()?.localizedMessage
                                ?: "Failed to add member to expense."
                            return@launch
                        }
                    }

                    if (currentUserShare > 0) {
                        Database.addPaymentToExpense(
                            expenseId = expenseId,
                            paymentAmount = currentUserShare,
                            groupId = uiState.groupId
                        )
                    }

                    // Cache the new expense + shares in Room so GroupScreen updates immediately
                    val cachedGroup = appDb.groupDao().observeGroup(uiState.groupId).firstOrNull()
                        ?: Group(id = uiState.groupId)

                    appDb.expenseDao().saveAll(
                        listOf(
                            Expense(
                                id = expenseId,
                                user = currentUser,
                                name = cleanTitle,
                                amount = uiState.totalAmount,
                                payed = currentUserShare,
                                group = cachedGroup
                            )
                        )
                    )

                    val providers = exactShares
                        .filter { (_, shareCents) -> shareCents > 0 }
                        .map { (memberId, shareCents) ->
                            ExpenseProvider(
                                expenseId = expenseId,
                                userId = memberId,
                                shareAmount = if (memberId == currentUser.id) 0L else shareCents.toLong()
                            )
                        }
                    appDb.expenseProviderDao().upsertAll(providers)

                    isSaving = false
                    onSuccess(uiState)
                },
                onFailure = { error ->
                    isSaving = false
                    errorMessage = error.localizedMessage ?: "Failed to create expense."
                }
            )
        }
    }

    suspend fun searchUsersInGroup(groupId: UUID, query: String) {
        if (query.isBlank()) {
            searchResults = emptyList()
            return
        }
        val existingIds = uiState.getMembers().toSet()

        Database.searchUsersInGroup(groupId, query)
            .onSuccess { users ->
                searchResults = users.filterNot { it.id in existingIds }
            }
            .onFailure {
                // Fallback to cached group members if the lookup fails
                searchResults = appDb.groupDao().observeUsersInGroup(groupId).first()
                    .filter {
                        it.id !in existingIds && it.username.contains(
                            query.trim(),
                            ignoreCase = true
                        )
                    }
            }
    }

    fun selectSearchUser(user: User) {
        selectedSearchUser = user
        searchResults = emptyList()
    }

    fun clearUserSearch() {
        selectedSearchUser = User()
        searchResults = emptyList()
    }

    private fun splitEquallyBps(members: Collection<String>): Map<String, Int> {
        if (members.isEmpty()) return emptyMap()
        val base = FULL_SPLIT_BPS / members.size
        val remainder = FULL_SPLIT_BPS % members.size
        return members.mapIndexed { index, id ->
            id to (base + if (index < remainder) 1 else 0)
        }.toMap()
    }

    private fun calculateExactShares(
        totalCents: Int,
        memberBps: Map<String, Int>
    ): Map<String, Int> {
        val entries = memberBps.entries.filter { it.value > 0 }
        val totalBps = entries.sumOf { it.value.toLong() }
        if (entries.isEmpty() || totalCents <= 0 || totalBps <= 0L) return emptyMap()

        val rawShares = entries.map { (id, bps) ->
            val numerator = totalCents.toLong() * bps.toLong()
            val base = (numerator / totalBps).toInt()
            val remainder = numerator % totalBps
            Triple(id, base, remainder)
        }

        val leftoverCents = totalCents - rawShares.sumOf { it.second }
        return rawShares
            .sortedByDescending { it.third }
            .mapIndexed { index, (id, base, _) ->
                id to (base + if (index < leftoverCents) 1 else 0)
            }
            .toMap()
    }
}