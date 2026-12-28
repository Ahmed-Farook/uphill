package com.uphill.app.platform

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView

/** A physical nudge: a short buzz when a task is ticked or a focus session ends. */
class Feedback(private val ring: () -> Unit, private val buzz: () -> Unit) {
    fun ticked() = buzz()
    fun sessionEnded() = buzz()
    fun bell() = ring()
}

@Composable
fun rememberFeedback(): Feedback {
    val view = LocalView.current
    return remember(view) {
        Feedback({ FocusNotice.ring(view.context) }) {
            view.performHapticFeedback(
                if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY,
            )
        }
    }
}
