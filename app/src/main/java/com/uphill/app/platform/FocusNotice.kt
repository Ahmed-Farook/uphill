package com.uphill.app.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import com.uphill.app.R
import com.uphill.app.data.AppState
import com.uphill.app.data.FocusSession
import com.uphill.app.data.MORE_MINUTES
import com.uphill.app.data.TaskStore
import com.uphill.app.data.Tone
import com.uphill.app.data.answerText
import com.uphill.app.data.clockText
import com.uphill.app.data.endText
import com.uphill.app.data.endTitle
import com.uphill.app.data.focusName
import com.uphill.app.ui.MainActivity

/** What the buttons under the timer ask of [ReminderReceiver]. */
const val PAUSE_FOCUS = "com.uphill.app.PAUSE_FOCUS"
const val RESUME_FOCUS = "com.uphill.app.RESUME_FOCUS"
const val EXTEND_FOCUS = "com.uphill.app.EXTEND_FOCUS"
const val END_FOCUS = "com.uphill.app.END_FOCUS"
const val START_BREAK = "com.uphill.app.START_BREAK"
const val TASK_DONE = "com.uphill.app.TASK_DONE"
const val TASK_OPEN = "com.uphill.app.TASK_OPEN"
/** The user swiped the timer away. */
const val HIDE_FOCUS = "com.uphill.app.HIDE_FOCUS"

private const val MEMORY = "focus"
private const val RUNNING = "focus-running"
private const val OVER = "focus-over"
/** The timer's number. [TimerService] needs one, and other than 0. */
const val TIMER = 1

/**
 * The focus timer outside the app: a notification that counts down while a session or a break runs, and another
 * that rings when its time is up and asks if the task is finished.
 *
 * The timer has one of two looks. Most phones get Uphill's own, with the time large; Android moves its clock, so
 * Uphill needn't run for it. Phones that show a timer in the status bar or in a place of their own, like Samsung's
 * Now Bar, only take Android's plain look for that, where nothing but the title is large. So there the title is
 * the time, and [TimerService] keeps it going.
 */
object FocusNotice {
    /** Brings what is shown in line with the session. What was shown is remembered, since Uphill may be closed in between. */
    fun follow(context: Context) {
        val state = TaskStore.state.value
        val memory = memory(context)
        val before = FocusSession(memory.getLong("task", 0), memory.getLong("from", 0), memory.getLong("to", 0), memory.getLong("pausedAt", 0), memory.getLong("paused", 0))
            .takeIf { it.startedAt > 0 }
        val now = state.focus
        val manager = context.getSystemService(NotificationManager::class.java)
        // Answered in the app or settled elsewhere, so the notification has nothing left to say.
        val told = memory.getLong("told", 0)
        if (told != 0L && state.ended?.startedAt != told) {
            memory.edit().remove("told").apply()
            manager.cancel(OVER, 0)
            hush()
        }
        val allowed = manager.areNotificationsEnabled()
        // Not again for the same session: the user may have swiped it away.
        if (now == before && (now == null || !allowed || memory.getBoolean("shown", false))) return
        memory.edit().putLong("task", now?.taskId ?: 0).putLong("from", now?.startedAt ?: 0).putLong("to", now?.endsAt ?: 0)
            .putLong("pausedAt", now?.pausedAt ?: 0).putLong("paused", now?.paused ?: 0)
            .putBoolean("shown", now != null && allowed).apply()
        if (now != null) {
            manager.cancel(OVER, 0)
            hush()
            if (allowed) show(context, manager, state, now)
            return
        }
        TimerService.leave(keep = false)
        manager.cancel(TIMER)
        if (before == null || !before.justEnded(state, System.currentTimeMillis())) return
        memory.edit().putLong("told", before.startedAt).apply()
        if (allowed) over(context, manager, state, before) else if (state.settings.focusSound) ring(context, state.settings.focusTone, state.settings.focusSeconds)
    }

    /** The answer came from the notification, so that is where it is taken up, with a break on offer. */
    fun answered(context: Context, title: String, done: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(quiet())
        manager.notify(
            OVER, 0,
            notice(context, RUNNING).setContentTitle(if (done) "Done" else "Not yet").setContentText(answerText(title, done)).setAutoCancel(true)
                .addAction(breakButton(context, TaskStore.state.value)).setTimeoutAfter(10 * 60_000).build(),
        )
    }

    /** Important enough to stand among the first ones, with its buttons in view, but without a sound of its own. */
    private fun quiet() = NotificationChannel(RUNNING, "Focus timer", NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null) }

    private fun breakButton(context: Context, state: AppState) =
        Notification.Action.Builder(null, "${state.settings.breakMinutes} min break", tell(context, START_BREAK)).build()

    /** The timer has gone from the screen without the user's doing, so [follow] shows it again. */
    fun forget(context: Context) = memory(context).edit().putBoolean("shown", false).apply()

    private fun memory(context: Context) = context.getSharedPreferences(MEMORY, Context.MODE_PRIVATE)

    private fun show(context: Context, manager: NotificationManager, state: AppState, session: FocusSession) {
        if (session.isOver(System.currentTimeMillis())) return
        manager.createNotificationChannel(quiet())
        val live = mayBeLive(manager)
        if (live && session.running) {
            if (TimerService.tick() || TimerService.start(context)) return
        } else {
            TimerService.leave(keep = true)
        }
        manager.notify(TIMER, if (live) live(context, state, session, ticking = false) else own(context, state, session))
    }

    /** Whether to try the look that can go to the status bar. Not once this phone has turned out not to put it there. */
    private fun mayBeLive(manager: NotificationManager) = Build.VERSION.SDK_INT >= 36 && manager.canPostPromotedNotifications() && !refused

    /** Android took the timer but gave it no special place, so [own] looks better. Asked again whenever Uphill starts, as the user or an update can change that. */
    private var refused = false

    /** The user may be about to allow it. */
    fun askAgain() { refused = false }

    fun refused(context: Context) {
        refused = true
        val state = TaskStore.state.value
        state.focus?.let { show(context, context.getSystemService(NotificationManager::class.java), state, it) }
    }

    /** Uphill's own look. */
    private fun own(context: Context, state: AppState, session: FocusSession): Notification {
        val left = session.left(System.currentTimeMillis())
        fun view(layout: Int) = RemoteViews(context.packageName, layout).apply {
            setTextViewText(R.id.name, name(state, session))
            setChronometerCountDown(R.id.running, true)
            setChronometer(R.id.running, SystemClock.elapsedRealtime() + left, null, session.running)
            setTextViewText(R.id.paused, clockText(left))
            setViewVisibility(R.id.running, if (session.running) View.VISIBLE else View.GONE)
            setViewVisibility(R.id.paused, if (session.running) View.GONE else View.VISIBLE)
        }
        return timer(context, session).setStyle(Notification.DecoratedCustomViewStyle())
            .setCustomContentView(view(R.layout.timer_small)).setCustomBigContentView(view(R.layout.timer_big))
            .setContentTitle(focusName(state, session)).setShowWhen(false).build() // the title is for watches and cars
    }

    /**
     * Android's own look, which can be promoted. [ticking] says that it is renewed every second. Otherwise Android's
     * small clock has to do, as when the screen is off and only a lock screen that is always on may show it.
     */
    fun live(context: Context, state: AppState, session: FocusSession, ticking: Boolean): Notification {
        val clock = clockText(session.left(System.currentTimeMillis()))
        val notice = timer(context, session)
        if (ticking || !session.running) {
            notice.setContentTitle(clock).setContentText(name(state, session)).setShowWhen(false)
            // Beside the icon in the status bar. Some phones, like Xiaomi's, show nothing else there.
            if (Build.VERSION.SDK_INT >= 36) notice.setShortCriticalText(clock)
        } else {
            notice.setContentTitle(name(state, session)).setWhen(session.endsAt).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
        }
        notice.extras.putBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING, true)
        return notice.build()
    }

    /** For the moment it takes the service to find that there is nothing to do. */
    fun blank(context: Context): Notification = notice(context, RUNNING).setContentTitle("Focus").build()

    private fun name(state: AppState, session: FocusSession) = focusName(state, session) + if (session.running) "" else " (paused)"

    private fun timer(context: Context, session: FocusSession): Notification.Builder {
        fun button(label: String, action: String) = Notification.Action.Builder(null, label, tell(context, action)).build()
        return notice(context, RUNNING)
            .setOngoing(true).setOnlyAlertOnce(true).setCategory(if (Build.VERSION.SDK_INT >= 31) Notification.CATEGORY_STOPWATCH else Notification.CATEGORY_PROGRESS)
            .setDeleteIntent(tell(context, HIDE_FOCUS))
            .addAction(if (session.running) button("Pause", PAUSE_FOCUS) else button("Resume", RESUME_FOCUS))
            .addAction(button("+$MORE_MINUTES min", EXTEND_FOCUS))
            .addAction(button("End", END_FOCUS))
            // Should Uphill not be woken on time, it mustn't count on below zero.
            .apply { if (session.running) setTimeoutAfter(session.left(System.currentTimeMillis()) + 2_000) }
            .apply { if (Build.VERSION.SDK_INT >= 31) setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE) }
    }

    private fun over(context: Context, manager: NotificationManager, state: AppState, session: FocusSession) {
        // A channel's sound can't be changed later, so there is one for each, and only the one in use is kept.
        val (tone, seconds) = state.settings.run { focusTone to focusSeconds }
        val loud = state.settings.focusSound
        val alarm = loud && state.settings.focusAlarm
        val channel = NotificationChannel(
            if (loud) "$OVER-${tone.file}-$seconds${if (alarm) "-alarm" else ""}" else "$OVER-silent",
            if (loud) "Time is up: ${tone.label}, $seconds seconds" else "Time is up: silent", NotificationManager.IMPORTANCE_HIGH,
        )
        manager.notificationChannels.filter { it.id.startsWith(OVER) && it.id != channel.id }.forEach { manager.deleteNotificationChannel(it.id) }
        channel.setSound(if (loud) sound(context, tone, seconds) else null, if (loud) attributes(alarm) else null)
        channel.enableVibration(loud)
        manager.createNotificationChannel(channel)
        val notice = notice(context, channel.id).setContentTitle(endTitle(session)).setContentText(endText(state, session)).setAutoCancel(true)
        if (alarm) notice.setCategory(Notification.CATEGORY_ALARM) // Do Not Disturb lets alarms through, if the user does
        if (!session.isBreak) {
            for ((label, action) in listOf("Done" to TASK_DONE, "Not yet" to TASK_OPEN)) notice.addAction(Notification.Action.Builder(null, label, tell(context, action)).build())
        }
        manager.notify(OVER, 0, notice.build())
    }

    private fun tell(context: Context, action: String): PendingIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, ReminderReceiver::class.java).setAction(action).addFlags(Intent.FLAG_RECEIVER_FOREGROUND), PendingIntent.FLAG_IMMUTABLE,
    )

    private fun notice(context: Context, channel: String): Notification.Builder = Notification.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_reminder).setColor(0xFFFFB627.toInt())
        .setContentIntent(
            PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE),
        )

    private var ringing: Ringtone? = null

    /** Without a notification: to hear it when choosing it, or because the user allows none. */
    fun ring(context: Context, tone: Tone, seconds: Int) {
        hush()
        val app = context.applicationContext
        ringing = runCatching { RingtoneManager.getRingtone(app, sound(app, tone, seconds))?.apply { audioAttributes = attributes(TaskStore.state.value.settings.focusAlarm); play() } }.getOrNull()
    }

    fun hush() {
        runCatching { ringing?.stop() }
        ringing = null
    }

    /** By its name: numbers change from version to version, and Android keeps this for the channel. */
    private fun sound(context: Context, tone: Tone, seconds: Int): Uri =
        Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/raw/${tone.file}_$seconds")

    /** An alarm has a volume of its own, which silent mode leaves alone. */
    private fun attributes(alarm: Boolean): AudioAttributes = AudioAttributes.Builder()
        .setUsage(if (alarm) AudioAttributes.USAGE_ALARM else AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
}
