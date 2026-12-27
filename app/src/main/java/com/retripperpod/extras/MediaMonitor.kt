package com.retripperpod.extras

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import com.retripperpod.notifications.TripperNotificationListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class MediaInfo(val title: String, val artist: String, val album: String, val playing: Boolean)

object MediaMonitor {
    private val mutable = MutableStateFlow<MediaInfo?>(null)
    val state: StateFlow<MediaInfo?> = mutable
    private var manager: MediaSessionManager? = null
    private var controller: MediaController? = null
    private val handler = Handler(Looper.getMainLooper())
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
        val current = controller
        val meta = current?.metadata
        val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
        mutable.value = if (title.isNullOrBlank()) null else MediaInfo(title.take(120),
            (meta?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: "").take(120),
            (meta?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: "").take(120),
            current?.playbackState?.state == PlaybackState.STATE_PLAYING)
    }
    fun stop() {
        try { manager?.removeOnActiveSessionsChangedListener(sessions) } catch (_: Exception) {}
        try { controller?.unregisterCallback(callback) } catch (_: Exception) {}
        manager = null
        controller = null
        mutable.value = null
    }
}
