package com.uphill.app.platform

import android.app.Notification
import android.app.NotificationManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import com.uphill.app.data.TaskStore

/**
 * Renews the focus timer every second while the screen is on, for the phones that show it in the status bar or in
 * a place of their own; see [FocusNotice]. It only runs while the timer does, and only from Android 16 on. The end of the
 * session doesn't depend on it.
 */
class TimerService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val manager by lazy { getSystemService(NotificationManager::class.java) }
    private val started = System.currentTimeMillis()
    private var judged = false
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = beat()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        registerReceiver(screen, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF) })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Android insists on a notification first, even if the session is over by now.
        val state = TaskStore.state.value
        val session = state.focus
        val notice = if (session == null) FocusNotice.blank(this) else FocusNotice.live(this, state, session, ticking = session.running)
        val allowed = runCatching { startForeground(TIMER, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) }.isSuccess
        if (session == null || !allowed) {
            end(keep = false)
            return START_NOT_STICKY
        }
        running = this
        beat()
        return START_STICKY
    }

    private val next = Runnable { beat() }

    /** Shows the time left, and plans to do so again when the next second begins. */
    private fun beat() {
        handler.removeCallbacks(next)
        synchronized(Notifier) {
            if (running !== this) return
            // The end is left to the alarm: when that wakes Uphill, Android lets it ring. This is only in case it doesn't.
            val over = TaskStore.state.value.focus?.takeIf { it.isOver(System.currentTimeMillis()) }
            if (over != null && System.currentTimeMillis() - over.endsAt < 2_000) {
                handler.postDelayed(next, 2_500)
                return
            }
            TaskStore.settle()
            val state = TaskStore.state.value
            val session = state.focus ?: return Notifier.refresh(this)
            if (!session.running) return Notifier.refresh(this)
            val on = getSystemService(PowerManager::class.java).isInteractive
            manager.notify(TIMER, FocusNotice.live(this, state, session, ticking = on))
            if (!judged && System.currentTimeMillis() - started > 1_500) {
                judged = true
                val shown = manager.activeNotifications.firstOrNull { it.id == TIMER }
                if (shown != null && shown.notification.flags and Notification.FLAG_PROMOTED_ONGOING == 0) return FocusNotice.refused(this)
            }
            if (on) handler.postDelayed(next, session.left(System.currentTimeMillis()).let { (it - 1) % 1000 + 1 })
        }
    }

    private fun end(keep: Boolean) {
        if (running === this) running = null
        handler.removeCallbacks(next)
        stopForeground(if (keep) STOP_FOREGROUND_DETACH else STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (running === this) running = null
        handler.removeCallbacks(next)
        unregisterReceiver(screen)
        super.onDestroy()
    }

    companion object {
        @Volatile private var running: TimerService? = null

        /** False if Android doesn't let Uphill start it now, which it only does while the user is dealing with Uphill. */
        fun start(context: Context): Boolean = runCatching { context.startForegroundService(Intent(context, TimerService::class.java)) }.isSuccess

        /** Shows a change right away. False if it isn't running. */
        fun tick(): Boolean {
            val service = running ?: return false
            service.handler.post { service.beat() }
            return true
        }

        /** Ends it, if it runs. [keep] leaves the notification, for others to renew. */
        fun leave(keep: Boolean) { running?.end(keep) }
    }
}
