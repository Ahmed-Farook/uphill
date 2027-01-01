package com.uphill.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.uphill.app.data.AppState
import com.uphill.app.data.COMFORTABLE_TASKS_PER_DAY
import com.uphill.app.data.LightMode
import com.uphill.app.data.Scene
import com.uphill.app.data.TaskStore
import com.uphill.app.data.ThemeMode
import com.uphill.app.platform.BackPress
import com.uphill.app.platform.SYNC_AVAILABLE

/** Settings common to every platform; [extras] adds rows that only one of them has, and [widget] its widget's. [onBack] is for a phone, where this is a page. */
@Composable
fun SettingsScreen(state: AppState, contentPadding: PaddingValues, version: String, onBack: (() -> Unit)?, widget: @Composable () -> Unit, extras: @Composable () -> Unit) {
    val settings = state.settings
    if (onBack != null) BackPress(true, onBack)
    Column(Modifier.fillMaxSize().background(P.bg).verticalScroll(rememberScrollState()).padding(contentPadding)) {
        if (onBack != null) Box(Modifier.padding(start = 16.dp, top = 12.dp)) { RoundButton(Icons.Back, "Back", onClick = onBack) }
        ScreenHeader("Settings", "Uphill $version")

        Heading("Scene", first = true)
        Rows {
            SceneChoice(state)
            Fold("Scene light", if (settings.light == LightMode.LAMP) "Same all day" else "Follows the clock", "Same all day keeps each scene in one steady light. Follow the clock shifts from dawn to moonlight.") {
                Segmented(
                    listOf(LightMode.LAMP, LightMode.CLOCK), settings.light,
                    { if (it == LightMode.LAMP) "Same all day" else "Follow the clock" },
                    { TaskStore.setLight(it) },
                )
            }
        }

        Heading("Your day")
        Rows {
            fun name(mode: ThemeMode) = when (mode) { ThemeMode.SYSTEM -> "System"; ThemeMode.LIGHT -> "Light"; ThemeMode.DARK -> "Dark" }
            Fold("Appearance", name(settings.theme)) { Segmented(ThemeMode.entries, settings.theme, ::name, { TaskStore.setTheme(it) }) }
            Fold("Tasks per day", "${settings.dailyCap}", "A short list keeps the hill meaningful.") {
                NumberChoice(
                    listOf(3, 5, 7, COMFORTABLE_TASKS_PER_DAY), settings.dailyCap, { "$it" }, unit = "tasks", range = 1..99,
                    onSet = { TaskStore.setDailyCap(it) },
                    advice = {
                        if (it <= COMFORTABLE_TASKS_PER_DAY) null
                        else "That's a lot for one day. A long list can leave you feeling overloaded, so $COMFORTABLE_TASKS_PER_DAY or fewer usually works better."
                    },
                )
            }
            ReminderSettings(state)
        }

        if (SYNC_AVAILABLE) {
            Heading("Google")
            Rows {
                SyncSettings()
                CalendarSettings()
            }
        }

        Heading(if (M.desktop) "This computer" else "This phone")
        Rows {
            extras()
            widget()
        }

        Heading("Version")
        Rows { VersionRow(version) }
    }
}

@Composable
private fun Heading(text: String, first: Boolean = false) = SectionTitle(text, modifier = Modifier.padding(top = if (first) 0.dp else 22.dp, bottom = 9.dp))

/** Each scene as it would look right now, today's boulder included. */
@Composable
private fun SceneChoice(state: AppState) {
    val scroll = rememberScrollState()
    Row(Modifier.fillMaxWidth().then(if (M.desktop) Modifier else Modifier.horizontalScroll(scroll)).padding(start = 14.dp, end = 14.dp, top = 15.dp, bottom = 10.dp).selectableGroup(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Scene.entries.forEach { scene ->
            val on = scene == state.settings.scene
            Column(
                (if (M.desktop) Modifier.weight(1f) else Modifier.width(80.dp)).clip(RoundedCornerShape(20.dp)).selectable(on, role = Role.RadioButton) { TaskStore.setScene(scene) },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).border(2.dp, if (on) P.primary else Color.Transparent, RoundedCornerShape(20.dp)).padding(5.dp)) {
                    SceneView(state.copy(settings = state.settings.copy(scene = scene)), Modifier.matchParentSize().clip(RoundedCornerShape(15.dp)))
                }
                Text(scene.label, style = Type.small.copy(fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal), color = if (on) P.text else P.textSecondary, maxLines = 1, modifier = Modifier.padding(vertical = 5.dp))
            }
        }
    }
}
