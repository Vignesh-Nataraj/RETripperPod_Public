package com.retripperpod.data.pref

import org.junit.Assert.*
import org.junit.Test

class DashboardLayoutsTest {
    @Test fun presetsContainEveryWidgetOnce() {
        for (preset in DashboardLayouts.presets) {
            val order = DashboardLayouts.order(preset)
            assertEquals(DashboardLayouts.all.toSet(), order.toSet())
            assertEquals(DashboardLayouts.all.size, order.size)
        }
    }
    @Test fun savedOrderRecoversFromUnknownOrMissingWidgets() {
        val order = DashboardLayouts.parseOrder("TRIPS,UNKNOWN,TRIPS,COMPASS")
        assertEquals(listOf(DashboardWidget.TRIPS, DashboardWidget.COMPASS), order.take(2))
        assertEquals(DashboardLayouts.all.toSet(), order.toSet())
    }
}
