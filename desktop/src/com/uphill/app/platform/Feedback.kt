package com.uphill.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.uphill.app.data.Tone
import java.awt.AWTEvent
import java.awt.Toolkit
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.Clip
import javax.sound.sampled.LineEvent
import kotlin.concurrent.thread

const val HAS_SILENT_MODE = false

/** Where the user chooses the sound. */
@Suppress("UNUSED_PARAMETER") @Composable fun soundNote(alarm: Boolean): String = "A click or a key press in Uphill stops it early."

/** Computers don't buzz, so ticking a task is silent there. */
class Feedback {
    fun ticked() {}
    fun sessionEnded() {}
    fun bell(tone: Tone, seconds: Int) = Bell.play(tone, seconds)
    fun hush() = Bell.stop()
}

@Composable
fun rememberFeedback(): Feedback = remember { Feedback() }

/** The sound at the end of a focus session, or the system's own beep where it can't be played. */
object Bell {
    private var clip: Clip? = null
    /** Goes up with every call, so that a sound that is slow to load doesn't start after it was stopped. */
    private var turn = 0

    fun play(tone: Tone, seconds: Int) {
        stop()
        val mine = synchronized(this) { turn }
        thread(isDaemon = true, name = "bell") {
            runCatching {
                AudioSystem.getAudioInputStream(Bell::class.java.getResource("/${tone.file}.wav")!!.openStream().buffered()).use { sound ->
                    val clip = AudioSystem.getClip()
                    clip.addLineListener { if (it.type == LineEvent.Type.STOP) clip.close() }
                    clip.open(sound)
                    synchronized(this) {
                        if (mine != turn) return@thread clip.close()
                        this.clip = clip
                        clip.loop(Tone.rounds(seconds) - 1)
                    }
                }
            }.onFailure { Toolkit.getDefaultToolkit().beep() }
        }
    }

    fun stop() {
        val old = synchronized(this) { turn++; clip.also { clip = null } } ?: return
        thread(isDaemon = true, name = "hush") { runCatching { old.stop() } }
    }

    /** Any click or key press in Uphill silences it. */
    fun listen() = Toolkit.getDefaultToolkit().addAWTEventListener({
        if (it.id == MouseEvent.MOUSE_PRESSED || it.id == KeyEvent.KEY_PRESSED) stop()
    }, AWTEvent.MOUSE_EVENT_MASK or AWTEvent.KEY_EVENT_MASK)
}

/** Computers have no such gesture; there Escape closes what a field is in. */
@Suppress("UNUSED_PARAMETER") @Composable fun BackPress(on: Boolean, onBack: () -> Unit) {}
