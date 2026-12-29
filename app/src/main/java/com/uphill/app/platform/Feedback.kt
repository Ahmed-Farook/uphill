package com.uphill.app.platform

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import com.uphill.app.data.Tone

const val HAS_SILENT_MODE = true

/** Where the user chooses the sound. */
fun soundNote(alarm: Boolean): String =
    if (alarm) "It rings like an alarm, at your alarm volume." else "It follows your notification volume, so it stays quiet when your phone is on silent."

/** A physical nudge: a short buzz when a task is ticked or a focus session ends. */
class Feedback(private val ring: (Tone, Int) -> Unit, private val buzz: () -> Unit) {
    fun ticked() = buzz()
    fun sessionEnded() = buzz()
    fun bell(tone: Tone, seconds: Int) = ring(tone, seconds)
    fun hush() = FocusNotice.hush()
}

@Composable
fun rememberFeedback(): Feedback {
    val view = LocalView.current
    return remember(view) {
        Feedback({ tone, seconds -> FocusNotice.ring(view.context, tone, seconds) }) {
            view.performHapticFeedback(
                if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY,
            )
        }
    }
}
