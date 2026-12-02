package com.freaky.iou.ui.payment.views

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.freaky.iou.ui.data.AppDatabase
import com.freaky.iou.ui.payment.components.NumberField
import com.freaky.iou.ui.payment.viewmodels.PaymentViewModel
import com.freaky.iou.ui.theme.IOUTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import java.util.UUID
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentScreen(
    viewModel: PaymentViewModel,
    onPaymentSuccess: () -> Unit = {}
) {
    val state = viewModel.state
    val haptic = LocalHapticFeedback.current
    val maxAmountKr = state.sliderState.valueRange.endInclusive.roundToInt() / 100.0
    val context = LocalContext.current

    LaunchedEffect(state.sliderState) {
        snapshotFlow { state.sliderState.value.roundToInt() }
            .distinctUntilChanged()
            .drop(1)
            .collect {
                if (viewModel.onSliderChange()) {
                    haptic.performHapticFeedback(HapticFeedbackType.SegmentTick)
                }
            }
    }

    LaunchedEffect(state.amountState) {
        snapshotFlow { state.amountState.text.toString() }
            .distinctUntilChanged()
            .collect {
                viewModel.onNumberFieldChange()
            }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
                    .padding(horizontal = 24.dp, vertical = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "You owe ${"%.2f".format(maxAmountKr)} kr",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )

                NumberField(
                    state = state.amountState,
                    modifier = Modifier.fillMaxWidth(),
                    suffix = "kr."
                )

                Slider(
                    state = state.sliderState,
                    enabled = !state.isLoading,
                    modifier = Modifier.fillMaxWidth()
                )

                state.error?.let { errorMessage ->
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }

                Button(
                    onClick = {
                        viewModel.onPay(context = context, onSuccess = onPaymentSuccess)
                    },
                    enabled = !state.isLoading,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    if (state.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                    } else {
                        Text("Pay")
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
fun PaymentScreenPreview() {
    val context = LocalContext.current
    IOUTheme(darkTheme = true) {
        val previewViewModel = remember {
            PaymentViewModel(
                expenseId = UUID.randomUUID(),
                payAmount = 20_000, // 200.00 kr in øre
                groupId = UUID.randomUUID(),
                appDb = AppDatabase.getInstance(context)
            )
        }
        PaymentScreen(viewModel = previewViewModel)
    }
}