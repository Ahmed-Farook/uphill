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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.semantics.Role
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
    settings: @Composable () -> Unit,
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
            ScreenHeader(if (focus.isBreak) "Break" else "Focus", if (focus.isBreak) "The boulder can wait" else focusName(state, focus)) { settings() }
            HeroCard {
                if (showScene) SceneView(state, Modifier.fillMaxWidth().aspectRatio(1.35f).meltInto(P.hero))
                Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = if (showScene) 8.dp else 20.dp, bottom = 26.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        clock,
                        style = Type.display.copy(fontSize = if (clock.length > 5) 58.sp else 80.sp, lineHeight = 92.sp, fontWeight = FontWeight.ExtraLight, letterSpacing = (-3).sp, fontFeatureSettings = "tnum"),
                        color = if (focus.running) P.onHero else P.heroSoft,
                    )
                    if (!focus.running) Text("Paused", style = Type.label, color = P.heroSoft)
                    Box(Modifier.padding(top = 12.dp).fillMaxWidth().height(5.dp).clip(CircleShape).background(P.heroTrack)) {
                        Box(Modifier.fillMaxWidth(focus.fraction(now).coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(P.accent))
                    }
                }
            }
            Row(Modifier.padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PrimaryButton(if (focus.running) "Pause" else "Resume", Modifier.weight(1f)) { if (focus.running) TaskStore.pauseFocus() else TaskStore.resumeFocus() }
                SecondaryButton("+$MORE_MINUTES min", Modifier.weight(1f)) { TaskStore.extendFocus() }
            }
            SecondaryButton(if (focus.isBreak) "End break" else "End session", Modifier.padding(horizontal = 16.dp)) { TaskStore.stopFocus() }
            if (!focus.isBreak) extras(true)
            if (!notifications.allowed) Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) { NotificationsOff(notifications.ask) }
        } else {
            ScreenHeader("Focus", if (tasks.isEmpty()) "Add a task first" else if (open.isEmpty()) "All done today" else "Ready when you are") { settings() }
            end()
            if (open.isEmpty()) {
                if (showScene) HeroCard { SceneView(state, Modifier.fillMaxWidth().aspectRatio(1.4f)) }
                Text(
                    if (tasks.isEmpty()) "Then come back to focus on it." else "Every task is done today. Enjoy the view.",
                    style = Type.body, color = P.textSecondary,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                )
            } else {
                HeroCard { Column(Modifier.padding(20.dp)) {
                    val name = @Composable {
                        Text("Work on", style = Type.label.copy(fontWeight = FontWeight.Normal), color = P.heroSoft)
                        Text(pick?.title.orEmpty(), style = Type.title, color = P.onHero, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                    }
                    val time = clockText(state.settings.focusMinutes * 60_000L)
                    val clock = @Composable {
                        Text(time, style = Type.display.copy(fontSize = if (M.desktop || time.length > 5) 58.sp else 74.sp, lineHeight = 84.sp, fontWeight = FontWeight.ExtraLight, letterSpacing = (-3).sp, fontFeatureSettings = "tnum"), color = P.onHero)
                    }
                    if (M.desktop) Row(verticalAlignment = Alignment.CenterVertically) { Column(Modifier.weight(1f)) { name() }; clock() }
                    else { name(); clock() }
                    NumberChoice(
                        FOCUS_LENGTHS, state.settings.focusMinutes, { "$it" }, unit = "minutes", range = 1..MAX_FOCUS_MINUTES,
                        onSet = { TaskStore.setFocusMinutes(it) },
                    )
                    VSpace(14.dp)
                    PrimaryButton("Start") {
                        pick?.let {
                            TaskStore.startFocus(it.id, state.settings.focusMinutes)
                            notifications.askOnce() // they tell when the time is up
                        }
                    }
                } }
                val others = open.filter { it.id != pick?.id }
                if (others.isNotEmpty()) {
                    SectionTitle("Or pick another", modifier = Modifier.padding(top = 22.dp, bottom = 9.dp))
                    Rows { others.forEach { t -> LineRow(t.title, Modifier.clickable(role = Role.RadioButton) { selected = t.id }) { Text(t.weight.label, style = Type.label.copy(fontWeight = FontWeight.Normal), color = P.textSecondary) } } }
                }
            }
            SectionTitle("Options", modifier = Modifier.padding(top = 22.dp, bottom = 9.dp))
            Rows {
                FocusChoices(state.settings)
                extras(false)
            }
        }
    }
}

/** What changes rarely, so below the button: the sound at the end, and the break after it. */
@Composable
private fun FocusChoices(settings: Settings) {
    val feedback = rememberFeedback()
    Fold("Sound", if (settings.focusSound) "${settings.focusTone.label}, ${settings.focusSeconds} seconds" else "Silent", if (settings.focusSound) soundNote(settings.focusAlarm) else null) {
        Segmented(Tone.entries + null, settings.focusTone.takeIf { settings.focusSound }, { it?.label ?: "Silent" }, {
            if (it == null) { TaskStore.setFocusSound(false); feedback.hush() } else { TaskStore.setFocusTone(it); feedback.bell(it, Tone.SECONDS.first()) }
        })
        if (settings.focusSound) {
            VSpace(8.dp)
            Segmented(Tone.SECONDS, settings.focusSeconds, { "$it seconds" }, { TaskStore.setFocusSeconds(it); feedback.bell(settings.focusTone, it) })
        }
    }
    if (settings.focusSound && HAS_SILENT_MODE) SwitchRow("Ring even on silent", settings.focusAlarm) {
        TaskStore.setFocusAlarm(it)
        feedback.bell(settings.focusTone, Tone.SECONDS.first())
    }
    Fold("Break", "${settings.breakMinutes} min", "Offered when a focus session is over.") {
        NumberChoice(listOf(5, 10, 15, 20), settings.breakMinutes, { "$it" }, unit = "minutes", range = 1..60, onSet = { TaskStore.setBreakMinutes(it) })
    }
}

/** After a session: asks if the task is finished, then offers a break. [answered] is what the user hears back in between. */
@Composable
fun FocusEnd(state: AppState, answered: String?, modifier: Modifier = Modifier, onAnswered: (String?) -> Unit) {
    val ended = state.ended
    val task = state.asking
    if (ended == null && answered == null) return
    Card(modifier.padding(bottom = 16.dp)) {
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
