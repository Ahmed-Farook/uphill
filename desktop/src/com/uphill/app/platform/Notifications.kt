package com.uphill.app.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.sun.jna.Callback
import com.sun.jna.NativeLibrary
import com.uphill.app.data.AppState
import com.uphill.app.data.FocusSession
import com.uphill.app.data.MORE_MINUTES
import com.uphill.app.data.Reminders
import com.uphill.app.data.TaskStore
import com.uphill.app.data.endText
import com.uphill.app.data.endTitle
import com.uphill.app.data.focusName
import java.awt.Desktop
import java.awt.SystemTray
import java.awt.TrayIcon
import java.io.File
import java.net.URI
import java.time.LocalDateTime
import java.time.ZoneId
import javax.imageio.ImageIO
import kotlin.concurrent.thread
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Whether reminders can be seen, how to change that, and what to tell the user about their [limits] here. [askOnce] leaves a user who was asked before in peace. */
class Notifications(val allowed: Boolean, val limits: String, val askOnce: () -> Unit, val ask: () -> Unit)

/** Hands the Mac its reminders for the week ahead. Windows has no such place for them, so there Uphill shows them itself while open. */
object Notifier {
    private val library by lazy {
        val file = MAC_APP?.let { File(it, "Contents/Frameworks/libUphillReload.dylib") }?.takeIf { it.exists() }
        file?.let { NativeLibrary.getInstance(it.path) }
    }

    /** The focus session under way, as last seen by [refresh]. */
    private var session: FocusSession? = null

    /** What the menu bar's timer calls when one of its entries is chosen. Kept here, or it would be cleared away. */
    private var press: Callback? = null

    private var open: () -> Unit = {}

    /** [open] brings the window to the front. */
    fun start(open: () -> Unit) {
        runCatching { library?.getFunction("uphill_notify_start")?.invokeVoid(emptyArray()) }
        this.open = open
        press = object : Callback {
            @Suppress("unused") fun callback(entry: Int) {
                // Away from the Mac's main thread, which mustn't wait.
                thread(isDaemon = true, name = "timer") {
                    when (entry) {
                        1 -> if (TaskStore.state.value.focus?.running == true) TaskStore.pauseFocus() else TaskStore.resumeFocus()
                        2 -> TaskStore.extendFocus()
                        3 -> TaskStore.stopFocus()
                        4 -> open()
                        5, 6 -> TaskStore.closeFocus(done = entry == 5) // under the notification, not the timer
                    }
                }
            }
        }
        runCatching { library?.getFunction("uphill_timer_start")?.invokeVoid(arrayOf(press)) }
        refresh()
        if (!IS_MAC) thread(isDaemon = true, name = "reminders") { watch() }
    }

    /** After every change of the tasks. */
    @Synchronized
    fun refresh() {
        val state = TaskStore.state.value
        session?.takeIf { it.justEnded(state, System.currentTimeMillis()) }?.let { ended(state, it) }
        val changed = state.focus != session
        if (changed && state.focus != null) Bell.stop()
        session = state.focus
        val library = library ?: return
        if (changed) runCatching { library.getFunction("uphill_timer_show").invokeVoid(arrayOf(timer(state).toByteArray() + 0)) }
        val now = LocalDateTime.now()
        val coming = Reminders.between(TaskStore.state.value, now, now.plusDays(7)).take(60) // macOS keeps 64
        val json = JSONArray(coming.map { r ->
            JSONObject().put("id", "${r.task ?: "evening"}-${r.at}").put("title", r.title).put("text", r.text)
                .put("at", r.at.atZone(ZoneId.systemDefault()).toEpochSecond())
        })
        // In case Uphill is quit before the session ends. If not, it takes this back when it ends the session itself.
        state.focus?.takeIf { it.running }?.let { f ->
            json.put(
                JSONObject().put("id", "focus").put("title", endTitle(f)).put("text", endText(state, f)).put("at", f.endsAt / 1000 + 3).put("ask", !f.isBreak)
                    .put("sound", if (state.settings.focusSound) "${state.settings.focusTone.file}.wav" else ""),
            )
        }
        runCatching { library.getFunction("uphill_notify_schedule").invokeVoid(arrayOf(json.toString().toByteArray() + 0)) }
    }

    /** As Timer.swift wants it. */
    private fun timer(state: AppState): String {
        val f = state.focus ?: return ""
        return JSONObject().put("name", focusName(state, f)).put("break", f.isBreak).put("more", MORE_MINUTES).put("ends", f.endsAt / 1000.0)
            .apply { if (!f.running) put("left", f.left(System.currentTimeMillis()) / 1000.0) }.toString()
    }

    private fun ended(state: AppState, session: FocusSession) {
        if (state.settings.focusSound) Bell.play(state.settings.focusTone, state.settings.focusSeconds)
        val title = endTitle(session)
        val text = endText(state, session)
        if (IS_MAC) library?.let { l -> runCatching { l.getFunction("uphill_notify_now").invokeVoid(arrayOf(title.toByteArray() + 0, text.toByteArray() + 0, if (session.isBreak) 0 else 1)) } }
        else thread(isDaemon = true, name = "focus") { runCatching { show(listOf(title to text)) } }
    }

    /** As in Notify.swift: 0 not asked yet, 1 no, 2 yes. */
    fun status(): Int = library?.let { runCatching { it.getFunction("uphill_notify_status").invokeInt(emptyArray()) }.getOrNull() } ?: 2

    fun ask() {
        if (status() == 1) runCatching { Desktop.getDesktop().browse(URI("x-apple.systempreferences:com.apple.Notifications-Settings.extension")) }
        else runCatching { library?.getFunction("uphill_notify_ask")?.invokeVoid(emptyArray()) }
        // macOS drops reminders given to it before the user said yes, so it needs them again.
        thread(isDaemon = true, name = "permission") {
            for (i in 1..300) {
                Thread.sleep(1_000)
                if (status() == 2) return@thread refresh()
            }
        }
    }

    private fun watch() {
        var seen = LocalDateTime.now()
        while (true) {
            Thread.sleep(5_000)
            val now = LocalDateTime.now()
            // After a sleep only the last hour still matters.
            val due = Reminders.between(TaskStore.state.value, maxOf(seen, now.minusHours(1)), now)
            seen = now
            if (due.isNotEmpty()) runCatching { show(due.map { it.title to it.text }) }
        }
    }

    /** Windows shows a notification only for an icon in its tray, so there is one for as long as that takes. */
    private fun show(due: List<Pair<String, String>>) {
        if (!SystemTray.isSupported()) return
        val icon = TrayIcon(ImageIO.read(Notifier::class.java.getResource("/icon.png")), "Uphill").apply {
            isImageAutoSize = true
            addActionListener { open() } // a click on the notification
        }
        SystemTray.getSystemTray().add(icon)
        due.forEach { (title, text) ->
            icon.displayMessage(title, text, TrayIcon.MessageType.NONE)
            Thread.sleep(6_000)
        }
        SystemTray.getSystemTray().remove(icon)
    }
}

@Composable
fun rememberNotifications(): Notifications {
    var status by remember { mutableStateOf(2) }
    LaunchedEffect(Unit) {
        // The user answers in a window of the system's, or changes their mind in its settings.
        while (true) {
            status = withContext(Dispatchers.IO) { Notifier.status() }
            delay(2_000)
        }
    }
    return Notifications(status == 2, if (IS_MAC) "" else " Reminders come while Uphill is open.", askOnce = {
        thread(isDaemon = true, name = "ask") { if (Notifier.status() == 0) Notifier.ask() }
    }) { Notifier.ask() }
}
