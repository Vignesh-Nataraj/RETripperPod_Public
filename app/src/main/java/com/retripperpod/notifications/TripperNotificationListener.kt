package com.retripperpod.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.retripperpod.route.Maneuver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.Locale
import com.retripperpod.data.pref.AppPreferences
import com.retripperpod.extras.MediaMonitor
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

data class ExternalTurn(val key: String, val maneuver: Maneuver, val meters: Float, val updated: Long)

object ExternalNavigation {
    internal val mutable = MutableStateFlow<ExternalTurn?>(null)
    val turn: StateFlow<ExternalTurn?> = mutable
}

/** Reads only navigation notifications from supported apps after the user grants access. */
class TripperNotificationListener : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var mediaJob: Job? = null
    override fun onListenerConnected() {
        super.onListenerConnected()
        mediaJob?.cancel()
        mediaJob = scope.launch {
            AppPreferences.getInstance(this@TripperNotificationListener).settings
                .map { it.mediaEnabled }.distinctUntilChanged().collect { enabled ->
                    if (enabled) MediaMonitor.start(this@TripperNotificationListener) else MediaMonitor.stop()
                }
        }
    }
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val expire = Runnable { ExternalNavigation.mutable.value = null }
    private val packages = setOf("com.google.android.apps.maps", "com.waze")
    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName !in packages) return
        val notification = sbn.notification
        val extras = notification.extras ?: return
        val text = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_SUB_TEXT,
            Notification.EXTRA_BIG_TEXT).mapNotNull { extras.getCharSequence(it)?.toString() }.joinToString(" ").lowercase(Locale.ROOT)
        val maneuver = when {
            "slight left" in text -> Maneuver.SLIGHT_LEFT
            "slight right" in text -> Maneuver.SLIGHT_RIGHT
            "keep left" in text -> Maneuver.KEEP_LEFT
            "keep right" in text -> Maneuver.KEEP_RIGHT
            "u-turn" in text || "u turn" in text -> Maneuver.U_TURN
            "turn left" in text -> Maneuver.LEFT
            "turn right" in text -> Maneuver.RIGHT
            "roundabout" in text -> Maneuver.ROUNDABOUT
            "exit" in text -> Maneuver.EXIT
            "continue" in text || "head " in text -> Maneuver.CONTINUE
            else -> return
        }
        val match = Regex("""(\d+(?:[.,]\d+)?)\s*(km|mi|ft|yd|m)\b""").find(text) ?: return
        val value = match.groupValues[1].replace(',', '.').toFloatOrNull() ?: return
        val meters = value * when (match.groupValues[2]) {
            "km" -> 1000f
            "mi" -> 1609.344f
            "ft" -> 0.3048f
            "yd" -> 0.9144f
            else -> 1f
        }
        if (meters.isFinite() && meters >= 0) {
            ExternalNavigation.mutable.value = ExternalTurn(sbn.key, maneuver, meters, System.currentTimeMillis())
            handler.removeCallbacks(expire)
            handler.postDelayed(expire, 120000)
        }
    }
    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (ExternalNavigation.mutable.value?.key == sbn.key) {
            handler.removeCallbacks(expire)
            ExternalNavigation.mutable.value = null
        }
    }
    override fun onListenerDisconnected() {
        mediaJob?.cancel()
        MediaMonitor.stop()
        handler.removeCallbacks(expire)
        ExternalNavigation.mutable.value = null
        super.onListenerDisconnected()
    }
    override fun onDestroy() {
        scope.cancel()
        MediaMonitor.stop()
        super.onDestroy()
    }
}
