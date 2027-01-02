package com.uphill.app.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.uphill.app.data.AppState
import com.uphill.app.data.TaskStore
import com.uphill.app.platform.rememberFeedback
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.delay

private data class Tab(val label: String, val icon: ImageVector, val chosen: ImageVector)

private val TABS = listOf(Tab("Home", Icons.HomeLine, Icons.HomeFull), Tab("Focus", Icons.TimerLine, Icons.TimerFull), Tab("Climbs", Icons.FlagLine, Icons.FlagFull))

const val SUPPORT_PAGE = "https://getuphill.vercel.app/support/"

const val TAB_FOCUS = 1
const val TAB_CLIMBS = 2
const val TAB_SETTINGS = 3

/** Also how many days ahead each list begins. */
const val LIST_TODAY = 0
const val LIST_TOMORROW = 1
const val LIST_LATER = 2

/** Which tab is open, held outside [App] so menus and shortcuts can change it too. */
class Navigator(tab: Int = 0) {
    private var current by mutableIntStateOf(tab)
    /** Where Settings, which has no place in the bar, goes back to. */
    private var before = 0
    var tab: Int
        get() = current
        set(value) {
            if (value == TAB_SETTINGS && current != TAB_SETTINGS) before = current
            current = value
            opened = null
        }

    /** Whether the field for new tasks is open, over whichever tab. */
    var adding by mutableStateOf(false)

    /** The task that has a phone's whole screen, and whether that is to change its name. */
    var opened by mutableStateOf<Long?>(null)
    var naming by mutableStateOf(false)

    /** Which tasks Home lists: today's, tomorrow's or later ones. */
    var list by mutableIntStateOf(LIST_TODAY)

    /** The week, by its Monday, that Climbs should open with; null for this one, closed. */
    var week by mutableStateOf<LocalDate?>(null)

    /** The task of today that Home should unfold, with the cursor in its name. */
    var editing by mutableStateOf<Long?>(null)

    /** The task that Focus should open with; null for the first open one. */
    var picked by mutableStateOf<Long?>(null)

    fun edit(id: Long) {
        tab = 0
        list = LIST_TODAY
        editing = id
    }

    fun focus(id: Long) {
        tab = TAB_FOCUS
        picked = id
    }

    fun newTask() {
        tab = 0
        list = LIST_TODAY
        adding = true
    }

    fun leaveSettings() { tab = before }

    companion object {
        val Saver = Saver<Navigator, Int>({ it.tab }, { Navigator(it) })
    }
}

private fun isEvening() = LocalTime.now().hour >= 17

/**
 * The whole app. A phone, or a narrow window, gets one column with tabs at the bottom. With
 * [allowTwoPane] a wide window fills its left side with the scene and shows the current tab on the
 * right. [topInset] is the height of a title bar the content runs under.
 */
@Composable
fun App(
    state: AppState,
    version: String,
    allowTwoPane: Boolean = false,
    showTabs: Boolean = true,
    navigator: Navigator = rememberSaveable(saver = Navigator.Saver) { Navigator() },
    topInset: Dp = 0.dp,
    widgetSettings: @Composable () -> Unit = {},
    focusExtras: @Composable (running: Boolean) -> Unit = {},
    settingsExtras: @Composable () -> Unit = {},
) {
    var today by remember { mutableStateOf(TaskStore.today()) }
    var evening by remember { mutableStateOf(isEvening()) }
    /** What the user hears after answering whether a task is finished, with a break on offer. */
    var answered by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.focus, state.ended) { if (state.focus != null || state.ended != null) answered = null }
    val feedback = rememberFeedback()

    // Watches the clock: ends a focus session on time and starts a fresh list after midnight.
    LaunchedEffect(state.focus) {
        while (true) {
            if (today != TaskStore.today()) navigator.list = LIST_TODAY // it has come
            today = TaskStore.today()
            evening = isEvening()
            TaskStore.settle()
            val focus = state.focus
            val left = if (focus == null || !focus.running) Long.MAX_VALUE else focus.left(System.currentTimeMillis())
            if (focus != null && left <= 0) {
                feedback.sessionEnded() // a buzz in the hand; the sound comes from the Notifier
                TaskStore.settle()
                break
            }
            delay(left.coerceIn(50, 30_000))
        }
    }

    val phone = !M.desktop
    val opened = navigator.opened?.takeIf { phone }?.let { id -> state.tasks.firstOrNull { it.id == id } }
    // Deleted, here or on another device.
    LaunchedEffect(opened == null) { if (opened == null) navigator.opened = null }
    LaunchedEffect(navigator.editing) {
        val id = navigator.editing ?: return@LaunchedEffect
        if (phone) {
            navigator.naming = true
            navigator.opened = id
            navigator.editing = null
        }
    }

    @Composable
    fun Screen(showScene: Boolean, room: Dp) {
        val padding = PaddingValues(bottom = room)
        val settings = @Composable {
            if (showScene) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SupportButton()
                RoundButton(Icons.Options, "Settings") { navigator.tab = TAB_SETTINGS }
            }
        }
        Crossfade(navigator.tab, animationSpec = tween(160)) { tab -> when (tab) {
            0 -> HomeScreen(state, today, evening, navigator, padding, showScene, onFocus = navigator::focus, settings)
            TAB_FOCUS -> PomodoroScreen(state, today, navigator, padding, showScene, focusExtras, settings) { FocusEnd(state, answered) { answered = it } }
            TAB_CLIMBS -> ClimbsScreen(state, today, navigator, padding, settings)
            else -> SettingsScreen(state, padding, version, if (showScene) navigator::leaveSettings else null, widgetSettings, settingsExtras)
        } }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(P.bg)) {
        if (allowTwoPane && maxWidth >= 780.dp) {
            // The tasks are what gets used, so they take the larger share.
            val pane = (maxWidth * 0.6f).coerceIn(460.dp, 860.dp)
            Row(Modifier.fillMaxSize()) {
                // A Mac's window buttons are above the scene: on its round corner they would look misplaced.
                Column(Modifier.weight(1f).fillMaxHeight().padding(start = 12.dp, top = maxOf(12.dp, topInset), bottom = 12.dp)) {
                    SceneView(state, Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(topStart = CARD_CORNER, topEnd = CARD_CORNER)).meltInto(P.bg))
                    Climb(state, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
                }
                Column(Modifier.width(pane).fillMaxHeight().padding(horizontal = 12.dp)) {
                    TopTabs(navigator)
                    UpdateBanner(state, version)
                    if (navigator.tab == 0) FocusEnd(state, answered, Modifier.padding(top = 12.dp)) { answered = it }
                    Box(Modifier.weight(1f)) { Screen(showScene = false, 24.dp) }
                }
            }
        } else {
            val bar = showTabs && navigator.tab != TAB_SETTINGS
            Column(Modifier.fillMaxSize().statusBarsPadding().padding(top = topInset)) {
                UpdateBanner(state, version)
                if (navigator.tab == 0) FocusEnd(state, answered, Modifier.padding(top = 12.dp)) { answered = it }
                Box(Modifier.weight(1f)) { Screen(showScene = true, if (bar) 120.dp else 40.dp) }
            }
            if (bar) { val place = Modifier.align(Alignment.BottomCenter); AtMost(1.1f) { TabBar(navigator, place) } }
            if (opened != null) TaskPage(
                state, opened, today, navigator.naming, topInset, showTabs,
                onFocus = { navigator.focus(opened.id) }, onClose = { navigator.opened = null },
            )
        }
        if (navigator.adding) {
            // Everywhere but on another day's list, a new task is for today.
            AddSheet(if (navigator.tab == 0) today.plusDays(navigator.list.toLong()) else today) { navigator.adding = false }
        }
    }
}

/** A phone's floating bar, and beside it the way to add a task from any tab. */
@Composable
private fun TabBar(navigator: Navigator, modifier: Modifier) {
    Box(modifier.fillMaxWidth().background(Brush.verticalGradient(0f to P.bg.copy(alpha = 0f), 0.6f to P.bg)).navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 28.dp, bottom = 12.dp)) {
        Row(Modifier.widthIn(max = 460.dp).align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val shade = if (P.dark) Color.Black else P.hero
            Row(
                Modifier.weight(1f).height(64.dp).shadow(12.dp, CircleShape, ambientColor = shade, spotColor = shade).clip(CircleShape).background(P.surface).padding(horizontal = 8.dp).selectableGroup(),
            ) {
                TABS.forEachIndexed { i, t -> TabItem(t, i == navigator.tab, Modifier.weight(1f).fillMaxHeight()) { navigator.tab = i } }
            }
            Row(
                Modifier.height(64.dp).shadow(12.dp, CircleShape, ambientColor = shade, spotColor = shade).clip(CircleShape).background(P.primary)
                    .clickable(role = Role.Button) { navigator.adding = true }.padding(start = 18.dp, end = 24.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Add, null, tint = P.onPrimary, modifier = Modifier.size(22.dp))
                Text("Add", style = Type.body.copy(fontWeight = FontWeight.SemiBold), color = P.onPrimary)
            }
        }
    }
}

/** Opens the website's page with the ways to tip, so those can change without a new version. Google Play doesn't allow such a link. */
@Composable
private fun SupportButton() {
    val links = LocalUriHandler.current
    RoundButton(Icons.Cup, "Support Uphill") { runCatching { links.openUri(SUPPORT_PAGE) } }
}

/** The same above the pane of a wide window. */
@Composable
private fun TopTabs(navigator: Navigator) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.clip(CircleShape).background(P.surface).padding(4.dp).selectableGroup()) {
            TABS.forEachIndexed { i, t ->
                val on = i == navigator.tab
                val color = if (on) P.text else P.textSecondary
                Row(
                    Modifier.clip(CircleShape).background(animateColorAsState(if (on) P.surfaceStrong else P.surface, tween(160)).value)
                        .selectable(on, role = Role.Tab) { navigator.tab = i }.padding(horizontal = 13.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(if (on) t.chosen else t.icon, null, tint = color, modifier = Modifier.size(17.dp))
                    Text(t.label, style = Type.label.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Medium), color = color, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.weight(1f))
        SupportButton()
        RoundButton(Icons.Options, "Settings", filled = navigator.tab == TAB_SETTINGS) { navigator.tab = TAB_SETTINGS }
        Row(
            Modifier.height(40.dp).clip(CircleShape).background(P.primary).clickable(role = Role.Button) { navigator.adding = true }.padding(start = 12.dp, end = 17.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(Icons.Add, null, tint = P.onPrimary, modifier = Modifier.size(18.dp))
            Text("Add a task", style = Type.label.copy(fontWeight = FontWeight.SemiBold), color = P.onPrimary, maxLines = 1)
        }
    }
}

@Composable
private fun TabItem(tab: Tab, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color = if (on) P.primary else P.textSecondary
    Column(
        modifier.selectable(on, remember { MutableInteractionSource() }, indication = null, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(if (on) tab.chosen else tab.icon, null, tint = color, modifier = Modifier.size(23.dp))
        Text(tab.label, style = Type.small.copy(fontWeight = if (on) FontWeight.Bold else FontWeight.Medium), color = color, maxLines = 1, modifier = Modifier.padding(top = 3.dp))
    }
}
