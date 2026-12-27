package com.retripperpod.extras

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.retripperpod.R
import com.retripperpod.data.pref.AppPreferences
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

data class WeatherSnapshot(
    val temperatureC: Double, val rainMm: Double, val rainChance: Int, val code: Int,
    val updatedAt: Long, val error: String? = null
)

/** Opt-in, coarse-coordinate forecast requests. Coordinates are never saved. */
object WeatherRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutable = MutableStateFlow<WeatherSnapshot?>(null)
    val state: StateFlow<WeatherSnapshot?> = mutable
    private val statusMutable = MutableStateFlow("Waiting for location")
    val status: StateFlow<String> = statusMutable
    private var inFlight = false
    private var lastRequest = 0L
    private var lastAlert = 0L

    @Synchronized
    fun update(context: Context, location: Location, rideActive: Boolean = false, refresh: Boolean = false) {
        val app = context.applicationContext
        val settings = AppPreferences.getInstance(app).settings.value
        if (!settings.weatherEnabled || !location.latitude.isFinite() || !location.longitude.isFinite()) return
        // Two decimal places keep requests at roughly kilometre resolution.
        val cell = String.format(Locale.US, "%.2f,%.2f", location.latitude, location.longitude)
        val now = System.currentTimeMillis()
        val age = now - lastRequest
        if (inFlight || (lastRequest > 0 && age < 60000) ||
            (!refresh && lastRequest > 0 && age < 15 * 60 * 1000)) return
        inFlight = true
        lastRequest = now
        statusMutable.value = "Updating forecast…"
        scope.launch {
            try {
                val (lat, lon) = cell.split(",")
                val url = URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
                    "&current=temperature_2m,rain,showers,weather_code" +
                    "&hourly=precipitation_probability&forecast_hours=3&timezone=GMT&timeformat=unixtime")
                val connection = url.openConnection() as HttpURLConnection
                connection.connectTimeout = 10000
                connection.readTimeout = 10000
                connection.setRequestProperty("Accept", "application/json")
                val body = try {
                    require(connection.responseCode == 200) { "Weather service unavailable" }
                    connection.inputStream.bufferedReader().use { it.readText().take(100000) }
                } finally { connection.disconnect() }
                val json = JSONObject(body)
                val current = json.getJSONObject("current")
                val probabilities = json.getJSONObject("hourly").getJSONArray("precipitation_probability")
                val chance = (0 until probabilities.length()).mapNotNull {
                    probabilities.optInt(it, -1).takeIf { n -> n in 0..100 }
                }.maxOrNull() ?: -1
                val snapshot = WeatherSnapshot(current.getDouble("temperature_2m"),
                    current.optDouble("rain", 0.0) + current.optDouble("showers", 0.0),
                    chance, current.getInt("weather_code"), System.currentTimeMillis())
                val latest = AppPreferences.getInstance(app).settings.value
                if (latest.weatherEnabled) {
                    mutable.value = snapshot
                    statusMutable.value = "Forecast updated"
                    if (rideActive && latest.rainAlerts && (snapshot.rainMm > 0 || chance >= 70)) {
                        alert(app, snapshot)
                    }
                }
            } catch (_: Exception) {
                statusMutable.value = "Forecast unavailable. Check your connection."
            } finally { synchronized(this@WeatherRepository) { inFlight = false } }
        }
    }

    @Synchronized
    private fun alert(context: Context, weather: WeatherSnapshot) {
        val now = System.currentTimeMillis()
        if (now - lastAlert < 2 * 60 * 60 * 1000L) return
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) manager.createNotificationChannel(
            NotificationChannel("rain_alerts", "Rain alerts", NotificationManager.IMPORTANCE_DEFAULT))
        val text = if (weather.rainMm > 0) "Rain is reported in the current forecast."
            else "${weather.rainChance}% maximum precipitation chance in the next forecast hours."
        try {
            manager.notify(1004, NotificationCompat.Builder(context, "rain_alerts")
                .setSmallIcon(R.drawable.ic_ride_notification).setContentTitle("Rain advisory")
                .setContentText(text).setAutoCancel(true).build())
            lastAlert = now
        } catch (_: SecurityException) {}
    }
}
