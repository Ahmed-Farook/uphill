package com.uphill.app.platform

import android.app.Notification
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager

/** The sound at the end of a focus session, or while choosing it. Played by Uphill itself, as clock apps do. */
object Bell {
    private var player: MediaPlayer? = null
    private var release: () -> Unit = {}

    /** False if it can't be played. [onEnd] is called once it is over, but not when it is stopped. */
    @Synchronized
    fun play(context: Context, sound: Uri, attributes: AudioAttributes, onEnd: () -> Unit = {}): Boolean {
        stop()
        val audio = context.getSystemService(AudioManager::class.java)
        val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK).setAudioAttributes(attributes).build()
        val new = MediaPlayer()
        return runCatching {
            new.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
            new.setAudioAttributes(attributes)
            new.setDataSource(context, sound)
            new.setOnCompletionListener { if (over(it)) onEnd() }
            new.setOnErrorListener { it, _, _ -> if (over(it)) onEnd(); true }
            new.prepare()
            audio.requestAudioFocus(focus) // so that music makes room
            player = new
            release = { new.release(); audio.abandonAudioFocusRequest(focus) }
            new.start()
        }.onFailure { if (player === new) stop() else new.release() }.isSuccess
    }

    @Synchronized
    private fun over(which: MediaPlayer): Boolean = (which === player).also { if (it) stop() }

    @Synchronized
    fun stop() {
        player ?: return
        player = null
        release()
        release = {}
    }
}

/**
 * Keeps Uphill alive while it rings, with the notification that says why. Android's own way, a notification with an
 * alarm's sound, is not enough: Samsung's phones and Android 16 leave it out when the phone is on silent.
 */
class BellService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val ring = synchronized(BellService) { next.also { next = null } }
        running = this
        // Android insists on a notification first, even if it was answered by now.
        val notice = ring?.notice ?: FocusNotice.blank(this)
        val allowed = runCatching {
            if (Build.VERSION.SDK_INT >= 34) startForeground(RINGING, notice, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) else startForeground(RINGING, notice)
        }.isSuccess
        if (ring == null) end(keep = false) else if (!Bell.play(this, ring.sound, ring.attributes) { end(keep = true) } || !allowed) end(keep = true)
        return START_NOT_STICKY
    }

    private fun end(keep: Boolean) {
        if (running === this) running = null
        stopForeground(if (keep) STOP_FOREGROUND_DETACH else STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (running === this) running = null
        super.onDestroy()
    }

    private class Ring(val notice: Notification, val sound: Uri, val attributes: AudioAttributes)

    companion object {
        private var next: Ring? = null
        @Volatile private var running: BellService? = null

        /** False if Android doesn't let Uphill start it now. It does when a session's own alarm has woken Uphill, or while it is open. */
        fun start(context: Context, notice: Notification, sound: Uri, attributes: AudioAttributes): Boolean {
            synchronized(this) { next = Ring(notice, sound, attributes) }
            return runCatching { context.startForegroundService(Intent(context, BellService::class.java)) }
                .onFailure { synchronized(this) { next = null } }.isSuccess
        }

        /** Its notification goes too. */
        fun stop() {
            synchronized(this) { next = null }
            running?.end(keep = false)
        }
    }
}
