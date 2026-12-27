package com.retripperpod.data.pref

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class PodDisplayMode(val label: String) {
    AUTO("Automatic"), COMPASS("Compass"), NAVIGATION("Navigation"), CLOCK("Clock / idle"),
    PHONE_BATTERY("Phone battery alert"), MEDIA("Now playing · text unavailable");
    companion object {
        fun fromName(name: String?) = values().find { it.name == name } ?: AUTO
    }
}
enum class PodDetail(val label: String) {
    NONE("None"), ARRIVAL("Arrival time"), DISTANCE("Remaining distance"), TIME("Time remaining");
    companion object {
        fun fromName(name: String?) = values().find { it.name == name } ?: NONE
    }
}

data class RiderSettings(
    val theme: String = "dark",
    val mph: Boolean = false,
    val tankLiters: Float = 13f,
    val fuelLiters: Float = 0f,
    val nightPod: Boolean = false,
    val externalNavigation: Boolean = false,
    val showArrival: Boolean = false,
    val plannedSpeedKmh: Float = 30f,
    val voiceGuidance: Boolean = false,
    val animatedScene: Boolean = true,
    val sceneStyle: String = "Ember",
    val cockpitTheme: String = "Classic",
    val dashboardLayout: String = "Cruise",
    val widgetOrder: List<DashboardWidget> = DashboardLayouts.order("Cruise"),
    val hiddenWidgets: Set<DashboardWidget> = DashboardLayouts.hidden("Cruise"),
    val compactGauge: Boolean = false,
    val gearRatios: List<Float> = emptyList(),
    val cruiseTargetKmh: Float = 0f,
    val podDisplayMode: PodDisplayMode = PodDisplayMode.AUTO,
    val weatherEnabled: Boolean = false,
    val rainAlerts: Boolean = false,
    val mediaEnabled: Boolean = false,
    val callAlerts: Boolean = false,
    val podDetail: PodDetail = PodDetail.NONE,
    val podNextTurn: Boolean = true
)

class AppPreferences private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("retripperpod_prefs", Context.MODE_PRIVATE)
    private fun read() = RiderSettings(
        theme = prefs.getString("theme_mode", "dark") ?: "dark",
        mph = prefs.getString("speed_unit", "kmh") == "mph",
        tankLiters = prefs.getFloat("tank_capacity_liters", 13f),
        fuelLiters = prefs.getFloat("current_fuel_liters", 0f),
        nightPod = prefs.getBoolean("pod_night", false),
        externalNavigation = prefs.getBoolean("external_navigation", false),
        showArrival = prefs.getBoolean("show_arrival", false),
        plannedSpeedKmh = prefs.getFloat("planned_speed", 30f),
        voiceGuidance = prefs.getBoolean("voice_guidance", false),
        animatedScene = prefs.getBoolean("animated_scene", true),
        sceneStyle = prefs.getString("scene_style", "Ember") ?: "Ember",
        cockpitTheme = prefs.getString("cockpit_theme", "Classic") ?: "Classic",
        dashboardLayout = prefs.getString("dashboard_layout", "Cruise") ?: "Cruise",
        widgetOrder = prefs.getString("widget_order", null)?.let(DashboardLayouts::parseOrder) ?: DashboardLayouts.order("Cruise"),
        hiddenWidgets = prefs.getStringSet("hidden_widgets", null)?.mapNotNull { name ->
            DashboardLayouts.all.find { it.name == name }
        }?.toSet()?.let { saved ->
            if (prefs.getString("widget_order", "").orEmpty().contains("WEATHER")) saved
            else saved + setOf(DashboardWidget.WEATHER, DashboardWidget.MEDIA, DashboardWidget.DEVICE)
        } ?: DashboardLayouts.hidden("Cruise"),
        compactGauge = prefs.getBoolean("compact_gauge", false),
        gearRatios = prefs.getString("gear_ratios", "").orEmpty().split(",").mapNotNull { it.toFloatOrNull() },
        cruiseTargetKmh = prefs.getFloat("cruise_target_kmh", 0f),
        podDisplayMode = PodDisplayMode.fromName(prefs.getString("pod_display_mode", null)),
        weatherEnabled = prefs.getBoolean("weather_enabled", false),
        rainAlerts = prefs.getBoolean("rain_alerts", false),
        mediaEnabled = prefs.getBoolean("media_enabled", false),
        callAlerts = prefs.getBoolean("call_alerts", false),
        podDetail = prefs.getString("pod_detail", null)?.let(PodDetail::fromName)
            ?: if (prefs.getBoolean("show_arrival", false)) PodDetail.ARRIVAL else PodDetail.NONE,
        podNextTurn = prefs.getBoolean("pod_next_turn", true)
    )
    private val mutable = MutableStateFlow(read())
    val settings: StateFlow<RiderSettings> = mutable
    fun save(value: RiderSettings) {
        require(value.tankLiters in 1f..100f && value.fuelLiters in 0f..value.tankLiters)
        prefs.edit().putString("theme_mode", value.theme).putString("speed_unit", if (value.mph) "mph" else "kmh")
            .putFloat("tank_capacity_liters", value.tankLiters).putFloat("current_fuel_liters", value.fuelLiters)
            .putBoolean("pod_night", value.nightPod).putBoolean("external_navigation", value.externalNavigation)
            .putBoolean("show_arrival", value.showArrival).putFloat("planned_speed", value.plannedSpeedKmh)
            .putBoolean("voice_guidance", value.voiceGuidance).putBoolean("animated_scene", value.animatedScene)
            .putString("scene_style", value.sceneStyle).putString("cockpit_theme", value.cockpitTheme)
            .putString("dashboard_layout", value.dashboardLayout)
            .putString("widget_order", value.widgetOrder.joinToString(",") { it.name })
            .putStringSet("hidden_widgets", value.hiddenWidgets.map { it.name }.toSet())
            .putBoolean("compact_gauge", value.compactGauge)
            .putString("gear_ratios", value.gearRatios.joinToString(","))
            .putFloat("cruise_target_kmh", value.cruiseTargetKmh)
            .putString("pod_display_mode", value.podDisplayMode.name)
            .putBoolean("weather_enabled", value.weatherEnabled).putBoolean("rain_alerts", value.rainAlerts)
            .putBoolean("media_enabled", value.mediaEnabled).putBoolean("call_alerts", value.callAlerts)
            .putString("pod_detail", value.podDetail.name)
            .putBoolean("pod_next_turn", value.podNextTurn).apply()
        mutable.value = value
    }
    companion object {
        @Volatile private var instance: AppPreferences? = null
        fun getInstance(context: Context) = instance ?: synchronized(this) {
            instance ?: AppPreferences(context.applicationContext).also { instance = it }
        }
    }
}
