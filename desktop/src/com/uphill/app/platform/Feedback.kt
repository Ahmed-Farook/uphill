package com.uphill.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import java.awt.Toolkit
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.LineEvent
import kotlin.concurrent.thread

/** Computers don't buzz, so ticking a task is silent there. */
class Feedback {
    fun ticked() {}
    fun sessionEnded() {}
    fun bell() = playBell()
}

@Composable
fun rememberFeedback(): Feedback = remember { Feedback() }

/** The three bells that end a focus session, or the system's own beep where they can't be played. */
fun playBell() {
    thread(isDaemon = true, name = "bell") {
        runCatching {
            AudioSystem.getAudioInputStream(Feedback::class.java.getResource("/focus-done.wav")!!).use { sound ->
                val clip = AudioSystem.getClip()
                clip.addLineListener { if (it.type == LineEvent.Type.STOP) clip.close() }
                clip.open(sound)
                clip.start()
            }
        }.onFailure { Toolkit.getDefaultToolkit().beep() }
    }
}
