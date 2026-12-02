package com.freaky.iou.ui.helpers

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay


@Composable
fun DoubleBackToExit(timeoutMillis: Long = 2000) {
    var backPressedOnce by remember { mutableStateOf(false) }

    BackHandler(enabled = !backPressedOnce) {
        backPressedOnce = true
    }

    LaunchedEffect(backPressedOnce) {
        if (backPressedOnce) {
            delay(timeoutMillis)
            backPressedOnce = false
        }
    }
}