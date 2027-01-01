package com.uphill.app.ui

import androidx.compose.runtime.key
import kotlinx.coroutines.delay
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Alignment
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.Text
import androidx.compose.material3.Icon
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.height
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Spacer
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
            Spacer(Modifier.weight(1f))
            // Up here it is in sight however many steps there are. A repeating task is stopped or skipped further down.
            if ((state.repeatOf(task)?.days ?: 0) == 0) DeleteButton(Modifier.padding(end = if (list == LIST_TODAY) 10.dp else 0.dp)) { TaskStore.delete(task.id) }
            if (list == LIST_TODAY) RoundButton(Icons.Check, if (task.done) "Mark as not done" else "Mark as done", filled = task.done) {
                if (!task.done) feedback.ticked()
                TaskStore.toggle(task.id)
            }
        }
        On(Ground.CARD) {
            Column(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)).background(P.surface)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 22.dp, vertical = 24.dp)) {
                    key(task.id) {
                    TaskOptions(task, state.repeatOf(task)?.days ?: 0, list, canMove = state.tasksOn(other).size < state.settings.dailyCap, naming = naming, title = Type.display) {
                        TaskStore.move(task.id, other)
                        onClose()
                    }
                    }
                }
                if (showBar && !task.done && list == LIST_TODAY) Box(Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
                    PrimaryButton(if (state.focus?.taskId == task.id) "Focusing now" else "Start focus", onClick = onFocus)
                }
            }
        }
    }
}

/** A red bin that asks once more, as a deleted task can't be brought back. */
@Composable
private fun DeleteButton(modifier: Modifier, onDelete: () -> Unit) {
    var sure by remember { mutableStateOf(false) }
    LaunchedEffect(sure) {
        if (sure) {
            delay(4_000)
            sure = false
        }
    }
    Row(
        modifier.height(46.dp).widthIn(min = 46.dp).clip(CircleShape).background(if (sure) P.danger else P.dangerSoft)
            .clickable(role = Role.Button) { if (sure) onDelete() else sure = true }.animateContentSize().padding(horizontal = if (sure) 16.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    ) {
        val color = if (sure) P.surface else P.danger
        Icon(Icons.Bin, if (sure) null else "Delete", tint = color, modifier = Modifier.size(22.dp))
        if (sure) Text("Delete?", style = Type.label.copy(fontWeight = FontWeight.SemiBold), color = color, maxLines = 1)
    }
}
