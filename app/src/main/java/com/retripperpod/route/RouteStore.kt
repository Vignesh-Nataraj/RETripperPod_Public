package com.retripperpod.route

import android.content.Context
import android.location.Location
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class Maneuver { CONTINUE, LEFT, RIGHT, U_TURN, SLIGHT_LEFT, SLIGHT_RIGHT, KEEP_LEFT, KEEP_RIGHT, EXIT, ROUNDABOUT, DESTINATION }
data class Waypoint(
    val id: String = UUID.randomUUID().toString(), val name: String, val latitude: Double,
    val longitude: Double, val instruction: String = "", val maneuver: Maneuver = Maneuver.CONTINUE
)
data class RouteState(val points: List<Waypoint> = emptyList(), val activeIndex: Int = -1) {
    val next: Waypoint? get() = points.getOrNull(activeIndex)
}

/** Local, ordered waypoint route. Guidance is straight-line between user-supplied points. */
class RouteStore private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("waypoint_route", Context.MODE_PRIVATE)
    private fun read(): RouteState = try {
        val array = JSONArray(prefs.getString("points", "[]"))
        val points = (0 until array.length()).map { i ->
            val o = array.getJSONObject(i)
            Waypoint(o.getString("id"), o.getString("name"), o.getDouble("lat"), o.getDouble("lon"),
                o.optString("instruction"), Maneuver.valueOf(o.optString("maneuver", "CONTINUE")))
        }
        // Guidance must be explicitly started for each session.
        RouteState(points)
    } catch (_: Exception) { RouteState() }
    private val mutable = MutableStateFlow(read())
    val state: StateFlow<RouteState> = mutable
    @Synchronized fun setPoints(points: List<Waypoint>) {
        val array = JSONArray()
        points.forEach { p -> array.put(JSONObject().put("id", p.id).put("name", p.name)
            .put("lat", p.latitude).put("lon", p.longitude).put("instruction", p.instruction).put("maneuver", p.maneuver.name)) }
        prefs.edit().putString("points", array.toString()).apply()
        mutable.value = RouteState(points)
    }
    @Synchronized fun start() { if (mutable.value.points.isNotEmpty()) mutable.value = mutable.value.copy(activeIndex = 0) }
    @Synchronized fun stop() { mutable.value = mutable.value.copy(activeIndex = -1) }
    @Synchronized fun onFix(location: Location) {
        val state = mutable.value
        val next = state.next ?: return
        if (!location.hasAccuracy() || location.accuracy > 25f) return
        val result = FloatArray(1)
        Location.distanceBetween(location.latitude, location.longitude, next.latitude, next.longitude, result)
        if (result[0] <= 30f) {
            val index = state.activeIndex + 1
            mutable.value = state.copy(activeIndex = if (index < state.points.size) index else -1)
        }
    }
    companion object {
        @Volatile private var instance: RouteStore? = null
        fun get(context: Context) = instance ?: synchronized(this) {
            instance ?: RouteStore(context.applicationContext).also { instance = it }
        }
    }
}

fun directionTo(location: Location, point: Waypoint): Pair<Float, Float> {
    val result = FloatArray(3)
    Location.distanceBetween(location.latitude, location.longitude, point.latitude, point.longitude, result)
    return result[0] to ((result[1] + 360f) % 360f)
}
