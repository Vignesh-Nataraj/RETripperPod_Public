package com.retripperpod.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.retripperpod.data.pref.*
import com.retripperpod.ui.theme.CockpitStyles

@Composable
internal fun DashboardSettings(settings: RiderSettings, onSave: (RiderSettings) -> Unit) {
    Panel {
        Text("Cockpit theme", style = MaterialTheme.typography.titleLarge)
        Text("Changes the ride gauge, dashboard card and app accent. Pod night mode is a separate setting.")
        val palette = CockpitStyles.palette(settings.cockpitTheme)
        Surface(color = palette.gauge, shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                androidx.compose.foundation.layout.Box(Modifier.size(18.dp).background(palette.accent,
                    androidx.compose.foundation.shape.CircleShape))
                Text("Selected · ${settings.cockpitTheme}", color = androidx.compose.ui.graphics.Color.White)
            }
        }
        CockpitStyles.names.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { name ->
                    if (settings.cockpitTheme == name) Button(onClick = {}) { Text(name) }
                    else OutlinedButton(onClick = { onSave(settings.copy(cockpitTheme = name)) }) { Text(name) }
                }
            }
        }
    }
    Panel {
        Text("Dashboard layout", style = MaterialTheme.typography.titleLarge)
        Text("The speedometer stays at the top. Arrange the cards below for your ride.")
        DashboardLayouts.presets.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { preset ->
                    val select = {
                        if (preset == "Custom") onSave(settings.copy(dashboardLayout = preset))
                        else onSave(settings.copy(dashboardLayout = preset, widgetOrder = DashboardLayouts.order(preset),
                            hiddenWidgets = DashboardLayouts.hidden(preset), compactGauge = preset == "Minimal"))
                    }
                    if (settings.dashboardLayout == preset) Button(onClick = {}) { Text(preset) }
                    else OutlinedButton(onClick = select) { Text(preset) }
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Compact speedometer", Modifier.weight(1f))
            Switch(settings.compactGauge, { onSave(settings.copy(dashboardLayout = "Custom", compactGauge = it)) })
        }
        Text("Card visibility and order", style = MaterialTheme.typography.titleMedium)
        settings.widgetOrder.forEachIndexed { index, widget ->
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Switch(checked = widget !in settings.hiddenWidgets, onCheckedChange = { visible ->
                    val hidden = if (visible) settings.hiddenWidgets - widget else settings.hiddenWidgets + widget
                    onSave(settings.copy(dashboardLayout = "Custom", hiddenWidgets = hidden))
                })
                Text(widget.label, Modifier.weight(1f))
                fun move(delta: Int) {
                    val order = settings.widgetOrder.toMutableList()
                    val target = index + delta
                    if (target in order.indices) {
                        val moved = order.removeAt(index)
                        order.add(target, moved)
                        onSave(settings.copy(dashboardLayout = "Custom", widgetOrder = order))
                    }
                }
                TextButton(onClick = { move(-1) }, enabled = index > 0) { Text("↑") }
                TextButton(onClick = { move(1) }, enabled = index < settings.widgetOrder.lastIndex) { Text("↓") }
            }
        }
    }
}
