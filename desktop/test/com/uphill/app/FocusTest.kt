package com.uphill.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import com.uphill.app.data.AppState
import com.uphill.app.data.FocusSession
import com.uphill.app.data.SyncDoc
import com.uphill.app.data.Tone
import com.uphill.app.data.clockText
import com.uphill.app.data.endTitle
import com.uphill.app.data.merge
import com.uphill.app.data.Task
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Weight
import com.uphill.app.data.endText
import com.uphill.app.ui.App
import com.uphill.app.ui.Navigator
import com.uphill.app.ui.UphillTheme
import java.io.File
import java.nio.file.Files
import javax.sound.sampled.AudioSystem
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Which task Focus opens with. */
class FocusTest {
    @get:Rule val rule = createComposeRule()
    /** One store serves all tests here, in the first one's folder. */
    private companion object { val folder: File = Files.createTempDirectory("uphill").toFile() }
    private val focused get() = TaskStore.state.value.run { tasks.firstOrNull { it.id == focus?.taskId }?.title }

    private fun show(phone: Boolean) {
        TaskStore.init(folder)
        TaskStore.stopFocus()
        TaskStore.state.value.tasks.forEach { TaskStore.delete(it.id) }
        TaskStore.setFocusMinutes(25)
        listOf("First", "Second", "Third").forEach { TaskStore.add(it, Weight.MEDIUM) }
        assertEquals(listOf("First", "Second", "Third"), TaskStore.state.value.tasksOn(TaskStore.today()).map { it.title })
        val navigator = Navigator()
        rule.setContent {
            val state by TaskStore.state.collectAsState()
            Box(if (phone) Modifier.requiredSize(412.dp, 740.dp) else Modifier.requiredSize(1000.dp, 740.dp)) {
                UphillTheme(state.settings.theme, desktop = !phone) { App(state, "test", allowTwoPane = !phone, navigator = navigator) }
            }
        }
    }
    private fun play(place: Int) { settle(); press(rule.onAllNodesWithContentDescription("Focus on this task")[place].performScrollTo()); settle() }
    /** Scrolled only just into view, a button may still be behind a phone's floating bar, where a click would miss it. */
    private fun press(node: SemanticsNodeInteraction) = node.performSemanticsAction(SemanticsActions.OnClick)
    private fun tab(name: String) = tap(rule.onNodeWithText(name))
    private fun tap(node: SemanticsNodeInteraction) { settle(); node.performClick(); settle() }
    /** The hill never rests during a session, so waiting for the screen to would take forever: its clock is moved by hand. */
    private fun settle() { if (!rule.mainClock.autoAdvance) rule.mainClock.advanceTimeBy(500) }
    private fun start() {
        rule.onNodeWithText("Start").performScrollTo()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("Start").performClick()
        settle()
    }
    private fun end(button: String = "End session") {
        rule.onNodeWithText(button).performSemanticsAction(SemanticsActions.OnClick) // it may be below the edge
        settle()
        assertEquals(null, TaskStore.state.value.focus)
        rule.mainClock.autoAdvance = true
    }

    @Test fun playOpensItsOwnTaskOnAPhone() = playOpensItsOwnTask(phone = true)

    @Test fun playOpensItsOwnTaskOnAComputer() = playOpensItsOwnTask(phone = false)

    private fun playOpensItsOwnTask(phone: Boolean) {
        show(phone)
        play(1); start()
        assertEquals("Second", focused)

        // Another one's button shows the session under way, and leaves it alone.
        val session = TaskStore.state.value.focus
        tab("Home"); play(2)
        rule.onNodeWithText("End session").assertExists()
        assertEquals(session, TaskStore.state.value.focus)

        // With that over, the one tapped last is next.
        end(); start()
        assertEquals("Third", focused)
    }

    @Test fun theTabStartsWithTheFirstTask() {
        show(phone = true)
        tab("Focus"); start()
        assertEquals("First", focused)
        end()

        // A task picked with its button counts for that visit only.
        tab("Home"); play(2)
        tab("Home"); tab("Focus"); start()
        assertEquals("First", focused)
    }

    @Test fun aTaskGoneMeanwhileGivesWayToTheFirst() {
        show(phone = true)
        play(1)
        rule.runOnIdle { TaskStore.delete(TaskStore.state.value.tasks.first { it.title == "Second" }.id) }
        start()
        assertEquals("First", focused)
        end()

        tab("Home"); play(1)
        rule.runOnIdle { TaskStore.toggle(TaskStore.state.value.tasks.first { it.title == "Third" }.id) }
        start()
        assertEquals("First", focused)
    }

    @Test fun onlyAFullSessionThatJustEndedIsNews() {
        val start = 1_000_000_000L
        val session = FocusSession(1, start, start + 60_000)
        val task = Task(1, "Read", Weight.MEDIUM, "2026-12-28")
        val over = AppState(tasks = listOf(task), ended = session)
        assertTrue(session.justEnded(over, session.endsAt))
        assertTrue(session.justEnded(over, session.endsAt + 5_000))
        assertFalse("ended early", session.justEnded(over, session.endsAt - 1))
        assertFalse("long ago", session.justEnded(over, session.endsAt + 2 * 3600_000))
        assertFalse("still under way", session.justEnded(AppState(listOf(task), focus = session), session.endsAt))
        assertEquals("Did you finish “Read”?", endText(over, session))
    }

    @Test fun pausingStandsStillAndMoreTimeIsAdded() {
        val minute = 60_000L
        val start = 1_000_000_000L
        val running = FocusSession(1, start, start + 25 * minute)
        val paused = running.pause(start + 10 * minute)
        assertEquals(15 * minute, paused.left(start + 200 * minute))
        assertEquals(0.4f, paused.fraction(start + 200 * minute), 0.001f)
        assertFalse(paused.isOver(start + 200 * minute))
        assertEquals("already paused", paused, paused.pause(start + 11 * minute))
        val on = paused.resume(start + 200 * minute)
        assertEquals(15 * minute, on.left(start + 200 * minute))
        assertEquals(25 * minute, on.length)
        assertEquals(20 * minute, on.longer(5, start + 200 * minute).left(start + 200 * minute))
        assertEquals("three hours at most", 180 * minute, generateSequence(on) { it.longer(5, start + 200 * minute) }.elementAt(60).left(start + 200 * minute))
        assertTrue(on.isOver(start + 215 * minute))

        // What counts as work is what was worked, once, at the end.
        val task = Task(1, "Read", Weight.MEDIUM, "2026-12-28")
        val now = System.currentTimeMillis()
        val under = AppState(listOf(task), focus = FocusSession(1, now - 30 * minute, now + 5 * minute, paused = 20 * minute))
        assertEquals(emptyMap<Long, Int>(), TaskStore.stamp(under, under.copy(focus = under.focus!!.pause(now))).focused)
        assertEquals(listOf(10), TaskStore.stamp(under, under.copy(focus = null)).focused.values.toList())
        assertFalse("the climber rests", under.copy(focus = under.focus!!.pause(now)).pushing)
        assertEquals(listOf("0:00", "0:01", "24:35", "1:05:00"), listOf(0L, 1L, 24 * minute + 35_000, 65 * minute).map(::clockText))
    }

    @Test fun aBreakTicksNothingAndIsNoWork() {
        val now = System.currentTimeMillis()
        val rest = FocusSession(FocusSession.BREAK, now - 300_000, now)
        val state = AppState(listOf(Task(1, "Read", Weight.MEDIUM, "2026-12-28")), focus = rest)
        assertFalse(state.pushing)
        assertEquals(emptyMap<Long, Int>(), TaskStore.stamp(state, state.copy(focus = null)).focused)
        assertTrue("news, though no task is done", rest.justEnded(state.copy(focus = null, ended = rest), now))
        assertEquals("Break's over", endTitle(rest))
        assertEquals("syncing leaves it alone", rest, state.merge(SyncDoc.of(AppState())).focus)
    }

    @Test fun aSessionCanBePausedExtendedAndFollowedByABreak() {
        show(phone = true)
        tab("Focus"); start()
        press("Pause"); assertFalse(TaskStore.state.value.focus!!.running)
        val left = TaskStore.state.value.focus!!.left(0)
        press("+5 min"); assertEquals(left + 300_000, TaskStore.state.value.focus!!.left(0))
        TaskStore.save()
        assertEquals("kept", TaskStore.state.value.focus, TaskStore.decode(File(folder, "uphill.json"))!!.focus)
        press("Resume"); assertTrue(TaskStore.state.value.focus!!.running)
        end()

        rule.runOnIdle { TaskStore.startBreak() }
        rule.mainClock.autoAdvance = false
        settle(); settle()
        rule.onNodeWithText("The boulder can wait").assertExists()
        rule.onNodeWithText("End break").performSemanticsAction(SemanticsActions.OnClick)
        settle(); rule.mainClock.autoAdvance = true
        assertEquals(null, TaskStore.state.value.focus)
        assertTrue("no task is ticked", TaskStore.state.value.tasks.none { it.done })
    }

    private fun press(button: String) {
        settle()
        rule.onNodeWithText(button).performSemanticsAction(SemanticsActions.OnClick)
        settle(); settle()
    }

    /** Lets the session under way run out now. */
    private fun runOut() {
        rule.runOnIdle {
            TaskStore.stopFocus()
            val id = TaskStore.state.value.tasks.first { it.title == "First" }.id
            TaskStore.startFocus(id, 0)
            TaskStore.settle()
        }
        settle(); settle()
    }

    @Test fun theUserIsAskedIfTheTaskIsFinished() = answers(phone = true)

    @Test fun theUserIsAskedOnAComputerToo() = answers(phone = false)

    private fun answers(phone: Boolean) {
        show(phone)
        fun done() = TaskStore.state.value.tasks.first { it.title == "First" }.done
        runOut()
        assertFalse("only the user knows", done())
        rule.onNodeWithText("Did you finish “First”?").assertExists() // on Home too
        javax.imageio.ImageIO.write(rule.onRoot().captureToImage().toAwtImage(), "png", File("build/question-$phone.png"))
        TaskStore.save()
        assertEquals("kept", TaskStore.state.value.ended, TaskStore.decode(File(folder, "uphill.json"))!!.ended)
        rule.onNodeWithText("Not yet").performClick(); rule.waitForIdle()
        assertFalse(done())
        rule.onNodeWithText("“First” stays on your list. The boulder waits for you.").assertExists()
        rule.onNodeWithText("No break").performClick(); rule.waitForIdle()
        rule.onNodeWithText("No break").assertDoesNotExist()

        tab("Focus")
        runOut()
        rule.onNodeWithText("Done").performClick(); rule.waitForIdle()
        assertTrue(done())
        assertEquals(null, TaskStore.state.value.ended)
        rule.onNodeWithText("“First” is done. The boulder moved up.").assertExists()
        rule.mainClock.autoAdvance = false
        rule.onNodeWithText("5-minute break").performClick(); settle(); settle()
        assertTrue(TaskStore.state.value.focus!!.isBreak)
        end("End break")
    }

    @Test fun aQuestionEndsWithItsTask() {
        show(phone = true)
        fun first() = TaskStore.state.value.tasks.first { it.title == "First" }.id
        runOut(); rule.runOnIdle { TaskStore.toggle(first()) }
        assertEquals("ticked in the list", null, TaskStore.state.value.ended)
        rule.runOnIdle { TaskStore.toggle(first()) }
        runOut(); rule.runOnIdle { TaskStore.startBreak(); TaskStore.stopFocus() }
        assertEquals("the next one has begun", null, TaskStore.state.value.ended)
        runOut(); rule.runOnIdle { TaskStore.delete(first()) }
        assertEquals("deleted", null, TaskStore.state.value.ended)
        val old = FocusSession(1, 1000, 2000)
        assertTrue(old.isStale(2000 + 13 * 3600_000)); assertFalse(old.isStale(2000 + 11 * 3600_000))
    }

    @Test fun theChoicesAreInTheFocusTab() {
        show(phone = true)
        tap(rule.onNodeWithContentDescription("Settings"))
        for (gone in listOf("Break", "Sound", "Options")) rule.onNodeWithText(gone).assertDoesNotExist()
        tap(rule.onNodeWithContentDescription("Back")); tab("Focus")
        rule.onNodeWithText("Other").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Number of minutes").performTextReplacement("90"); rule.waitForIdle()
        assertEquals(90, TaskStore.state.value.settings.focusMinutes)
        rule.onNodeWithText("1:30:00").assertExists()
        press(rule.onNodeWithText("Sound").performScrollTo()); rule.waitForIdle()
        rule.onNodeWithText("Bowl").performSemanticsAction(SemanticsActions.OnClick); rule.waitForIdle()
        assertEquals(Tone.BOWL, TaskStore.state.value.settings.focusTone)
        rule.onNodeWithText("Bowl, 3 seconds").assertExists(); rule.onNodeWithText("Break").performScrollTo()
        rule.onNodeWithText("Silent").performSemanticsAction(SemanticsActions.OnClick); rule.waitForIdle()
        assertFalse(TaskStore.state.value.settings.focusSound)
        rule.onNodeWithText("10 seconds").assertDoesNotExist()
        TaskStore.setFocusTone(Tone.BELLS)
    }

    @Test fun theSoundCanBeChosenAndTurnedOff() {
        TaskStore.init(folder)
        TaskStore.setFocusTone(Tone.BOWL)
        TaskStore.setFocusSeconds(10)
        TaskStore.setFocusSound(false)
        TaskStore.setFocusAlarm(false)
        TaskStore.save()
        // Uphill also saves by itself, and Windows can't read a file at that very moment.
        val kept = (1..40).firstNotNullOf { TaskStore.decode(File(folder, "uphill.json")) ?: null.also { Thread.sleep(50) } }.settings
        assertFalse(kept.focusAlarm)
        TaskStore.setFocusAlarm(true)
        assertEquals(Triple(false, Tone.BOWL, 10), Triple(kept.focusSound, kept.focusTone, kept.focusSeconds))
        File(folder, "old.json").writeText("""{"tasks":[],"settings":{"focusSound":false}}""")
        assertEquals("as chosen before 1.18", false, TaskStore.decode(File(folder, "old.json"))!!.settings.focusSound)
        TaskStore.setFocusTone(Tone.BELLS)
        assertTrue("choosing one turns it on", TaskStore.state.value.settings.focusSound)
        TaskStore.setFocusSeconds(3)
        for (tone in Tone.entries) {
            val sound = AudioSystem.getAudioInputStream(javaClass.getResource("/${tone.file}.wav"))
            assertEquals(10 / 3f, sound.frameLength / sound.format.frameRate, 0.01f)
        }
    }
}
