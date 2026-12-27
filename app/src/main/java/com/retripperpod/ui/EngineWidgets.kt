package com.retripperpod.ui

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.retripperpod.data.pref.DashboardWidget
import com.retripperpod.data.pref.RiderSettings
import com.retripperpod.engine.EngineSession
import com.retripperpod.engine.ObdProtocol
import com.retripperpod.util.RideRuntime

@Composable
internal fun EngineWidget(settings: RiderSettings, onSettings: (() -> Unit)?) {
    val state by EngineSession.state.collectAsState()
    val fix by RideRuntime.fix.collectAsState()
    val gear = ObdProtocol.estimateGear(state.rpm, fix.speedKmh, settings.gearRatios)
    Panel {
        Text("Engine", style = MaterialTheme.typography.titleLarge)
        Text(state.rpm?.let { "${it} rpm" } ?: "— rpm", style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary)
        state.rpm?.let { rpm ->
            val scale = maxOf(8000, ((rpm + 999) / 1000) * 1000)
            LinearProgressIndicator(progress = { (rpm.toFloat() / scale).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(10.dp))
            Text("Display scale · $scale rpm", style = MaterialTheme.typography.bodySmall)
        }
        Text(state.status, style = MaterialTheme.typography.bodySmall)
        Text(gear?.let { "Estimated gear · $it" } ?: if (settings.gearRatios.isEmpty())
            "Gear estimate needs calibrated ratios." else "Estimated gear · unavailable")
        if (onSettings != null) OutlinedButton(onClick = onSettings) { Text("Engine settings") }
    }
}

@SuppressLint("MissingPermission")
@Composable
internal fun EngineSettings(settings: RiderSettings, onSave: (RiderSettings) -> Unit) {
    val context = LocalContext.current
    val state by EngineSession.state.collectAsState()
    var picker by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var devices by remember { mutableStateOf(emptyList<Pair<String, String>>()) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) picker = true else message = "Nearby devices permission is required."
    }
    fun loadDevices() {
        try {
            val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
            if (adapter == null || !adapter.isEnabled) {
                message = "Enable Bluetooth in Android settings."
                return
            }
            devices = adapter.bondedDevices.map { (it.name ?: "Unnamed device") to it.address }.sortedBy { it.first }
        } catch (_: SecurityException) { message = "Bluetooth permission is required."; devices = emptyList() }
    }
    LaunchedEffect(picker) { if (picker) loadDevices() }
    Panel {
        Text("Engine diagnostics", style = MaterialTheme.typography.titleLarge)
        Text("Optional ELM327-compatible classic Bluetooth SPP adapter. Your bike and adapter must support OBD-II RPM (PID 010C). Pair the adapter in Android first.")
        Text(state.rpm?.let { "${it} rpm · ${state.status}" } ?: state.status)
        if (state.active) Button(onClick = { EngineSession.disconnect(context) }) { Text("Disconnect adapter") }
        else Button(onClick = {
            message = ""
            if (Build.VERSION.SDK_INT >= 31 && ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED)
                permission.launch(Manifest.permission.BLUETOOTH_CONNECT)
            else picker = true
        }) { Text("Choose paired adapter") }
        TextButton(onClick = {
            try { context.startActivity(Intent(android.provider.Settings.ACTION_BLUETOOTH_SETTINGS)) } catch (_: Exception) {}
        }) { Text("Android Bluetooth settings") }
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
        var ratios by remember(settings.gearRatios) { mutableStateOf(
            (0 until 5).map { settings.gearRatios.getOrNull(it)?.toString().orEmpty() }) }
        Text("Gear estimation", style = MaterialTheme.typography.titleMedium)
        Text("Optional. Enter measured RPM per km/h for gears 1–5, highest ratio first. Clutch slip and GPS errors can affect the estimate.",
            style = MaterialTheme.typography.bodySmall)
        ratios.forEachIndexed { i, value ->
            OutlinedTextField(value, { text -> ratios = ratios.toMutableList().also { it[i] = text.take(8) } },
                label = { Text("Gear ${i + 1} · RPM / km/h") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        }
        val parsed = ratios.mapNotNull { it.toFloatOrNull() }
        val valid = parsed.size == 5 && parsed.all { it.isFinite() && it > 0 } &&
            parsed.zipWithNext().all { (a, b) -> a > b }
        Button(enabled = valid, onClick = { onSave(settings.copy(gearRatios = parsed)) }) { Text("Save ratios") }
        TextButton(onClick = {
            ratios = List(5) { "" }
            onSave(settings.copy(gearRatios = emptyList()))
        }) { Text("Clear calibration") }
    }
    if (picker) AlertDialog(onDismissRequest = { picker = false }, title = { Text("Paired Bluetooth devices") }, text = {
        Column {
            if (devices.isEmpty()) Text(message.ifBlank { "No paired devices. Pair your OBD adapter in Android settings." })
            devices.forEach { (name, address) ->
                TextButton(onClick = {
                    picker = false
                    onSave(settings.copy(dashboardLayout = "Custom", hiddenWidgets = settings.hiddenWidgets - DashboardWidget.ENGINE))
                    EngineSession.connect(context, address)
                }) { Text("$name · $address") }
            }
        }
    }, confirmButton = { TextButton(onClick = { picker = false }) { Text("Cancel") } })
}
