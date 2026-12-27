package com.retripperpod.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.delay
import com.retripperpod.route.Maneuver
import com.retripperpod.route.PodNavigation
import com.retripperpod.data.pref.AppPreferences
import com.retripperpod.data.pref.PodDisplayMode
import com.retripperpod.data.pref.PodDetail
import com.retripperpod.util.RideRuntime

data class TripperDevice(val name: String, val address: String)

@SuppressLint("MissingPermission")
@Composable
fun TripperDeviceListScreen(bleManager: TripperBleManager, onSettings: () -> Unit) {
    val context = LocalContext.current
    val adapter = remember { (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter }
    val state by bleManager.state.collectAsState()
    val permissions = if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
    fun permitted() = permissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    var permissionGranted by remember { mutableStateOf(permitted()) }
    var radioEnabled by remember { mutableStateOf(permissionGranted && adapter?.isEnabled == true) }
    var scanning by remember { mutableStateOf(false) }
    var scanGeneration by remember { mutableIntStateOf(0) }
    var scanMessage by remember { mutableStateOf("") }
    val devices = remember { mutableStateMapOf<String, TripperDevice>() }
    var showAll by remember { mutableStateOf(false) }
    var pin by remember { mutableStateOf("") }
    val permissionRequest = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionGranted = permitted()
        radioEnabled = permissionGranted && adapter?.isEnabled == true
        if (!permissionGranted) scanMessage = "Nearby device permission is required to scan."
    }
    val enableRequest = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        radioEnabled = permissionGranted && adapter?.isEnabled == true
    }

    DisposableEffect(scanning, scanGeneration, permissionGranted) {
        var scanner: android.bluetooth.le.BluetoothLeScanner? = null
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device
                val name = try { result.scanRecord?.deviceName ?: device.name ?: "Unnamed device" } catch (_: SecurityException) { "Unnamed device" }
                devices[device.address] = TripperDevice(name, device.address)
            }
            override fun onScanFailed(errorCode: Int) {
                scanMessage = "Scan failed ($errorCode). Check Bluetooth and try again."
                scanning = false
            }
        }
        if (scanning && permissionGranted && radioEnabled) {
            try {
                scanner = adapter?.bluetoothLeScanner
                if (scanner == null) { scanMessage = "Bluetooth scanner unavailable."; scanning = false }
                else scanner?.startScan(callback)
            } catch (_: Exception) { scanMessage = "Unable to start scan."; scanning = false }
        }
        onDispose { try { scanner?.stopScan(callback) } catch (_: Exception) {} }
    }
    LaunchedEffect(scanning, scanGeneration) {
        if (scanning) {
            delay(12000)
            scanning = false
            scanMessage = if (devices.isEmpty()) "No devices found. Turn on the bike and scan again." else "Scan complete"
        }
    }
    LaunchedEffect(state.phase) {
        if (state.phase == PodPhase.ENTER_PIN) pin = ""
        if (state.phase == PodPhase.CONNECTED) scanning = false
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Tripper Pod", style = MaterialTheme.typography.headlineLarge)
            Text("Pair your motorcycle display", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(when (state.phase) {
                        PodPhase.CONNECTED -> "Authorized"
                        PodPhase.ENTER_PIN -> "Enter pairing code"
                        PodPhase.VERIFYING -> "Verifying code"
                        PodPhase.CONNECTING, PodPhase.DISCOVERING -> "Connecting"
                        PodPhase.RECONNECTING -> "Reconnecting"
                        PodPhase.ERROR -> "Connection failed"
                        else -> "Not connected"
                    }, style = MaterialTheme.typography.titleLarge)
                    Text(state.message.ifBlank { "Switch on the bike and keep the pod nearby." })
                    state.address?.let { Text(it, style = MaterialTheme.typography.labelMedium) }
                    if (state.phase == PodPhase.ENTER_PIN) {
                        OutlinedTextField(pin, { pin = it.filter { c -> c in '0'..'9' }.take(6) },
                            label = { Text("6-digit code on the pod") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            modifier = Modifier.fillMaxWidth())
                        Button(onClick = { bleManager.sendPin(pin); pin = "" }, enabled = pin.length == 6) { Text("Authorize") }
                    }
                    if (state.phase !in listOf(PodPhase.IDLE, PodPhase.ERROR)) {
                        TextButton(onClick = { PodSession.disconnect(context) }) { Text("Disconnect / cancel") }
                    }
                    if (state.phase == PodPhase.ERROR) {
                        TextButton(onClick = { bleManager.forget() }) { Text("Clear saved pairing") }
                    }
                    TextButton(onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        clipboard.setPrimaryClip(android.content.ClipData.newPlainText("Tripper Bluetooth diagnostics", bleManager.diagnosticReport()))
                        android.widget.Toast.makeText(context, "Bluetooth diagnostics copied", android.widget.Toast.LENGTH_SHORT).show()
                    }) { Text("Copy Bluetooth diagnostics") }
                }
            }
        }
        if (state.phase == PodPhase.CONNECTED) item { PodDisplaySettings(onSettings) }
        if (state.phase == PodPhase.CONNECTED) item { PodPreview(bleManager) }
        if (state.phase == PodPhase.CONNECTED) item { PodGlyphPreview(bleManager) }
        item {
            when {
                adapter == null -> Text("This phone does not support Bluetooth.")
                !permissionGranted -> Button(onClick = { permissionRequest.launch(permissions) }) { Text("Allow Bluetooth access") }
                !radioEnabled -> Button(onClick = { enableRequest.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)) }) { Text("Turn on Bluetooth") }
                else -> {
                    Button(onClick = {
                        if (scanning) scanning = false else {
                            devices.clear(); scanMessage = "Looking for nearby devices…"; scanGeneration++; scanning = true
                        }
                    }, enabled = state.phase in listOf(PodPhase.IDLE, PodPhase.ERROR)) {
                        Text(if (scanning) "Stop scan" else "Scan for pod")
                    }
                    bleManager.getLastConnectedMac()?.let { mac ->
                        TextButton(onClick = {
                            try { scanning = false; PodSession.connect(context, mac) }
                            catch (_: Exception) { scanMessage = "Unable to reconnect." }
                        }, enabled = state.phase in listOf(PodPhase.IDLE, PodPhase.ERROR)) { Text("Reconnect last pod") }
                    }
                    Row {
                        Checkbox(showAll, { showAll = it })
                        Text("Show all nearby devices", modifier = Modifier.padding(top = 12.dp))
                    }
                }
            }
        }
        if (scanMessage.isNotBlank()) item { Text(scanMessage, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        val visible = devices.values.filter { showAll || it.name.equals("RE_DISP", true) || it.name.contains("tripper", true) || it.name.contains("royal", true) || it.name.contains("RE-", true) }
            .sortedBy { it.name }
        items(visible, key = { it.address }) { device ->
            Card(Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        Text(device.name, style = MaterialTheme.typography.titleMedium)
                        Text(device.address, style = MaterialTheme.typography.labelSmall)
                    }
                    TextButton(onClick = {
                        scanning = false
                        try { PodSession.connect(context, device.address) }
                        catch (_: Exception) { scanMessage = "Unable to connect." }
                    }, enabled = state.phase in listOf(PodPhase.IDLE, PodPhase.ERROR)) { Text("Connect") }
                }
            }
        }
        if (state.phase != PodPhase.CONNECTED) item { PodDisplaySettings(onSettings) }
    }
}

@Composable
private fun PodGlyphPreview(manager: TripperBleManager) {
    val context = LocalContext.current
    val settings by remember { AppPreferences.getInstance(context).settings }.collectAsState()
    val ride by RideRuntime.fix.collectAsState()
    var parked by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val allowed = parked && !ride.running && !settings.externalNavigation
    fun send(frame: ByteArray?) {
        message = if (frame != null && manager.sendPreview(frame)) "Preview queued. Check the pod." else "Unable to send preview."
    }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Pod symbol previews", style = MaterialTheme.typography.titleLarge)
            Text("These previews send distinct built-in pod screens for 15 seconds. They do not send music or weather text.", style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Checkbox(parked, { parked = it })
                Text("I am parked and ready to observe the pod")
            }
            TextButton(onClick = { send(PodNavigation.compassFrame(0f, settings.nightPod)) }, enabled = allowed) { Text("Compass sample · North") }
            TextButton(onClick = { send(PodNavigation.lowBatteryFrame(settings.nightPod)) }, enabled = allowed) { Text("Low battery symbol") }
            TextButton(onClick = { send(PodNavigation.noMobileDataFrame(settings.nightPod)) }, enabled = allowed) { Text("No mobile data symbol") }
            TextButton(onClick = { manager.clearPreview(); message = "Preview stopped." }) { Text("Stop and restore display") }
            if (message.isNotEmpty()) Text(message, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PodDisplaySettings(onSettings: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { AppPreferences.getInstance(context) }
    val settings by prefs.settings.collectAsState()
    val callPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        prefs.save(prefs.settings.value.copy(callAlerts = granted))
    }
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Pod display", style = MaterialTheme.typography.titleLarge)
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Incoming cellular call icon", Modifier.weight(1f))
                Switch(settings.callAlerts, { enabled ->
                    if (enabled && ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED)
                        callPermission.launch(Manifest.permission.READ_PHONE_STATE)
                    else prefs.save(settings.copy(callAlerts = enabled))
                })
            }
            Text("Requires Phone permission. Shows an icon while ringing. Internet calls may not be detected.",
                style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Pod night mode", Modifier.weight(1f))
                Switch(settings.nightPod, { prefs.save(settings.copy(nightPod = it)) })
            }
            Text("The pod supports day and night colors. Cockpit themes change the phone dashboard.",
                style = MaterialTheme.typography.bodySmall)
            PodDisplayMode.values().forEach { mode ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    RadioButton(selected = settings.podDisplayMode == mode, onClick = {
                        prefs.save(settings.copy(podDisplayMode = mode))
                    })
                    TextButton(onClick = { prefs.save(settings.copy(podDisplayMode = mode)) }) { Text(mode.label) }
                }
            }
            Text(when (settings.podDisplayMode) {
                PodDisplayMode.AUTO -> "Show active navigation turns, then compass when guidance is idle."
                PodDisplayMode.COMPASS -> "Send the phone's magnetic heading to the pod. Requires a compass sensor."
                PodDisplayMode.NAVIGATION -> "Show turn arrows from a route or enabled Maps/Waze notifications. Show the compass while no guidance is available."
                PodDisplayMode.CLOCK -> "Let the pod show its native clock. After a screen was active, the pod may briefly disconnect and reconnect."
                PodDisplayMode.PHONE_BATTERY -> "Show the low-battery symbol at 20% or below, otherwise show the compass. The symbol does not show a percentage."
                PodDisplayMode.MEDIA -> "Experimental: shows a generic symbol and remaining track time using the pod's numeric field. Active navigation takes priority. Track titles cannot currently be rendered on the pod."
            }, style = MaterialTheme.typography.bodySmall)
            if (settings.podDisplayMode == PodDisplayMode.MEDIA) {
                val media by com.retripperpod.extras.MediaMonitor.state.collectAsState()
                val track = media?.takeIf { settings.mediaEnabled && it.playing }
                if (track != null) {
                    Text("Phone playback · ${track.title}", style = MaterialTheme.typography.titleMedium)
                    if (track.artist.isNotBlank()) Text(track.artist, style = MaterialTheme.typography.bodySmall)
                } else Text("No active playback detected or media access is disabled.",
                    style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = onSettings) { Text("Media access settings") }
            }
            Text("Route display details", style = MaterialTheme.typography.titleMedium)
            PodDetail.values().forEach { detail ->
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    RadioButton(settings.podDetail == detail, onClick = {
                        prefs.save(settings.copy(podDetail = detail, showArrival = detail == PodDetail.ARRIVAL))
                    })
                    TextButton(onClick = { prefs.save(settings.copy(podDetail = detail, showArrival = detail == PodDetail.ARRIVAL)) }) {
                        Text(detail.label)
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Show next turn icon", Modifier.weight(1f))
                Switch(settings.podNextTurn, { prefs.save(settings.copy(podNextTurn = it)) })
            }
            Text("Route details apply to locally planned routes. External map notifications may only provide the current turn.",
                style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onSettings) { Text("Planning speed settings") }
            Text("Full map tiles, weather text, track titles and custom wallpapers have no verified pod frame.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PodPreview(manager: TripperBleManager) {
    val context = LocalContext.current
    val settings by remember { AppPreferences.getInstance(context).settings }.collectAsState()
    val ride by RideRuntime.fix.collectAsState()
    var maneuver by remember { mutableStateOf(Maneuver.LEFT) }
    var meters by remember { mutableStateOf("250") }
    var menu by remember { mutableStateOf(false) }
    var sent by remember { mutableStateOf(false) }
    val distance = meters.toFloatOrNull()
    val supported = maneuver != Maneuver.ROUNDABOUT && maneuver != Maneuver.DESTINATION
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Pod display preview", style = MaterialTheme.typography.titleLarge)
            Text("Preview a test arrow for 15 seconds while stopped. Your selected display mode then resumes.",
                style = MaterialTheme.typography.bodySmall)
            Box {
                OutlinedButton(onClick = { menu = true }) { Text(maneuver.name.replace('_', ' ')) }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    Maneuver.values().filter { it != Maneuver.ROUNDABOUT && it != Maneuver.DESTINATION }.forEach {
                        DropdownMenuItem(text = { Text(it.name.replace('_', ' ')) }, onClick = { maneuver = it; menu = false; sent = false })
                    }
                }
            }
            OutlinedTextField(meters, { meters = it.filter(Char::isDigit).take(6); sent = false },
                label = { Text("Distance (m)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            Button(enabled = !ride.running && !settings.externalNavigation && supported && distance != null,
                onClick = {
                    val frame = distance?.let { PodNavigation.frame(maneuver, it, settings.nightPod) }
                    sent = frame != null && manager.sendPreview(frame)
                }) { Text("Send preview") }
            TextButton(enabled = !ride.running, onClick = {
                manager.clearPreview(); sent = false
            }) { Text("Clear preview") }
            if (sent) Text("Preview queued for the pod.", style = MaterialTheme.typography.bodySmall)
        }
    }
}
