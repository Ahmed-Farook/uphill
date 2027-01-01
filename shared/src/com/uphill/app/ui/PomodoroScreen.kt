package com.uphill.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.uphill.app.data.AppState
import com.uphill.app.data.MAX_FOCUS_MINUTES
import com.uphill.app.data.MORE_MINUTES
import com.uphill.app.data.Settings
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Tone
import com.uphill.app.data.answerText
import com.uphill.app.data.clockText
import com.uphill.app.data.endText
import com.uphill.app.data.focusName
import com.uphill.app.platform.HAS_SILENT_MODE
import com.uphill.app.platform.rememberFeedback
import com.uphill.app.platform.rememberNotifications
import com.uphill.app.platform.soundNote
import java.time.LocalDate
import kotlinx.coroutines.delay

private val FOCUS_LENGTHS = listOf(15, 25, 45, 60)

/**
 * Focus on one task against the clock, or take a break. The app shell watches the clock, so a session ends on time
 * whichever tab is open; [end] is what it has to say then, see [FocusEnd].
 * [extras] is what only some systems can do.
 */
@Composable
fun PomodoroScreen(
    state: AppState,
    today: LocalDate,
    navigator: Navigator,
    contentPadding: PaddingValues,
    showScene: Boolean,
    extras: @Composable (running: Boolean) -> Unit,
    end: @Composable () -> Unit,
) {
    val focus = state.focus
    val tasks = state.tasksOn(today)
    val open = tasks.filter { !it.done }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(focus) {
        while (focus != null) {
            now = System.currentTimeMillis()
            delay(250)
        }
    }

    var selected by rememberSaveable { mutableStateOf(navigator.picked) }
    LaunchedEffect(navigator.picked) {
        selected = navigator.picked ?: return@LaunchedEffect
        navigator.picked = null
    }
    val pick = open.firstOrNull { it.id == selected } ?: open.firstOrNull()
    val notifications = rememberNotifications()

    Column(Modifier.fillMaxSize().background(P.bg).verticalScroll(rememberScrollState()).padding(contentPadding)) {
        if (focus != null) {
            val clock = clockText(focus.left(now))
            ScreenHeader(if (focus.isBreak) "Break" else "Focus", when { focus.isBreak -> "The boulder can wait. So can you."; focus.running -> "Pushing one rock at a time"; else -> "Paused. The climber waits for you." })
            if (showScene) SceneCard(state, Modifier.padding(horizontal = 16.dp).fillMaxWidth().aspectRatio(1.9f))
            Box(Modifier.fillMaxWidth().padding(top = 28.dp), contentAlignment = Alignment.Center) {
                Ring(focus.fraction(now), Modifier.size(if (M.desktop) 220.dp else 248.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        clock,
                        style = Type.display.copy(fontSize = if (clock.length > 5) 44.sp else if (M.desktop) 48.sp else 56.sp, lineHeight = 60.sp, fontFeatureSettings = "tnum"),
                        color = P.text,
                    )
                    Text(if (focus.running) "remaining" else "paused", style = Type.caption, color = P.textSecondary)
                }
            }
            Text(
                focusName(state, focus),
                style = Type.title,
                color = P.text,
                textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp),
            )
            Row(Modifier.padding(horizontal = 16.dp).padding(bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SecondaryButton(if (focus.running) "Pause" else "Resume", Modifier.weight(1f)) { if (focus.running) TaskStore.pauseFocus() else TaskStore.resumeFocus() }
                SecondaryButton("+$MORE_MINUTES min", Modifier.weight(1f)) { TaskStore.extendFocus() }
            }
            SecondaryButton(if (focus.isBreak) "End break" else "End session", Modifier.padding(horizontal = 16.dp)) { TaskStore.stopFocus() }
            if (!focus.isBreak) extras(true)
            if (!notifications.allowed) Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) { NotificationsOff(notifications.ask) }
        } else {
            ScreenHeader("Focus", "Pick a task. The climber pushes while you work.")
            end()
            if (open.isEmpty()) {
                if (showScene) SceneCard(state, Modifier.padding(horizontal = 16.dp).fillMaxWidth().aspectRatio(1.6f))
                Text(
                    if (tasks.isEmpty()) "Add a task on Home, then come back to focus on it."
                    else "Every task is done today. Enjoy the view.",
                    style = Type.body, color = P.textSecondary,
                    modifier = Modifier.padding(20.dp),
                )
            } else {
                SectionTitle("Task", modifier = Modifier.padding(bottom = 4.dp))
                open.forEach { t ->
                    val on = t.id == pick?.id
                    Row(
                        Modifier.fillMaxWidth().clickable { selected = t.id }.padding(horizontal = 20.dp, vertical = M.rowPadding + 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Radio(on)
                        Column(Modifier.weight(1f).padding(start = 16.dp)) {
                            Text(t.title, style = Type.body, color = P.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t.weight.label, style = Type.caption, color = P.textSecondary)
                        }
                    }
                    Divider(start = M.textStart)
                }
                SectionTitle("Length", modifier = Modifier.padding(top = 24.dp, bottom = 12.dp))
                NumberChoice(
                    FOCUS_LENGTHS, state.settings.focusMinutes, { "$it min" }, unit = "minutes", range = 1..MAX_FOCUS_MINUTES,
                    onSet = { TaskStore.setFocusMinutes(it) }, modifier = Modifier.padding(horizontal = 16.dp),
                )
                VSpace(28.dp)
                PrimaryButton("Start ${state.settings.focusMinutes}-minute focus", Modifier.padding(horizontal = 16.dp)) {
                    pick?.let {
                        TaskStore.startFocus(it.id, state.settings.focusMinutes)
                        notifications.askOnce() // they tell when the time is up
                    }
                }
            }
            VSpace(28.dp)
            extras(false)
            FocusChoices(state.settings)
        }
        VSpace(20.dp)
    }
}

/** What changes rarely, so below the button: the sound at the end, and the break after it. */
@Composable
private fun FocusChoices(settings: Settings) {
    val feedback = rememberFeedback()
    Group("When time is up", if (settings.focusSound) soundNote(settings.focusAlarm) else null) {
        Segmented(Tone.entries + null, settings.focusTone.takeIf { settings.focusSound }, { it?.label ?: "Silent" }, {
            if (it == null) { TaskStore.setFocusSound(false); feedback.hush() } else { TaskStore.setFocusTone(it); feedback.bell(it, Tone.SECONDS.first()) }
        })
        if (settings.focusSound) {
            VSpace(8.dp)
            Segmented(Tone.SECONDS, settings.focusSeconds, { "$it seconds" }, { TaskStore.setFocusSeconds(it); feedback.bell(settings.focusTone, it) })
            if (HAS_SILENT_MODE) {
                VSpace(8.dp)
                Segmented(listOf(true, false), settings.focusAlarm, { if (it) "Ring even on silent" else "Not on silent" }, {
                    TaskStore.setFocusAlarm(it)
                    feedback.bell(settings.focusTone, Tone.SECONDS.first())
                })
            }
        }
    }
    Group("Break length", "Offered when a focus session is over.") {
        NumberChoice(listOf(5, 10, 15, 20), settings.breakMinutes, { "$it min" }, unit = "minutes", range = 1..60, onSet = { TaskStore.setBreakMinutes(it) })
    }
}

/** After a session: asks if the task is finished, then offers a break. [answered] is what the user hears back in between. */
@Composable
fun FocusEnd(state: AppState, answered: String?, modifier: Modifier = Modifier, onAnswered: (String?) -> Unit) {
    val ended = state.ended
    val task = state.asking
    if (ended == null && answered == null) return
    Column(
        modifier.padding(horizontal = 16.dp).padding(bottom = 16.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(P.surface).padding(16.dp),
    ) {
        Text(
            when { task != null -> endText(state, ended!!); ended != null -> "Break's over. Ready for the next push?"; else -> answered.orEmpty() },
            style = Type.body, color = P.text,
        )
        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (task != null) {
                for (done in listOf(true, false)) PillButton(if (done) "Done" else "Not yet", primary = done) {
                    TaskStore.closeFocus(done)
                    onAnswered(answerText(task.title, done))
                }
            } else if (ended != null) {
                PillButton("OK", primary = false) { TaskStore.closeFocus(false) }
            } else {
                PillButton("${state.settings.breakMinutes}-minute break", primary = true) { onAnswered(null); TaskStore.startBreak() }
                PillButton("No break", primary = false) { onAnswered(null) }
            }
        }
    }
}

@Composable
private fun Radio(on: Boolean) {
    val ring = if (on) P.primary else P.textTertiary
    Canvas(Modifier.size(M.check)) {
        val r = size.minDimension / 2
        if (on) {
            drawCircle(ring, r)
            drawCircle(if (ring.red > 0.5f) androidx.compose.ui.graphics.Color.Black else androidx.compose.ui.graphics.Color.White, r * 0.36f)
        } else {
            drawCircle(ring, r - 1.dp.toPx(), style = Stroke(2.dp.toPx()))
        }
    }
}

@Composable
private fun Ring(fraction: Float, modifier: Modifier) {
    val track = P.surfaceStrong
    val fill = P.accent
    Canvas(modifier) {
        val w = 12.dp.toPx()
        val inset = w / 2
        val arcSize = Size(size.width - w, size.height - w)
        drawArc(track, 0f, 360f, false, Offset(inset, inset), arcSize, style = Stroke(w))
        drawArc(fill, -90f, 360f * fraction.coerceIn(0f, 1f), false, Offset(inset, inset), arcSize, style = Stroke(w, cap = StrokeCap.Round))
    }
}
