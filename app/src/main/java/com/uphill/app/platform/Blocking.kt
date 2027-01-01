package com.uphill.app.platform

import android.app.AppOpsManager
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.Process
import android.os.SystemClock
import android.provider.Settings
import androidx.core.app.ServiceCompat
import com.uphill.app.BuildConfig
import com.uphill.app.data.TaskStore
import com.uphill.app.ui.BlockedActivity
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** What the user has chosen: whether to block, and which apps, by their package names. */
data class Blocked(val on: Boolean = false, val apps: Set<String> = emptySet())

/** An app on this phone. [tempting] ones are listed first: social apps, videos and games. */
class PhoneApp(val id: String, val name: String, val tempting: Boolean)

/**
 * Keeps chosen apps closed while a focus session runs, but not in a break or while it is paused. [BlockService] looks which
 * app is open and puts [BlockedActivity] in front of a blocked one. What it sees is used for that and forgotten.
 */
object Blocking {
    /** Only Uphill Test has it so far; see src/preview/AndroidManifest.xml. */
    const val AVAILABLE = BuildConfig.BLOCKING
    const val PAUSE_MINUTES = 1

    private const val MEMORY = "blocking"
    private var chosen: MutableStateFlow<Blocked>? = null
    /** Until when an app may be open after all. */
    private val spared = ConcurrentHashMap<String, Long>()

    @Synchronized
    private fun flow(context: Context) = chosen ?: MutableStateFlow(
        memory(context).run { Blocked(getBoolean("on", false), getStringSet("apps", null).orEmpty().toSet()) },
    ).also { chosen = it }

    private fun memory(context: Context) = context.applicationContext.getSharedPreferences(MEMORY, Context.MODE_PRIVATE)

    fun choice(context: Context): StateFlow<Blocked> = flow(context)

    fun choose(context: Context, blocked: Blocked) {
        flow(context).value = blocked
        memory(context).edit().putBoolean("on", blocked.on).putStringSet("apps", blocked.apps).apply()
        Notifier.refresh(context)
    }

    fun canSee(context: Context): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java)
        @Suppress("DEPRECATION")
        val mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun canCover(context: Context): Boolean = Settings.canDrawOverlays(context)

    /** Whether apps are to be kept closed right now. */
    fun active(context: Context): Boolean {
        if (!AVAILABLE) return false
        val choice = flow(context).value
        val session = TaskStore.state.value.focus ?: return false
        return choice.on && choice.apps.isNotEmpty() && session.running && !session.isBreak && !session.isOver(System.currentTimeMillis()) &&
            canSee(context) && canCover(context)
    }

    fun isBlocked(context: Context, app: String): Boolean =
        app in flow(context).value.apps && SystemClock.elapsedRealtime() >= (spared[app] ?: 0)

    fun spare(app: String) { spared[app] = SystemClock.elapsedRealtime() + PAUSE_MINUTES * 60_000L }

    /** Brings the service in line with the session. */
    fun follow(context: Context) {
        if (!AVAILABLE) return
        if (active(context)) BlockService.start(context) else {
            spared.clear()
            // While paused, or in a break, the timer's notification stays.
            BlockService.leave(keep = TaskStore.state.value.focus != null)
        }
    }

    /** Every app that can be opened, but not those that must always work: the phone, the settings, the home screen and Uphill. */
    fun apps(context: Context): List<PhoneApp> {
        val packages = context.packageManager
        fun ids(intent: Intent) = packages.queryIntentActivities(intent, 0).map { it.activityInfo.packageName }.toSet()
        val needed = ids(Intent(Intent.ACTION_DIAL)) + ids(Intent(Settings.ACTION_SETTINGS)) + context.packageName +
            listOfNotNull(packages.resolveActivity(home(), PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName)
        return packages.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .map { it.activityInfo.applicationInfo }.distinctBy { it.packageName }.filter { it.packageName !in needed }
            .map { PhoneApp(it.packageName, it.loadLabel(packages).toString(), it.category in TEMPTING || it.packageName in KNOWN) }
            .sortedBy { it.name.lowercase() }
    }

    fun home(): Intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    private val TEMPTING = setOf(ApplicationInfo.CATEGORY_SOCIAL, ApplicationInfo.CATEGORY_VIDEO, ApplicationInfo.CATEGORY_GAME)
    /** Not every app says what kind it is. */
    private val KNOWN = setOf(
        "com.instagram.android", "com.google.android.youtube", "com.facebook.katana", "com.snapchat.android", "com.zhiliaoapp.musically",
        "com.twitter.android", "com.reddit.frontpage", "com.netflix.mediaclient", "com.pinterest", "com.instagram.barcelona", "com.discord",
    )
}

/** Runs only while there is something to block, and only looks while the screen is on. */
class BlockService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val usage by lazy { getSystemService(UsageStatsManager::class.java) }
    private val next = Runnable { look() }
    /** The app in front, as far as is known. */
    private var front = ""
    /** At first far enough back to find an app that has been open for a while. */
    private var reach = 3 * 3600_000L
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = look()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        registerReceiver(screen, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_SCREEN_OFF) })
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // It shares the timer's notification, so there is only one. Android insists on having it first, even if all is over by now.
        val state = TaskStore.state.value
        val notice = state.focus?.let { FocusNotice.current(this, state, it) } ?: FocusNotice.blank(this)
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        val allowed = runCatching { ServiceCompat.startForeground(this, TIMER, notice, type) }.isSuccess
        if (!allowed || !Blocking.active(this)) {
            end(keep = state.focus != null)
            return START_NOT_STICKY
        }
        running = this
        look()
        return START_STICKY
    }

    private fun look() {
        handler.removeCallbacks(next)
        if (running !== this) return
        if (!Blocking.active(this)) return end(keep = TaskStore.state.value.focus != null)
        if (!getSystemService(PowerManager::class.java).isInteractive) return
        val now = System.currentTimeMillis()
        // Android can be a moment late in telling, so each look goes over the last seconds again.
        runCatching {
            val events = usage.queryEvents(now - reach, now + 1_000)
            val event = UsageEvents.Event()
            while (events != null && events.getNextEvent(event)) {
                @Suppress("DEPRECATION") // its new name, ACTIVITY_RESUMED, is the same number
                if (event.eventType == UsageEvents.Event.MOVE_TO_FOREGROUND) front = event.packageName.orEmpty()
            }
            reach = 10_000
        }
        if (Blocking.isBlocked(this, front)) BlockedActivity.show(this, front)
        handler.postDelayed(next, 500)
    }

    private fun end(keep: Boolean) {
        if (running === this) running = null
        handler.removeCallbacks(next)
        ServiceCompat.stopForeground(this, if (keep) ServiceCompat.STOP_FOREGROUND_DETACH else ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (running === this) running = null
        handler.removeCallbacks(next)
        unregisterReceiver(screen)
        super.onDestroy()
    }

    companion object {
        @Volatile private var running: BlockService? = null

        fun start(context: Context) {
            if (running == null) runCatching { context.startForegroundService(Intent(context, BlockService::class.java)) }
        }

        fun leave(keep: Boolean) { running?.end(keep) }
    }
}
