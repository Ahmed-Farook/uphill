package com.uphill.app

import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.input.key.Key
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import com.uphill.app.platform.QUICK_KEYS
import com.uphill.app.ui.P
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.uphill.app.data.AppState
import com.uphill.app.data.Repeat
import com.uphill.app.data.Step
import com.uphill.app.data.SyncDoc
import com.uphill.app.data.TaskStore
import com.uphill.app.data.ThemeMode
import com.uphill.app.data.Weight
import com.uphill.app.data.merge
import com.uphill.app.data.repeatOf
import com.uphill.app.scene.SceneModel
import com.uphill.app.ui.App
import com.uphill.app.ui.LIST_LATER
import com.uphill.app.ui.Navigator
import com.uphill.app.ui.UphillTheme
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import javax.imageio.ImageIO
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Notes, steps, and tasks typed with a day or time. */
class DetailsTest {
    @get:Rule val rule = createComposeRule()
    private val today get() = LocalDate.now()
    /** One store serves all tests here, in the first one's folder. */
    private companion object { val folder: File = Files.createTempDirectory("uphill").toFile() }
    private fun task(title: String) = TaskStore.state.value.tasks.first { it.title == title }
    private fun open() {
        TaskStore.init(folder)
        TaskStore.state.value.tasks.forEach { TaskStore.delete(it.id) }
        TaskStore.setTheme(ThemeMode.LIGHT); TaskStore.setDailyCap(5)
    }
    private fun show(width: Int, height: Int, phone: Boolean, navigator: Navigator = Navigator()) = rule.setContent {
        val state by TaskStore.state.collectAsState()
        Box(Modifier.requiredSize(width.dp, height.dp).testTag("app")) {
            UphillTheme(state.settings.theme, desktop = !phone) { App(state, "test", allowTwoPane = !phone, navigator = navigator) }
        }
    }
    private fun save(name: String) { rule.waitForIdle(); ImageIO.write(rule.onNodeWithTag("app").captureToImage().toAwtImage(), "png", File("build/$name.png")) }

    @Test fun computerSettings() {
        open()
        TaskStore.setDesktopWallpaper(true); TaskStore.setQuickKeys(1)
        System.setProperty("jpackage.app-path", "Uphill")
        rule.setContent {
            val state by TaskStore.state.collectAsState()
            Box(Modifier.requiredSize(560.dp, 720.dp).testTag("app")) {
                UphillTheme(state.settings.theme, desktop = true) {
                    Column(Modifier.background(P.bg).fillMaxSize()) {
                        WallpaperSettings(state.settings.desktopWallpaper, false)
                        QuickAddSettings(state.settings.quickKeys, failed = false)
                    }
                }
            }
        }
        rule.onNodeWithText("Live wallpaper").performClick(); rule.onNodeWithText("Quick add").performClick()
        rule.onNodeWithText(QUICK_KEYS[1]).performClick()
        rule.waitForIdle()
        assertEquals(2, TaskStore.state.value.settings.quickKeys)
        save("computer-settings")
        System.clearProperty("jpackage.app-path")
        TaskStore.setDesktopWallpaper(false); TaskStore.setQuickKeys(0)
    }

    @Test fun notesAndStepsOnScreen() {
        open()
        TaskStore.add("Finish the slides", Weight.HEAVY); TaskStore.add("Read", Weight.LIGHT)
        show(1000, 900, phone = false)
        rule.onAllNodesWithContentDescription("More")[0].performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Note").performTextInput("Ten minutes at most\nAsk Sam for the numbers")
        val new = rule.onNodeWithContentDescription("New step")
        for (step in listOf("Outline", "Pictures", "Practise")) { new.performTextInput(step); new.performImeAction() }
        rule.waitForIdle()
        assertEquals("leaving the note keeps it", "Ten minutes at most\nAsk Sam for the numbers", task("Finish the slides").note)
        new.performTextInput("Send")
        rule.onNodeWithContentDescription("Step 2").performTextReplacement("Charts")
        save("details-open")
        rule.onAllNodesWithContentDescription("More")[0].performClick() // closing keeps what was being typed, once
        rule.waitForIdle()
        assertEquals(listOf("Outline", "Charts", "Practise", "Send"), task("Finish the slides").steps.map { it.text })

        rule.onNodeWithText("Charts").performClick(); rule.onNodeWithText("Outline").performClick()
        rule.waitForIdle()
        assertEquals(listOf(true, true, false, false), task("Finish the slides").steps.map { it.done })
        assertTrue("a step does not tick the task", !task("Finish the slides").done)
        assertEquals("half of nearly all of 3 out of 4", 0.9f * 0.5f * 3 / 4, SceneModel.target(TaskStore.state.value).progress, 0.001f)
        rule.onNodeWithText("Heavy \u00B7 2 of 4 steps").assertExists()
        save("details-list")

        rule.onAllNodesWithContentDescription("More")[0].performClick(); rule.waitForIdle()
        rule.onNodeWithContentDescription("Remove step 1").performClick(); rule.waitForIdle()
        rule.onNodeWithContentDescription("Step 1").performTextReplacement(""); rule.onNodeWithContentDescription("Step 1").performImeAction(); rule.waitForIdle()
        assertEquals(listOf(Step("Practise"), Step("Send")), task("Finish the slides").steps)

        // All of it comes back after a restart.
        TaskStore.save()
        assertEquals(TaskStore.state.value, TaskStore.decode(File(folder, "uphill.json")))
    }

    @Test fun typesADayAndTime() {
        open()
        val navigator = Navigator()
        show(360, 760, phone = true, navigator)
        val field = rule.onNode(hasSetTextAction())
        fun openField() { rule.onNodeWithText("Add").performClick(); rule.waitForIdle(); field.assertIsFocused() }
        fun close() { rule.onNodeWithText("Close").performClick(); rule.waitForIdle() }
        openField()
        field.performTextInput("gym tomorrow 6pm")
        rule.onNodeWithText("Tomorrow \u00B7 6:00 PM").assertExists(); save("quick-phone")
        field.performImeAction(); rule.waitForIdle()
        assertEquals("${today.plusDays(1)}" to 18 * 60, task("Gym").let { it.date to it.time })
        rule.onNodeWithText("Added for tomorrow.").assertExists()

        field.performTextInput("Read every day"); field.performImeAction(); rule.waitForIdle()
        assertEquals("$today" to 127, task("Read").let { it.date to TaskStore.state.value.repeatOf(it)?.days })
        assertEquals(7, TaskStore.state.value.tasks.count { it.title == "Read" })

        field.performTextInput("Watch it tomorrow"); rule.onNodeWithText("Keep as typed").performClick(); field.performImeAction(); rule.waitForIdle()
        assertEquals("$today", task("Watch it tomorrow").date)

        field.performTextInput("Dentist in 9 days"); field.performImeAction(); rule.waitForIdle()
        field.performTextInput("Pay rent in 2 weeks 9am"); field.performImeAction(); rule.waitForIdle()
        TaskStore.setSteps(task("Dentist").id) { listOf(Step("Bring the card")) }
        close(); rule.onNodeWithText("Later").performClick(); rule.waitForIdle()
        assertEquals(LIST_LATER, navigator.list)
        assertEquals("what repeats is not listed day by day", listOf("Dentist", "Pay rent"), TaskStore.state.value.later(today.plusDays(1)).map { it.title })
        rule.onNodeWithText("Bring the card").assertExists()
        openField(); field.performTextInput("Call home"); save("later-phone")
        rule.onNode(hasSetTextAction()).performImeAction(); rule.waitForIdle()
        assertEquals("${today.plusDays(2)}", task("Call home").date)

        close(); TaskStore.setDailyCap(3); rule.onNodeWithText("Tomorrow").performClick(); rule.waitForIdle() // Gym and Read
        openField(); field.performTextInput("One"); rule.onNode(hasSetTextAction()).performImeAction(); rule.waitForIdle()
        rule.onNodeWithText("Tomorrow's hill is full.").assertExists()
        rule.onNodeWithText("Later").performClick(); rule.waitForIdle()
        openField(); field.performTextInput("Two tomorrow"); rule.waitForIdle()
        rule.onNodeWithText("Tomorrow is full, with 3 tasks.").assertExists()
        rule.onNode(hasSetTextAction()).performImeAction(); rule.waitForIdle()
        assertTrue(TaskStore.state.value.tasks.none { it.title == "Two" })
        TaskStore.stopRepeat(task("Read").id)
    }

    @Test fun addButtonAndWeights() {
        open()
        val navigator = Navigator()
        show(360, 760, phone = true, navigator)
        val field = rule.onNode(hasSetTextAction())
        save("add-closed")
        field.assertDoesNotExist()
        rule.onNodeWithText("Add").performClick(); rule.waitForIdle()
        field.assertIsFocused() // without a second tap
        field.performTextInput("Buy milk")
        rule.onNodeWithText("Heavy").performClick(); save("add-open")
        rule.onAllNodesWithText("Add")[1].performClick(); rule.waitForIdle()
        assertEquals(Weight.HEAVY, task("Buy milk").weight)
        field.assertIsFocused() // ready for the next one, which starts at Medium again
        field.performTextInput("Read"); field.performImeAction(); rule.waitForIdle()
        assertEquals(Weight.MEDIUM, task("Read").weight)
        field.assertIsFocused()
        rule.onNodeWithText("Close").performClick(); rule.waitForIdle()
        field.assertDoesNotExist()
        rule.onNodeWithText("Add").performClick(); rule.waitForIdle()
        field.performKeyInput { pressKey(Key.Escape) }; rule.waitForIdle()
        field.assertDoesNotExist()

        // From another tab it adds to today and stays there; a menu or a shortcut goes to Home.
        navigator.tab = 1; rule.waitForIdle()
        navigator.adding = true; rule.waitForIdle()
        field.assertIsFocused(); field.performImeAction(); rule.waitForIdle()
        assertEquals(1, navigator.tab)
        navigator.newTask(); rule.waitForIdle()
        field.assertIsFocused(); field.performImeAction(); rule.waitForIdle()
        assertEquals(0, navigator.tab)

        // The last one that fits closes it. After that it can still add to another day.
        TaskStore.setDailyCap(3); rule.waitForIdle()
        rule.onNodeWithText("Add").performClick(); rule.waitForIdle()
        field.performTextInput("Three"); field.performImeAction(); rule.waitForIdle()
        field.assertDoesNotExist()
        rule.onNodeWithText("Today's hill is full. Finish these first.").assertExists()
        rule.onNodeWithText("Add").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Today is full. Say another day, like \u201CFriday\u201D.").assertExists()
        field.performTextInput("Four tomorrow"); field.performImeAction(); rule.waitForIdle()
        assertEquals("${today.plusDays(1)}", task("Four").date)
    }

    /** On a phone the circle ticks, and the rest of the row opens the task's own page. */
    @Test fun aTasksOwnPage() {
        open()
        TaskStore.add("Finish the slides", Weight.HEAVY)
        val navigator = Navigator()
        show(390, 760, phone = true, navigator)
        rule.onNodeWithText("Finish the slides").performClick(); rule.waitForIdle()
        assertTrue(!task("Finish the slides").done)
        rule.onNodeWithContentDescription("Note").performTextInput("Ask Lena")
        rule.onNodeWithContentDescription("New step").performTextInput("Pictures"); rule.onNodeWithContentDescription("New step").performImeAction()
        rule.waitForIdle(); save("page-open")
        rule.onNodeWithContentDescription("Mark as done").performClick(); rule.waitForIdle()
        assertTrue(task("Finish the slides").done)
        rule.onNodeWithContentDescription("Mark as not done").performClick(); rule.waitForIdle()
        rule.onNodeWithContentDescription("Back").performClick(); rule.waitForIdle()
        assertEquals("Ask Lena" to listOf("Pictures"), task("Finish the slides").let { it.note to it.steps.map { s -> s.text } })
        rule.onNodeWithContentDescription("Not done").performClick(); rule.waitForIdle()
        assertTrue(task("Finish the slides").done)
        TaskStore.toggle(task("Finish the slides").id)
        rule.onNodeWithText("Finish the slides").performClick(); rule.waitForIdle()
        rule.onNodeWithText("Start focus").performClick(); rule.waitForIdle()
        assertEquals(1, navigator.tab); rule.onNodeWithText("Work on").assertExists()
        rule.runOnIdle { navigator.edit(task("Finish the slides").id) }; rule.waitForIdle()
        // Repeating has buttons of its own. Once that is stopped it can be deleted again, and the page stays open throughout.
        rule.onNodeWithText("Every day").performScrollTo().performClick(); rule.waitForIdle()
        rule.onNodeWithContentDescription("Delete").assertDoesNotExist()
        rule.onNodeWithText("Stop repeating").performScrollTo().performClick(); rule.waitForIdle()
        assertEquals(task("Finish the slides").id, navigator.opened)
        rule.onNodeWithContentDescription("Delete").performClick(); rule.waitForIdle()
        assertTrue("asks first", TaskStore.state.value.tasks.any { it.title == "Finish the slides" })
        save("page-delete")
        rule.onNodeWithText("Delete?").performClick(); rule.waitForIdle()
        assertTrue(TaskStore.state.value.tasks.none { it.title == "Finish the slides" })
        assertEquals(null, navigator.opened)
    }

    /** To look at: every screen, in both themes. */
    @Test fun everyScreen() {
        open()
        TaskStore.add("Finish the slides", Weight.HEAVY, time = 14 * 60); TaskStore.add("Water the plants", Weight.LIGHT); TaskStore.add("Morning walk", Weight.MEDIUM, days = Repeat.EVERY_DAY)
        TaskStore.toggle(task("Morning walk").id)
        TaskStore.setNote(task("Finish the slides").id, "Ask Lena for the sales numbers."); TaskStore.setSteps(task("Finish the slides").id) { listOf(Step("Pick the pictures", true), Step("Write the last page")) }
        val navigator = Navigator()
        var phone by mutableStateOf(true)
        rule.setContent {
            val state by TaskStore.state.collectAsState()
            val shown = state.copy(summits = (1L..9L).map { "${today.minusDays(it)}" }.toSet())
            Box((if (phone) Modifier.requiredSize(390.dp, 768.dp) else Modifier.requiredSize(1024.dp, 740.dp)).testTag("app")) {
                UphillTheme(state.settings.theme, desktop = !phone) { App(shown, "1.19.0", allowTwoPane = !phone, navigator = navigator) }
            }
        }
        for (kind in listOf("phone", "computer")) for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            rule.runOnIdle { phone = kind == "phone"; TaskStore.setTheme(theme); navigator.tab = 0 }
            val name = "look-$kind-${theme.name.lowercase()}"
            save("$name-1home")
            rule.runOnIdle { navigator.adding = true }; save("$name-2add"); rule.runOnIdle { navigator.adding = false }
            if (phone) { rule.runOnIdle { navigator.opened = task("Finish the slides").id }; save("$name-3task"); rule.runOnIdle { navigator.opened = task("Water the plants").id }; save("$name-3plain"); rule.runOnIdle { navigator.opened = task("Morning walk").id }; save("$name-3repeat"); rule.runOnIdle { navigator.opened = null } }
            listOf(1 to "4focus", 2 to "5climbs", 3 to "6settings").forEach { (tab, file) -> rule.runOnIdle { navigator.tab = tab }; save("$name-$file") }
        }
        rule.runOnIdle { TaskStore.stopRepeat(task("Morning walk").id) }
    }

    /** To look at: heavier is bolder, and what is done is not. */
    @Test fun heavierIsBolder() {
        open()
        TaskStore.add("Finish the slides", Weight.HEAVY); TaskStore.add("Morning walk", Weight.MEDIUM); TaskStore.add("Water the plants", Weight.LIGHT)
        TaskStore.add("Clean the kitchen", Weight.HEAVY); TaskStore.toggle(task("Clean the kitchen").id)
        show(390, 760, phone = true); save("details-weights")
    }

    /** What a click on a task's text in the widget asks for. */
    @Test fun editsTheNameFromTheWidget() {
        open(); TaskStore.setDailyCap(10)
        val long = "Send the quarterly report to the whole team and ask everyone to read it before the meeting on Friday"
        (1..8).forEach { TaskStore.add("Task $it", Weight.LIGHT) }
        TaskStore.add(long, Weight.HEAVY)
        val navigator = Navigator()
        show(390, 640, phone = true, navigator)
        rule.runOnIdle { navigator.list = LIST_LATER; navigator.tab = 3 }
        rule.runOnIdle { navigator.edit(task(long).id) }
        rule.waitUntil(5_000) { rule.onAllNodes(hasContentDescription("Task name") and isFocused()).fetchSemanticsNodes().isNotEmpty() }
        save("details-widget-edit")
        val name = rule.onNodeWithContentDescription("Task name")
        name.assertIsDisplayed()
        name.performTextInput(" at noon") // the cursor waits at the end
        name.performTextInput("\n") // Enter
        rule.waitForIdle()
        assertTrue(TaskStore.state.value.tasks.any { it.title == "$long at noon" })
        // Gone in the meantime: the app just opens.
        rule.runOnIdle { navigator.edit(1L) }
        rule.waitForIdle()
        assertEquals(null, navigator.editing)
    }

    @Test fun looksRightWhenDark() {
        open(); TaskStore.setTheme(ThemeMode.DARK)
        TaskStore.add("Finish the slides", Weight.HEAVY); TaskStore.setNote(task("Finish the slides").id, "Ten minutes at most")
        TaskStore.setSteps(task("Finish the slides").id) { listOf(Step("Outline", true), Step("Charts"), Step("A rather long step that will need to go on to a second line to fit")) }
        TaskStore.add("Read", Weight.LIGHT)
        show(320, 760, phone = true); save("details-narrow")
        rule.onNodeWithText("Finish the slides").performClick(); save("details-phone-open")
    }

    @Test fun repeatsWithItsSteps() {
        open()
        TaskStore.add("Clean", Weight.LIGHT, days = Repeat.EVERY_DAY)
        val id = task("Clean").id
        TaskStore.setSteps(id) { listOf(Step("Kitchen"), Step("Bath")) }; TaskStore.setNote(id, "Cloths under the sink")
        TaskStore.tickStep(id, 0)
        val s = TaskStore.state.value
        assertEquals(listOf(true, false), s.tasksOn(today).single().steps.map { it.done })
        assertEquals("tomorrow starts afresh", listOf(Step("Kitchen"), Step("Bath")), s.tasksOn(today.plusDays(1)).single().steps)
        assertEquals("Cloths under the sink", s.tasksOn(today.plusDays(1)).single().note)
        // Another device hears of it, and a version that knows nothing of notes can't take them away.
        assertEquals(SyncDoc.of(s).tasks, AppState().merge(SyncDoc.decode(SyncDoc.of(s).encode())!!).tasks)
        val old = SyncDoc.of(s).let { d ->
            d.copy(tasks = d.tasks.map { it.copy(title = "Tidy", changedAt = it.changedAt + 5, note = "", steps = emptyList(), notedAt = 0) },
                repeats = d.repeats.map { it.copy(title = "Tidy", changedAt = it.changedAt + 5, note = "", steps = emptyList(), notedAt = 0) })
        }
        val both = s.merge(old)
        assertEquals("Tidy" to listOf(true, false), both.tasksOn(today).single().let { it.title to it.steps.map { step -> step.done } })
        assertEquals("Tidy" to "Cloths under the sink", both.repeats.single { it.id == s.repeatOf(task("Clean"))!!.id }.let { it.title to it.note })
    }
}
