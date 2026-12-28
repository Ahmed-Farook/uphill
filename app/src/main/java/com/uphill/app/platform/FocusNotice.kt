package com.uphill.app.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import com.uphill.app.R
import com.uphill.app.data.AppState
import com.uphill.app.data.FocusSession
import com.uphill.app.data.TIME_IS_UP
import com.uphill.app.data.TaskStore
import com.uphill.app.data.endText
import com.uphill.app.ui.MainActivity

const val END_FOCUS = "com.uphill.app.END_FOCUS"

private const val MEMORY = "focus"
private const val RUNNING = "focus-running"
private const val OVER = "focus-over"
private const val OVER_SILENT = "focus-over-silent"

/**
 * The focus timer outside the app: a notification that counts down while a session runs, and another that
 * rings when its time is up. Android moves the first one's clock itself, so Uphill needn't run for it.
 */
object FocusNotice {
    /** Brings what is shown in line with the session. What was shown is remembered, since Uphill may be closed in between. */
    fun follow(context: Context) {
        val state = TaskStore.state.value
        val memory = context.getSharedPreferences(MEMORY, Context.MODE_PRIVATE)
        val before = FocusSession(memory.getLong("task", 0), memory.getLong("from", 0), memory.getLong("to", 0)).takeIf { it.startedAt > 0 }
        val now = state.focus
        val manager = context.getSystemService(NotificationManager::class.java)
        val allowed = manager.areNotificationsEnabled()
        // Not again for the same session: the user may have swiped it away.
        if (now == before && (now == null || !allowed || memory.getBoolean("shown", false))) return
        memory.edit().putLong("task", now?.taskId ?: 0).putLong("from", now?.startedAt ?: 0).putLong("to", now?.endsAt ?: 0)
            .putBoolean("shown", now != null && allowed).apply()
        if (now != null) {
            manager.cancel(OVER, 0)
            if (allowed) running(context, manager, state, now)
            return
        }
        manager.cancel(RUNNING, 0)
        if (before == null || !before.justEnded(state, System.currentTimeMillis())) return
        if (allowed) over(context, manager, state, before) else if (state.settings.focusSound) ring(context)
    }

    /** The timer has gone from the screen without the user's doing, so [follow] shows it again. */
    fun forget(context: Context) = context.getSharedPreferences(MEMORY, Context.MODE_PRIVATE).edit().putBoolean("shown", false).apply()

    private fun running(context: Context, manager: NotificationManager, state: AppState, session: FocusSession) {
        val left = session.endsAt - System.currentTimeMillis()
        if (left <= 0) return
        // Important enough to stand among the first ones, with its button in view, but without a sound of its own.
        manager.createNotificationChannel(NotificationChannel(RUNNING, "Focus timer", NotificationManager.IMPORTANCE_DEFAULT).apply { setSound(null, null) })
        val end = PendingIntent.getBroadcast(
            context, 0, Intent(context, ReminderReceiver::class.java).setAction(END_FOCUS), PendingIntent.FLAG_IMMUTABLE,
        )
        val notice = notice(context, RUNNING)
            .setContentTitle(state.tasks.firstOrNull { it.id == session.taskId }?.title ?: "Focus").setContentText("Focus session")
            .setWhen(session.endsAt).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            .setOngoing(true).setOnlyAlertOnce(true).setCategory(Notification.CATEGORY_PROGRESS)
            .setTimeoutAfter(left + 2_000) // should Uphill not be woken on time, it mustn't count on below zero
            .addAction(Notification.Action.Builder(null, "End session", end).build())
        // From Android 16 on, this may put the time left in the status bar and on the lock screen too.
        notice.extras.putBoolean(Notification.EXTRA_REQUEST_PROMOTED_ONGOING, true)
        manager.notify(RUNNING, 0, notice.build())
    }

    private fun over(context: Context, manager: NotificationManager, state: AppState, session: FocusSession) {
        // A channel's sound can't be changed later, so there is one with it and one without.
        val loud = state.settings.focusSound
        val channel = if (loud) NotificationChannel(OVER, "Focus time is up", NotificationManager.IMPORTANCE_HIGH)
        else NotificationChannel(OVER_SILENT, "Focus time is up, silent", NotificationManager.IMPORTANCE_HIGH)
        channel.setSound(if (loud) bell(context) else null, if (loud) ATTRIBUTES else null)
        channel.enableVibration(loud)
        manager.createNotificationChannel(channel)
        manager.notify(OVER, 0, notice(context, channel.id).setContentTitle(TIME_IS_UP).setContentText(endText(state, session)).setAutoCancel(true).build())
    }

    private fun notice(context: Context, channel: String): Notification.Builder = Notification.Builder(context, channel)
        .setSmallIcon(R.drawable.ic_reminder).setColor(0xFFFFB627.toInt())
        .setContentIntent(
            PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE),
        )

    /** Without a notification: to hear it in Settings, or because the user allows none. */
    fun ring(context: Context) {
        val app = context.applicationContext
        runCatching { RingtoneManager.getRingtone(app, bell(app))?.apply { audioAttributes = ATTRIBUTES }?.play() }
    }

    private fun bell(context: Context): Uri = Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/${R.raw.focus_done}")

    private val ATTRIBUTES: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_NOTIFICATION).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
}
