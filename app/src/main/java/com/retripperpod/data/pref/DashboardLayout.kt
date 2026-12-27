package com.retripperpod.data.pref

/** Speed remains visible at the top in every layout. */
enum class DashboardWidget(val label: String) {
    COMPASS("Compass"), TRIPS("Trip meters"), RIDE_STATS("Ride statistics"),
    FUEL("Fuel estimate"), ENGINE("Engine RPM"), POD("Pod status"),
    WEATHER("Weather"), MEDIA("Media"), DEVICE("Battery & headset")
}

object DashboardLayouts {
    val all = DashboardWidget.values().toList()
    val presets = listOf("Cruise", "Touring", "Minimal", "Custom")
    fun order(preset: String): List<DashboardWidget> = (when (preset) {
        "Cruise" -> listOf(DashboardWidget.COMPASS, DashboardWidget.RIDE_STATS, DashboardWidget.TRIPS,
            DashboardWidget.FUEL, DashboardWidget.ENGINE, DashboardWidget.POD)
        "Touring" -> listOf(DashboardWidget.TRIPS, DashboardWidget.FUEL, DashboardWidget.COMPASS,
            DashboardWidget.RIDE_STATS, DashboardWidget.ENGINE, DashboardWidget.POD)
        "Minimal" -> listOf(DashboardWidget.RIDE_STATS, DashboardWidget.COMPASS, DashboardWidget.TRIPS,
            DashboardWidget.FUEL, DashboardWidget.ENGINE, DashboardWidget.POD)
        else -> all
    } + all).distinct()
    fun hidden(preset: String): Set<DashboardWidget> = when (preset) {
        "Minimal" -> setOf(DashboardWidget.COMPASS, DashboardWidget.TRIPS, DashboardWidget.FUEL, DashboardWidget.ENGINE,
            DashboardWidget.POD, DashboardWidget.WEATHER, DashboardWidget.MEDIA, DashboardWidget.DEVICE)
        else -> setOf(DashboardWidget.ENGINE, DashboardWidget.WEATHER, DashboardWidget.MEDIA, DashboardWidget.DEVICE)
    }
    fun parseOrder(raw: String?): List<DashboardWidget> {
        val saved = raw.orEmpty().split(",").mapNotNull { name -> all.find { it.name == name } }.distinct()
        return saved + all.filterNot { it in saved }
    }
}
