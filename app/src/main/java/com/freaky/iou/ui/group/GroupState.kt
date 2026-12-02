package com.freaky.iou.ui.group

import androidx.compose.foundation.text.input.TextFieldState
import com.freaky.iou.ui.data.models.Expense
import com.freaky.iou.ui.data.models.Group
import com.freaky.iou.ui.data.models.User

data class GroupState(
    val group: Group? = null,
    val groupNameState: TextFieldState = TextFieldState(""),
    val activeExpenses: List<Expense> = emptyList(),
    val archivedExpenses: List<Expense> = emptyList(),
    val userShares: Map<Expense, Int> = emptyMap(),
    val isLoading: Boolean = false,
    val error: String? = null,
    val currentUser: User = User(),
)