package com.uphill.app.platform

import android.media.AudioManager
import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.uphill.app.data.Tone

const val HAS_SILENT_MODE = true

/** Where the user chooses the sound. */
@Composable
fun soundNote(alarm: Boolean): String {
    val audio = LocalContext.current.getSystemService(AudioManager::class.java)
    fun isOff() = audio.getStreamVolume(AudioManager.STREAM_ALARM) == audio.getStreamMinVolume(AudioManager.STREAM_ALARM)
    var off by remember { mutableStateOf(false) }
    LifecycleResumeEffect(Unit) {
        off = Build.VERSION.SDK_INT >= 28 && isOff()
        onPauseOrDispose { }
    }
    return if (alarm && off) "Your alarm volume is all the way down, so you may not hear it. Turn it up in your phone's sound settings."
    else if (alarm) "It rings like an alarm, at your alarm volume." else "It follows your notification volume, so it stays quiet when your phone is on silent."
}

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

/** The phone's back gesture or button. */
@Composable
fun BackPress(on: Boolean, onBack: () -> Unit) = androidx.activity.compose.BackHandler(on, onBack)
