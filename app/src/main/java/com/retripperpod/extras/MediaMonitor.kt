package com.retripperpod.extras

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.retripperpod.notifications.TripperNotificationListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class MediaInfo(val title: String, val artist: String, val album: String, val playing: Boolean,
    val durationMs: Long = 0, val positionMs: Long = 0, val sampledAtMs: Long = 0, val speed: Float = 0f) {
    fun remainingMs(now: Long): Long? {
        if (!playing || durationMs <= 0 || positionMs < 0) return null
        val elapsed = (now - sampledAtMs).coerceAtLeast(0)
        val advance = if (speed.isFinite() && speed > 0) (elapsed * speed).toLong() else 0L
        return durationMs - (positionMs + advance).coerceIn(0, durationMs)
    }
}

object MediaMonitor {
    private val mutable = MutableStateFlow<MediaInfo?>(null)
    val state: StateFlow<MediaInfo?> = mutable
    private var manager: MediaSessionManager? = null
    private var controller: MediaController? = null
    private val handler = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable {
        override fun run() { publish() }
    }
    private val callback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) { publish() }
        override fun onPlaybackStateChanged(state: PlaybackState?) { publish() }
        override fun onSessionDestroyed() { select(emptyList()) }
    }
    private val sessions = MediaSessionManager.OnActiveSessionsChangedListener { select(it.orEmpty()) }
    fun start(context: Context) {
        stop()
        try {
            val service = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val listener = ComponentName(context, TripperNotificationListener::class.java)
            service.addOnActiveSessionsChangedListener(sessions, listener, handler)
            manager = service
            select(service.getActiveSessions(listener))
        } catch (_: SecurityException) { stop() }
    }
    private fun select(controllers: List<MediaController>) {
        val selected = controllers.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: controllers.firstOrNull()
        if (controller?.sessionToken != selected?.sessionToken) {
            controller?.unregisterCallback(callback)
            controller = selected
            controller?.registerCallback(callback, handler)
        }
        publish()
    }
    private fun publish() {
        handler.removeCallbacks(refresh)
        val current = controller
        val meta = current?.metadata
        val playback = current?.playbackState
        val now = SystemClock.elapsedRealtime()
        val playing = playback?.state == PlaybackState.STATE_PLAYING
        val position = playback?.position ?: PlaybackState.PLAYBACK_POSITION_UNKNOWN
        val updated = playback?.lastPositionUpdateTime ?: 0L
        val speed = playback?.playbackSpeed ?: 0f
        val estimated = if (position >= 0 && updated > 0 && now >= updated && playing && speed.isFinite() && speed > 0)
            position + ((now - updated) * speed).toLong() else position
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        mutable.value = if (current == null) null else MediaInfo((title ?: "Unknown track").take(120),
            (meta?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: "").take(120),
            (meta?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: "").take(120),
            playing, meta?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L, estimated, now, speed)
        if (playing) handler.postDelayed(refresh, 15000)
    }
    fun stop() {
        handler.removeCallbacks(refresh)
        try { manager?.removeOnActiveSessionsChangedListener(sessions) } catch (_: Exception) {}
        try { controller?.unregisterCallback(callback) } catch (_: Exception) {}
        manager = null
        controller = null
        mutable.value = null
    }
}
