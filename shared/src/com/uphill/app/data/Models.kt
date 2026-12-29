package com.uphill.app.data

import java.time.LocalDate

/** How hard a task pushes the boulder: a light task nudges it, a heavy one heaves it. */
enum class Weight(val units: Int, val label: String) {
    LIGHT(1, "Light"),
    MEDIUM(2, "Medium"),
    HEAVY(3, "Heavy");

    companion object {
        fun fromUnits(units: Int) = entries.firstOrNull { it.units == units } ?: MEDIUM
    }
}

/** One small part of a task. */
data class Step(val text: String, val done: Boolean = false)

data class Task(
    val id: Long,
    val title: String,
    val weight: Weight,
    /** The day the task belongs to, ISO yyyy-MM-dd. A new day starts empty without any midnight job. */
    val date: String,
    val done: Boolean = false,
    /** When its name, day, weight, time or place last changed, and when it was last ticked or unticked. Syncing keeps the later one. */
    val changedAt: Long = 0,
    val tickedAt: Long = 0,
    /** When to remind of it, in minutes since midnight; -1 for never. */
    val time: Int = -1,
    /** Its place in the day's list once the user has moved it. Until then that is the order of creation, which [id] tells. */
    val rank: Long = 0,
    val note: String = "",
    val steps: List<Step> = emptyList(),
    /** When its note or steps last changed. Apart from [changedAt], as versions before 1.13 don't know them. */
    val notedAt: Long = 0,
) {
    val place: Long get() = if (rank > 0) rank else id

    /** How much of it is behind the climber, 0..1. Its steps take it nearly there; ticking it does the rest. */
    val share: Float get() = if (done) 1f else if (steps.isEmpty()) 0f else ALMOST * steps.count { it.done } / steps.size

    companion object { const val ALMOST = 0.9f }
}

/**
 * A focus timer on one task, which is completed when it runs out, or a break if [taskId] is [BREAK].
 * [endsAt] moves on by as long as the timer was paused, once it goes on.
 */
data class FocusSession(
    val taskId: Long,
    val startedAt: Long,
    val endsAt: Long,
    /** Since when it is paused; 0 while it runs. */
    val pausedAt: Long = 0,
    /** How long it was paused before that, in all. */
    val paused: Long = 0,
) {
    val isBreak: Boolean get() = taskId == BREAK
    val running: Boolean get() = pausedAt == 0L
    /** How long it takes in all, without pauses. */
    val length: Long get() = endsAt - startedAt - paused

    fun left(now: Long): Long = (endsAt - if (running) now else pausedAt).coerceAtLeast(0)
    fun worked(now: Long): Long = (length - left(now)).coerceAtLeast(0)
    fun fraction(now: Long): Float = (worked(now).toFloat() / length.coerceAtLeast(1)).coerceIn(0f, 1f)
    fun isOver(now: Long): Boolean = running && now >= endsAt

    fun pause(now: Long): FocusSession = if (running) copy(pausedAt = now) else this
    fun resume(now: Long): FocusSession {
        if (running) return this
        val away = (now - pausedAt).coerceAtLeast(0)
        return copy(endsAt = endsAt + away, pausedAt = 0, paused = paused + away)
    }

    /** With more time, but no more than [MAX_FOCUS_MINUTES] still to go. */
    fun longer(minutes: Int, now: Long): FocusSession =
        copy(endsAt = endsAt + minOf(minutes * 60_000L, MAX_FOCUS_MINUTES * 60_000L - left(now)).coerceAtLeast(0))

    /** Whether it ran its full time and that is news: not if it was cut short, nor long after, as when the device was off. */
    fun justEnded(state: AppState, now: Long): Boolean = state.ended?.startedAt == startedAt && now - endsAt in 0..3600_000

    /** Whether what it left, a question or a word that the break is over, is out of date. */
    fun isStale(now: Long): Boolean = now - endsAt > if (isBreak) 3600_000 else 12 * 3600_000

    companion object { const val BREAK = 0L }
}

const val MAX_FOCUS_MINUTES = 180
/** What one press on the button for more time adds. */
const val MORE_MINUTES = 5

/** What is heard when a focus session or a break is over. The files are named after these; see tools/focus-sound.py. */
enum class Tone(val label: String) {
    BELLS("Bells"), MARIMBA("Marimba"), BOWL("Bowl"), BEEPS("Beeps");

    val file: String get() = name.lowercase()

    companion object {
        /** For how many seconds it can go on: once, or over and over. */
        val SECONDS = listOf(3, 10, 30)
        fun rounds(seconds: Int): Int = if (seconds >= 30) 9 else if (seconds >= 10) 3 else 1
    }
}

/** Where the climb takes place. New ones go last: when two devices disagree, syncing prefers the later one, and versions that don't know it give in. */
enum class Scene(val label: String) { MOUNTAIN("Mountain"), SNOW("Snow"), DESERT("Desert"), FOREST("Forest"), OCEAN("Ocean"), CITY("City"), AUTUMN("Autumn") }

/** How the scene is lit: a fixed warm lamp like a paper lightbox, or light that follows the clock. */
enum class LightMode { LAMP, CLOCK }

/** The colours of the app itself: the system's choice, or always one of the two. */
enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class Settings(
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val light: LightMode = LightMode.LAMP,
    val scene: Scene = Scene.MOUNTAIN,
    val focusMinutes: Int = 25,
    val breakMinutes: Int = 5,
    /** Whether the end of a focus session can be heard, what, and for how many seconds, on this device only. */
    val focusSound: Boolean = true,
    val focusTone: Tone = Tone.BELLS,
    val focusSeconds: Int = 3,
    /** Android only: it rings like an alarm, so also while the phone is on silent. */
    val focusAlarm: Boolean = true,
    val dailyCap: Int = MAX_TASKS_PER_DAY,
    /** Computers only: show the live scene behind the desktop icons. Android asks the system instead. */
    val desktopWallpaper: Boolean = false,
    /** Mac only: also keep a still of the scene as the system wallpaper, which the lock screen shows. */
    val lockScreen: Boolean = false,
    /** The widget's colours: a time of day, or [widgetCustom]. How solid it is, in percent, counts on Android only. */
    val widgetTheme: WidgetTheme = WidgetTheme.AUTO,
    val widgetCustom: WidgetPalette = WidgetTheme.LAMP,
    val widgetOpacity: Int = 100,
    /** The version whose update banner was closed; only a newer one shows it again. */
    val dismissedUpdate: String = "",
    /** The hour for one reminder of an unfinished day, on this device only; 0 for none. */
    val eveningNudge: Int = 0,
    /** Computers only: which keys open the small "Add a task" bar from any other app, as numbered there; 0 for none. */
    val quickKeys: Int = 0,
    /** The Monday of the last week whose look back was opened or waved away on this device. */
    val seenWeek: String = "",
)

data class AppState(
    val tasks: List<Task> = emptyList(),
    val settings: Settings = Settings(),
    /** Days on which every task was finished: each leaves a cairn on the horizon. */
    val summits: Set<String> = emptySet(),
    val focus: FocusSession? = null,
    /** The session that ran out last, until the user says whether its task is finished; or the break, until they have seen that it is over. */
    val ended: FocusSession? = null,
    /** Deleted tasks and when, so that syncing doesn't bring them back. */
    val gone: Map<Long, Long> = emptyMap(),
    /** When the settings that all devices share, the scene, its light and the daily cap, last changed. */
    val settingsAt: Long = 0,
    /** What comes back by itself, and on which days of the week. */
    val repeats: List<Repeat> = emptyList(),
    /** Focus sessions, finished or cut short: when each began and how many minutes it lasted. */
    val focused: Map<Long, Int> = emptyMap(),
) {
    /** Whether the climber pushes on: not in a break, nor while the timer is paused. */
    val pushing: Boolean get() = focus?.let { it.running && !it.isBreak } == true

    /** The task the user is asked about: its session has run out, but only they know if it is finished. */
    val asking: Task? get() = ended?.let { e -> tasks.firstOrNull { it.id == e.taskId && !it.done } }

    fun tasksOn(day: LocalDate): List<Task> {
        val key = day.toString()
        return tasks.filter { it.date == key }.sortedWith(compareBy({ it.place }, { it.id }))
    }

    /** The day's tasks as every list shows them: what is left to do first, then what is done. */
    fun listOn(day: LocalDate): List<Task> = tasksOn(day).sortedBy { it.done }

    /** What is planned for after [day], without the days a repeating task comes back on. */
    fun later(day: LocalDate): List<Task> {
        val key = day.toString()
        return tasks.filter { t -> t.date > key && repeats.none { it.id != t.id && it.made(t) } }.sortedWith(compareBy({ it.date }, { it.done }, { it.place }))
    }

    /** Unfinished tasks from earlier days, offered for carrying over to today. Repeating ones come back anyway. */
    fun leftovers(today: LocalDate): List<Task> {
        val key = today.toString()
        return tasks.filter { !it.done && it.date < key && repeatOf(it) == null }
    }

    /** Consecutive summit days, ending today, or yesterday if today isn't finished yet. */
    fun streak(today: LocalDate): Int {
        var day = if (today.toString() in summits) today else today.minusDays(1)
        var count = 0
        while (day.toString() in summits) {
            count++
            day = day.minusDays(1)
        }
        return count
    }
}

const val MAX_STEPS = 10
const val MAX_STEP_LENGTH = 120
const val MAX_NOTE_LENGTH = 1000

/** The cap until the user picks another. */
const val MAX_TASKS_PER_DAY = 5

/** A day can hold more than this, but Settings says why it may not be a good idea. */
const val COMFORTABLE_TASKS_PER_DAY = 10
