package com.freaky.iou.ui.groupsettings

import androidx.compose.foundation.text.input.TextFieldState
import com.freaky.iou.ui.data.models.Group
import com.freaky.iou.ui.data.models.User

data class GroupSettingsState(
    val group: Group? = null,
    val groupNameState: TextFieldState = TextFieldState(),
    val usernameState: TextFieldState = TextFieldState(),
    val members: List<User> = emptyList(),
)