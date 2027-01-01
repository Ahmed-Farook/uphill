package com.uphill.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.uphill.app.data.AppState
import com.uphill.app.data.Task
import com.uphill.app.data.TaskStore
import com.uphill.app.data.repeatOf
import com.uphill.app.platform.BackPress
import com.uphill.app.platform.rememberFeedback
import java.time.LocalDate

/** A phone's page for one task: everything there is to change about it, and the way into a focus session. */
@Composable
internal fun TaskPage(state: AppState, task: Task, today: LocalDate, naming: Boolean, topInset: Dp, showBar: Boolean, onFocus: () -> Unit, onClose: () -> Unit) {
    BackPress(true, onClose)
    val feedback = rememberFeedback()
    val day = LocalDate.parse(task.date)
    val list = if (day <= today) LIST_TODAY else if (day == today.plusDays(1)) LIST_TOMORROW else LIST_LATER
    val other = if (day != today) today else today.plusDays(1)
    Column(
        // What lies below must not be pressed through it.
        Modifier.fillMaxSize().background(P.bg).clickable(remember { MutableInteractionSource() }, null) { }.statusBarsPadding().padding(top = topInset),
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            RoundButton(Icons.Back, "Back", onClick = onClose)
            if (list == LIST_TODAY) RoundButton(Icons.Check, if (task.done) "Mark as not done" else "Mark as done", filled = task.done) {
                if (!task.done) feedback.ticked()
                TaskStore.toggle(task.id)
            }
        }
        On(Ground.CARD) {
            Column(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(P.surface)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 24.dp)) {
                    TaskOptions(task, state.repeatOf(task)?.days ?: 0, list, canMove = state.tasksOn(other).size < state.settings.dailyCap, naming = naming, title = Type.display) {
                        TaskStore.move(task.id, other)
                        onClose()
                    }
                }
                if (showBar && !task.done && list == LIST_TODAY) Box(Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
                    PrimaryButton(if (state.focus?.taskId == task.id) "Focusing now" else "Start focus", onClick = onFocus)
                }
            }
        }
    }
}
