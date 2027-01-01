package com.uphill.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.uphill.app.data.AppState
import com.uphill.app.data.MAX_NOTE_LENGTH
import com.uphill.app.data.Plan
import com.uphill.app.data.Repeat
import com.uphill.app.data.Task
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Weight
import com.uphill.app.data.dayName
import com.uphill.app.data.describe
import com.uphill.app.data.readPlan
import com.uphill.app.data.repeatOf
import com.uphill.app.data.timeText
import com.uphill.app.data.weekToShow
import com.uphill.app.platform.BackPress
import com.uphill.app.platform.rememberFeedback
import com.uphill.app.platform.rememberNotifications
import com.uphill.app.scene.SceneModel
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

/** Today's tasks, tomorrow's, or those of later days. The scene is always today's. [showScene] is false when the scene has its own pane beside this one. */
@Composable
fun HomeScreen(
    state: AppState,
    today: LocalDate,
    evening: Boolean,
    navigator: Navigator,
    contentPadding: PaddingValues,
    showScene: Boolean,
    onFocus: (Long) -> Unit,
    settings: @Composable () -> Unit,
) {
    val planning = navigator.list == LIST_TOMORROW
    val later = navigator.list == LIST_LATER
    val tomorrow = today.plusDays(1)
    val day = today.plusDays(navigator.list.toLong())
    val tasks = if (later) state.later(tomorrow) else state.listOn(day)
    var opened by remember(day) { mutableStateOf<Long?>(null) }
    /** The one opened to change its name, rather than for all that can be done with it. */
    var naming by remember(day) { mutableStateOf<Long?>(null) }
    val week = state.weekToShow(today, evening)
    val leftovers = state.leftovers(today).takeIf { navigator.list == LIST_TODAY }.orEmpty()
    val target = SceneModel.target(state)
    val cap = state.settings.dailyCap

    val desktop = M.desktop
    val list = rememberLazyListState()
    val sorter = remember(day) { Sorter(list) }
    // While one is dragged the list shows its new place, but only letting go makes it so.
    val shown = sorter.order?.let { order -> tasks.sortedBy { t -> order.indexOf(t.id).takeIf { it >= 0 } ?: Int.MAX_VALUE } } ?: tasks

    LaunchedEffect(navigator.editing) {
        val id = navigator.editing ?: return@LaunchedEffect
        if (!desktop) return@LaunchedEffect // there it gets a page of its own
        val place = tasks.indexOfFirst { it.id == id }
        if (place >= 0) {
            opened = id
            naming = id
            // The header, the switch between days and the events are always above the tasks.
            if (list.layoutInfo.visibleItemsInfo.none { it.key == id }) list.scrollToItem(3 + place + listOf(showScene, week != null, leftovers.isNotEmpty()).count { it })
        }
        navigator.editing = null
    }

    LazyColumn(Modifier.fillMaxSize().background(P.bg), state = list, contentPadding = contentPadding) {
        item {
            val open = state.tasksOn(today).count { !it.done }
            ScreenHeader("Today", if (target.total == 0) "Nothing planned yet" else if (open == 0) "All done" else if (open == 1) "1 task left" else "$open tasks left") { settings() }
        }
        if (showScene) item {
            Column {
                SceneView(state, Modifier.padding(horizontal = 16.dp).fillMaxWidth().aspectRatio(1.4f).clip(RoundedCornerShape(topStart = CARD_CORNER, topEnd = CARD_CORNER)).meltInto(P.bg))
                Climb(state, Modifier.padding(horizontal = 24.dp))
            }
        }

        week?.let { week ->
            item(key = "week") {
                Card(Modifier.padding(top = if (showScene) 12.dp else 0.dp, bottom = if (showScene) 0.dp else 12.dp)) {
                    Text("Look back on your week", style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = P.text)
                    Text(weekFacts(week), style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(top = 2.dp))
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton("Look back", primary = true) {
                            navigator.week = week.start
                            navigator.tab = TAB_CLIMBS
                            TaskStore.sawWeek(week.start)
                        }
                        PillButton("Not now", primary = false) { TaskStore.sawWeek(week.start) }
                    }
                }
            }
        }

        if (leftovers.isNotEmpty()) {
            item {
                Card(Modifier.padding(top = if (showScene) 12.dp else 0.dp, bottom = if (showScene) 0.dp else 12.dp)) {
                    Text("${leftovers.size} unfinished from before", style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = P.text)
                    Text("Bring them into today, or let them go.", style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(top = 2.dp))
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton("Carry over", primary = true) { TaskStore.carryOver() }
                        PillButton("Let go", primary = false) { TaskStore.dismissLeftovers() }
                    }
                }
            }
        }

        item { AtMost(1.05f) { DaySwitch(navigator.list, if (later) "" else "${tasks.size} of $cap") { navigator.list = it } } }

        if (!later) item(key = "events") { Events(day, today) }

        if (tasks.isEmpty()) {
            item {
                Text(
                    if (later) "Nothing planned further ahead. Type a task with its day, like \u201CDentist Friday 10am\u201D."
                    else if (planning) "What should tomorrow start with? Add up to $cap." else "What would make today a good day? Add up to $cap.",
                    style = Type.caption, color = P.textSecondary,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp),
                )
            }
        }
        items(shown, key = { it.id }) { task ->
            // The tasks of later days belong to different ones, so they keep to those.
            val unfinished = if (later) emptyList() else shown.filter { !it.done }.map { it.id }
            val dragged = sorter.dragged == task.id
            val at = shown.indexOf(task)
            val starts = at == 0 || later && shown[at - 1].date != task.date
            val ends = at == shown.lastIndex || later && shown[at + 1].date != task.date
            val corners = RoundedCornerShape(
                topStart = if (starts) CARD_CORNER else 0.dp, topEnd = if (starts) CARD_CORNER else 0.dp,
                bottomStart = if (ends) CARD_CORNER else 0.dp, bottomEnd = if (ends) CARD_CORNER else 0.dp,
            )
            // A ticked task slides down to the finished ones instead of jumping there.
            Column(if (dragged) Modifier.zIndex(1f).graphicsLayer { translationY = sorter.lift(task.id) } else Modifier.animateItem()) {
                val open = desktop && opened == task.id
                if (later && starts) SectionTitle(dayName(LocalDate.parse(task.date), today), modifier = Modifier.padding(top = if (at == 0) 4.dp else 18.dp, bottom = 9.dp))
                fun show() {
                    naming = null
                    if (desktop) opened = if (open) null else task.id else {
                        navigator.naming = false
                        navigator.opened = task.id
                    }
                }
                On(Ground.CARD) {
                    Column(
                        Modifier.padding(horizontal = 16.dp).fillMaxWidth()
                            .then(if (dragged) Modifier.shadow(10.dp, RoundedCornerShape(18.dp)) else Modifier)
                            .clip(if (dragged) RoundedCornerShape(18.dp) else corners).background(P.surface).then(if (starts || dragged) Modifier else Modifier.lineAbove())
                            .then(if (task.done || unfinished.size < 2 || open) Modifier else Modifier.sortable(sorter, task.id, unfinished) { opened = null }),
                    ) {
                        TaskRow(task, state.repeatOf(task)?.days ?: 0, focusing = state.focus?.taskId == task.id, planned = day != today, open = open, onFocus = { onFocus(task.id) }, onOpen = ::show)
                        AnimatedVisibility(task.steps.isNotEmpty() && !task.done && !open) { StepLines(task, planned = day != today) }
                        AnimatedVisibility(open) {
                            val other = if (day != today) today else tomorrow
                            Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 18.dp)) {
                                TaskOptions(task, state.repeatOf(task)?.days ?: 0, navigator.list, canMove = state.tasksOn(other).size < cap, naming = naming == task.id) { TaskStore.move(task.id, other) }
                            }
                        }
                    }
                }
            }
        }
        val note = when {
            !later && tasks.size >= cap -> if (planning) "Tomorrow's hill is full." else "Today's hill is full. Finish these first."
            // Only until the first day is finished: by then it has been found.
            state.summits.isEmpty() && tasks.count { !it.done } > 1 -> if (desktop) "Drag a task to move it. Point at it and press \u22EF for more." else "Hold a task to move it. Tap it for more."
            else -> null
        }
        if (note != null) item(key = "note") { Text(note, style = Type.caption, color = P.textSecondary, modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) }
        item { VSpace(16.dp) }
    }
}

/** Today, tomorrow or later, as words where a section's title would be. */
@Composable
private fun DaySwitch(selected: Int, count: String, onSelect: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 24.dp, top = if (M.desktop) 0.dp else 18.dp, bottom = 10.dp).selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
        listOf("Today", "Tomorrow", "Later").forEachIndexed { value, label ->
            val on = value == selected
            Text(
                label,
                style = Type.label.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium),
                color = if (on) P.text else P.textSecondary,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (on) P.surface else Color.Transparent)
                    .selectable(on, role = Role.Tab) { onSelect(value) }
                    .padding(horizontal = 15.dp, vertical = if (M.desktop) 7.dp else 11.dp),
            )
        }
        Box(Modifier.weight(1f))
        Text(count, style = Type.label.copy(fontWeight = FontWeight.Normal), color = P.textSecondary, maxLines = 1)
    }
}

/** All there is to change about a task, on a card. When [naming], the cursor is in its name, which a page shows as its [title]. */
@Composable
internal fun TaskOptions(task: Task, days: Int, list: Int, canMove: Boolean, naming: Boolean = false, title: TextStyle? = null, onMove: () -> Unit) {
    val planned = list != LIST_TODAY
    val inList = title == null
    // Unfolded in a list, it opens largely below the edge; then the list moves up to show all of it.
    val view = remember { BringIntoViewRequester() }
    val name = remember { FocusRequester() }
    LaunchedEffect(naming) {
        if (naming) repeat(20) {
            if (runCatching { name.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            delay(25)
        }
        delay(350)
        if (inList) view.bringIntoView()
    }
    @Composable
    fun Heading(text: String, value: String? = null) = Row(Modifier.fillMaxWidth().padding(top = if (inList) 18.dp else 24.dp, bottom = 9.dp)) {
        Text(text, style = Type.label.copy(fontWeight = FontWeight.SemiBold), color = P.text, modifier = Modifier.weight(1f))
        if (value != null) Text(value, style = Type.label.copy(fontWeight = FontWeight.Normal), color = P.textSecondary)
    }
    Column(Modifier.bringIntoViewRequester(view).fillMaxWidth()) {
        val box = if (inList) Modifier.clip(RoundedCornerShape(M.corner)).background(well).padding(horizontal = 14.dp, vertical = 11.dp) else Modifier
        EditField(
            task.title, "Task name", title ?: Type.body.copy(fontWeight = FontWeight.SemiBold), Modifier.fillMaxWidth().then(box).focusRequester(name), needed = true, wraps = true,
        ) { TaskStore.setTitle(task.id, it) }
        EditField(
            task.note, "Note", Type.body, Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp).then(box), hint = "Add a note", lines = 5, limit = MAX_NOTE_LENGTH, soft = true,
        ) { TaskStore.setNote(task.id, it) }
        if (!task.done) Segmented(Weight.entries, task.weight, { it.label }, { TaskStore.setWeight(task.id, it) })
        Heading("Steps", if (task.steps.isEmpty()) null else "${task.steps.count { it.done }} of ${task.steps.size}")
        Steps(task)
        Heading("Repeat", if (days == 0) "Never" else Repeat.describe(days))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            DayOfWeek.entries.forEach { d ->
                val bit = 1 shl d.ordinal
                val on = days and bit != 0
                Box(
                    Modifier.weight(1f).height(if (M.desktop) 34.dp else 44.dp).clip(CircleShape)
                        .background(if (on) P.primary else well)
                        .toggleable(on, role = Role.Checkbox) { TaskStore.setRepeat(task.id, days xor bit) }
                        .semantics { contentDescription = d.getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(d.name.take(1), style = Type.label, color = if (on) P.onPrimary else P.text)
                }
            }
        }
        if (!task.done) {
            Heading("Remind me")
            ReminderChoice(task.time, past = { !planned && it <= LocalTime.now().toSecondOfDay() / 60 }) { TaskStore.setTime(task.id, it) }
        }
        FlowRow(Modifier.padding(top = 24.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (days != Repeat.EVERY_DAY) PillButton("Every day", primary = false) { TaskStore.setRepeat(task.id, Repeat.EVERY_DAY) }
            if (days != 0) {
                if (!task.done) PillButton(when (list) { LIST_TODAY -> "Skip today"; LIST_TOMORROW -> "Skip tomorrow"; else -> "Skip this day" }, primary = false) { TaskStore.delete(task.id) }
                DangerButton("Stop repeating") { TaskStore.stopRepeat(task.id) }
            } else {
                if (!task.done && canMove) PillButton(if (planned) "Move to today" else "Move to tomorrow", primary = false, onClick = onMove)
                if (inList) DangerButton("Delete") { TaskStore.delete(task.id) }
            }
        }
    }
}

/** How far up the hill today is: in words, and a segment for each task. It goes below the scene, on the page. */
@Composable
fun Climb(state: AppState, modifier: Modifier = Modifier) {
    val target = SceneModel.target(state)
    Column(modifier) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val climbing = target.total > 0 && target.done < target.total
            if (climbing) {
                Text("${(target.progress * 100).roundToInt()}%", style = Type.display.copy(fontWeight = FontWeight.Light, fontFeatureSettings = "tnum"), color = P.text, modifier = Modifier.alignByBaseline())
                Text("of the way up", style = Type.label.copy(fontWeight = FontWeight.Normal), color = P.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp).weight(1f).alignByBaseline())
            } else {
                Text(if (target.total == 0) "Resting in the valley" else "Summit reached", style = Type.title.copy(fontWeight = FontWeight.Medium), color = P.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(vertical = 6.dp).alignByBaseline())
            }
            if (target.streak > 0) Text("${target.streak}-day streak", style = Type.label.copy(fontWeight = FontWeight.Normal), color = P.textSecondary, maxLines = 1, modifier = Modifier.padding(start = 8.dp).alignByBaseline())
        }
        val tasks = state.tasksOn(TaskStore.today())
        if (tasks.isNotEmpty()) ProgressSegments(tasks, Modifier.padding(top = 10.dp))
    }
}

/** One segment per task, as wide as its weight and filled as far as it is done; the finished ones come first. */
@Composable
private fun ProgressSegments(tasks: List<Task>, modifier: Modifier) {
    Row(modifier.fillMaxWidth().height(5.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        tasks.sortedByDescending { it.done }.forEach { t ->
            Box(Modifier.weight(t.weight.units.toFloat()).height(5.dp).clip(CircleShape).background(P.track)) {
                Box(Modifier.fillMaxWidth(animateFloatAsState(t.share, tween(350)).value).height(5.dp).clip(CircleShape).background(P.accent))
            }
        }
    }
}

/** What is left to do is as bold as it is heavy. Light is normal rather than thin, which is hard to read. */
private val Task.look get() = when {
    done || weight == Weight.LIGHT -> FontWeight.Normal
    weight == Weight.HEAVY -> FontWeight.Bold
    else -> FontWeight.Medium
}

@Composable
private fun TaskRow(task: Task, days: Int, focusing: Boolean, planned: Boolean, open: Boolean, onFocus: () -> Unit, onOpen: () -> Unit) {
    val feedback = rememberFeedback()
    val pointer = remember { MutableInteractionSource() }
    val hovered by pointer.collectIsHoveredAsState()
    // With a pointer, a row's actions appear when it is hovered; on a phone they are always there.
    val actions by animateFloatAsState(if (hovered || focusing || open || !M.desktop) 1f else 0f, tween(120))
    fun tick() {
        if (!task.done) feedback.ticked()
        TaskStore.toggle(task.id)
    }
    // With a mouse a click anywhere ticks it. A finger has to mean the circle, and opens the task elsewhere.
    // Tomorrow's tasks can't be done yet, so there either opens them.
    val ticks = M.desktop && !planned
    Row(
        Modifier
            .fillMaxWidth()
            .hoverable(pointer)
            .clickable { if (ticks) tick() else onOpen() }
            .padding(start = if (M.desktop) 18.dp else 8.dp, end = if (M.desktop) 12.dp else 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            if (M.desktop) Modifier else Modifier.size(M.hit).clip(CircleShape).then(if (planned) Modifier else Modifier.clickable(role = Role.Checkbox) { tick() }),
            contentAlignment = Alignment.Center,
        ) {
            if (task.done) {
                IconBadge(Icons.Check, filled = true, size = M.check, description = "Done")
            } else if (planned) {
                Box(Modifier.size(M.check), contentAlignment = Alignment.Center) { Box(Modifier.size(7.dp).clip(CircleShape).background(P.textTertiary)) }
            } else {
                Box(Modifier.size(M.check).border(1.6.dp, P.textTertiary, CircleShape).semantics { contentDescription = "Not done" })
            }
        }
        Column(Modifier.weight(1f).padding(start = if (M.desktop) 14.dp else 4.dp, top = M.rowPadding, bottom = M.rowPadding)) {
            Text(
                task.title,
                style = Type.body.copy(fontWeight = task.look),
                color = if (task.done) P.textSecondary else P.text,
                textDecoration = if (task.done) TextDecoration.LineThrough else null,
            )
            Text(
                when {
                    focusing -> "Focusing now"
                    else -> listOfNotNull(
                        task.weight.label,
                        Repeat.describe(days).takeIf { days != 0 },
                        timeText(task.time).takeIf { task.time >= 0 && !task.done },
                        "${task.steps.count { it.done }} of ${task.steps.size} ${if (task.steps.size == 1) "step" else "steps"}".takeIf { task.steps.isNotEmpty() },
                    ).joinToString(" \u00B7 ")
                },
                style = Type.caption,
                color = if (focusing) P.accentText else P.textSecondary,
                modifier = if (M.desktop && !task.done && !focusing) Modifier.clickable { TaskStore.setWeight(task.id, Weight.entries[(task.weight.ordinal + 1) % Weight.entries.size]) } else Modifier,
            )
            if (task.note.isNotEmpty() && !task.done && !open) Text(
                task.note.lineSequence().joinToString(" "), style = Type.caption, color = P.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (!task.done && !planned) {
            Box(Modifier.alpha(actions).size(M.hit).clip(CircleShape).clickable(onClick = onFocus), contentAlignment = Alignment.Center) {
                Icon(Icons.Play, "Focus on this task", tint = if (focusing) P.accentText else if (M.desktop) P.text else P.textSecondary, modifier = Modifier.size(20.dp))
            }
        }
        if (M.desktop) Box(Modifier.alpha(actions).size(M.hit).clip(CircleShape).clickable(onClick = onOpen), contentAlignment = Alignment.Center) {
            Icon(Icons.More, "More", tint = if (open) P.text else P.textSecondary, modifier = Modifier.size(20.dp))
        }
    }
}

/**
 * Where new tasks are typed, over whichever screen: above the keyboard on a phone, a small window on a
 * computer. It stays open for the next task until the user closes it or the [day] is full.
 */
@Composable
internal fun BoxScope.AddSheet(day: LocalDate, onClose: () -> Unit) {
    val state by TaskStore.state.collectAsState()
    val task = rememberNewTask(day) {}
    val focus = remember { FocusRequester() }
    val cap = state.settings.dailyCap
    val full = day <= task.today.plusDays(1) && state.tasksOn(day).size >= cap
    fun take() {
        val room = !full
        task.submit()
        if (room && task.title.isEmpty() && day <= task.today.plusDays(1) && TaskStore.state.value.tasksOn(day).size >= cap) onClose()
    }
    BackPress(true, onClose)
    LaunchedEffect(Unit) {
        // It may still be on its way in.
        repeat(20) {
            withFrameNanos { }
            if (runCatching { focus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            delay(25)
        }
    }
    Box(Modifier.matchParentSize().background(Color.Black.copy(alpha = if (P.dark) 0.6f else 0.4f)).clickable(remember { MutableInteractionSource() }, null, onClickLabel = "Close", onClick = onClose))
    On(Ground.CARD) {
        val corners = if (M.desktop) RoundedCornerShape(CARD_CORNER) else RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
        Column(
            Modifier.align(if (M.desktop) Alignment.Center else Alignment.BottomCenter).padding(if (M.desktop) 20.dp else 0.dp).widthIn(max = if (M.desktop) 480.dp else 640.dp).fillMaxWidth()
                .clip(corners).background(P.surface).onPreviewKeyEvent { e -> (e.key == Key.Escape).also { if (it && e.type == KeyEventType.KeyDown) onClose() } }.clickable(remember { MutableInteractionSource() }, null) { }.navigationBarsPadding().padding(start = 20.dp, end = 14.dp, top = 20.dp, bottom = 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TitleField(
                    task, "Type a task here",
                    Modifier.weight(1f).focusRequester(focus),
                    Type.title.copy(fontWeight = FontWeight.Normal),
                ) { if (task.title.isBlank()) onClose() else take() }
                val ready = task.title.isNotBlank() && !task.full
                PillButton(if (task.title.isBlank()) "Close" else "Add", primary = ready) {
                    if (task.title.isBlank()) onClose() else {
                        take()
                        runCatching { focus.requestFocus() } // a click with a mouse takes it away
                    }
                }
            }
            TaskPlan(task) {
                val added = task.added
                AddHint(
                    added ?: if (full) "${if (day == task.today) "Today" else "Tomorrow"} is full. Say another day, like \u201CFriday\u201D."
                    else if (day > task.today.plusDays(1)) "Say when, like \u201CFriday 10am\u201D or \u201CMarch 3\u201D."
                    else "Try \u201CGym tomorrow 6pm\u201D or \u201CRead every day\u201D.",
                    strong = added != null,
                )
            }
            Segmented(Weight.entries, task.weight, { it.label }, {
                task.weight = it
                runCatching { focus.requestFocus() }
            }, Modifier.padding(top = 10.dp, end = 6.dp))
        }
    }
}

/**
 * The widget's and the shortcut's way to add a task, in a small window of its own: one grey bar, where
 * a tap on the weight pill changes how heavy the task is and the round button adds it.
 */
@Composable
internal fun AddTaskBar(focus: FocusRequester, onAdded: () -> Unit) {
    val task = rememberNewTask(TaskStore.today(), onAdded)
    Column {
        Row(
            Modifier.padding(horizontal = 16.dp).padding(top = 14.dp).fillMaxWidth().height(M.field)
                .clip(CircleShape).background(well).padding(start = if (M.desktop) 14.dp else 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // On a phone the line needs the room.
            if (M.desktop || task.title.isEmpty()) Icon(Icons.Add, null, tint = if (M.desktop) P.textSecondary else P.text, modifier = Modifier.size(if (M.desktop) 18.dp else 22.dp))
            TitleField(task, "Add a task", Modifier.weight(1f).padding(start = if (M.desktop || task.title.isEmpty()) 10.dp else 4.dp).focusRequester(focus)) { task.submit() }
            Text(
                task.weight.label,
                style = Type.label,
                color = P.text,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(P.surface)
                    .clickable { task.weight = Weight.entries[(task.weight.ordinal + 1) % Weight.entries.size] }
                    .padding(horizontal = 12.dp, vertical = if (M.desktop) 5.dp else 8.dp),
            )
            Box(Modifier.padding(start = 8.dp)) {
                IconBadge(Icons.Add, filled = task.title.isNotBlank() && !task.full, size = M.fieldButton, description = "Add task", onClick = { task.submit() })
            }
        }
        Column(Modifier.padding(horizontal = 24.dp)) { TaskPlan(task) { AddHint("Try \u201CGym tomorrow 6pm\u201D or \u201CRead every day\u201D.", strong = false) } }
    }
}

/** A task being typed. A day or time typed along with it is understood, and shown before it counts. [day] is the open list's. */
private class NewTask(private val latest: () -> AppState, private val day: () -> LocalDate, private val onAdded: (Plan) -> Unit) {
    var title by mutableStateOf("")
    var weight by mutableStateOf(Weight.MEDIUM)
    /** The user wants the line as it is, whatever it may seem to say. */
    var asTyped by mutableStateOf(false)
    /** Said for a moment when a task went to another list than the open one. */
    var added by mutableStateOf<String?>(null)

    val today: LocalDate get() = TaskStore.today()
    val cap get() = latest().settings.dailyCap
    val understood get() = if (title.isBlank()) null else readPlan(title, day())
    val plan get() = understood?.takeUnless { asTyped } ?: Plan(title.trim(), day())
    val full get() = title.isNotBlank() && latest().tasksOn(plan.day).size >= cap
    /** A plain task on the open list needs no explaining; one for later always says its day. */
    val explained get() = understood != null || full || title.isNotBlank() && day() > today.plusDays(1)

    fun submit() {
        val now = plan
        if (!TaskStore.add(now.title, weight, now.day, now.time, now.days)) return
        added = if (now.day == day()) null else "Added for ${dayName(now.day, today).replaceFirstChar { if (now.day <= today.plusDays(1)) it.lowercase() else "$it" }}."
        title = ""
        weight = Weight.MEDIUM
        asTyped = false
        onAdded(now)
    }
}

@Composable
private fun rememberNewTask(day: LocalDate, onAdded: () -> Unit): NewTask {
    val state = TaskStore.state.collectAsState()
    val notifications = rememberUpdatedState(rememberNotifications())
    val currentDay = rememberUpdatedState(day)
    val then = rememberUpdatedState(onAdded)
    val task = remember {
        NewTask({ state.value }, { currentDay.value }) { plan ->
            if (plan.time >= 0 && !notifications.value.allowed) notifications.value.ask()
            then.value()
        }
    }
    LaunchedEffect(task.added) {
        delay(5_000)
        task.added = null
    }
    return task
}

@Composable
private fun TitleField(task: NewTask, placeholder: String, modifier: Modifier, style: TextStyle = Type.body, onDone: () -> Unit) = BasicTextField(
    value = task.title,
    onValueChange = {
        task.title = it.take(120)
        if (it.isBlank()) task.asTyped = false
    },
    singleLine = true,
    textStyle = style.copy(color = P.text),
    cursorBrush = SolidColor(P.accentText),
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
    keyboardActions = KeyboardActions(onDone = { onDone() }),
    modifier = modifier.padding(end = 12.dp),
    decorationBox = { field ->
        Box {
            if (task.title.isEmpty()) Text(placeholder, style = style, color = P.textTertiary)
            field()
        }
    },
)

/** What the line will become, where that needs saying, or else what [otherwise] says. */
@Composable
private fun TaskPlan(task: NewTask, otherwise: @Composable () -> Unit) {
    if (!task.explained) return otherwise()
    Row(Modifier.fillMaxWidth().padding(top = 2.dp).heightIn(min = if (M.desktop) 28.dp else 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            if (task.full) "${dayName(task.plan.day, task.today)} is full, with ${task.cap} tasks." else task.plan.describe(task.today),
            style = Type.label, color = if (task.full) P.textSecondary else P.text, modifier = Modifier.weight(1f),
        )
        if (task.understood != null) Text(
            if (task.asTyped) "Use the date" else "Keep as typed", style = Type.label, color = P.textSecondary,
            modifier = Modifier.clip(RoundedCornerShape(50)).clickable { task.asTyped = !task.asTyped }.padding(horizontal = 10.dp, vertical = if (M.desktop) 5.dp else 12.dp),
        )
    }
}

@Composable
private fun AddHint(text: String, strong: Boolean) = Text(
    text, style = Type.caption, color = if (strong) P.text else P.textSecondary,
    modifier = Modifier.padding(top = 6.dp, bottom = 8.dp),
)
