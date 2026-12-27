package com.retripperpod.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.location.Geocoder
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.retripperpod.R
import com.retripperpod.RETripperPodApp
import com.retripperpod.bluetooth.PodPhase
import com.retripperpod.bluetooth.TripperBleManager
import com.retripperpod.bluetooth.TripperDeviceListScreen
import com.retripperpod.data.entity.FuelEntryEntity
import com.retripperpod.data.local.AppDatabase
import com.retripperpod.data.pref.AppPreferences
import com.retripperpod.data.pref.RiderSettings
import com.retripperpod.data.pref.DashboardWidget
import com.retripperpod.data.pref.DashboardLayouts
import com.retripperpod.ui.theme.CockpitStyles
import com.retripperpod.route.*
import com.retripperpod.ui.theme.RETripperPodTheme
import com.retripperpod.util.RideRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

private val tabs = listOf("Ride", "Route", "Pod", "Fuel", "Settings")
private val tabIcons = listOf(R.drawable.ic_tab_ride, R.drawable.ic_tab_route, R.drawable.ic_tab_pod, R.drawable.ic_tab_fuel, R.drawable.ic_tab_settings)

@Composable
fun RiderApp(pod: TripperBleManager) {
    val context = LocalContext.current
    val app = context.applicationContext as RETripperPodApp
    val db = remember { AppDatabase.getDatabase(context) }
    val prefs = remember { AppPreferences.getInstance(context) }
    val settings by prefs.settings.collectAsState()
    val routeStore = remember { RouteStore.get(context) }
    val route by routeStore.state.collectAsState()
    val fix by RideRuntime.fix.collectAsState()
    val podState by pod.state.collectAsState()
    val odo by remember { db.odometerDao().watchOdometer() }.collectAsState(initial = null)
    val profile by remember { db.bikeProfileDao().watchBikeProfile() }.collectAsState(initial = null)
    val entries by remember { db.fuelEntryDao().watchFuelEntries() }.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable { mutableStateOf("Ride") }
    var pendingRoute by rememberSaveable { mutableStateOf(false) }
    var permissionMessage by remember { mutableStateOf("") }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        RideRuntime.start(context)
        if (pendingRoute) routeStore.start()
        pendingRoute = false
    }
    fun beginRide(withRoute: Boolean) {
        val flags = context.getSharedPreferences("permission_prompts", Context.MODE_PRIVATE)
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            !flags.getBoolean("notifications_asked", false)) {
            pendingRoute = withRoute
            flags.edit().putBoolean("notifications_asked", true).apply()
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            RideRuntime.start(context)
            if (withRoute) routeStore.start()
        }
    }
    val locationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            val withRoute = pendingRoute
            pendingRoute = false
            beginRide(withRoute)
        } else { permissionMessage = "Enable precise location in Android settings to track rides."; pendingRoute = false }
    }
    fun startRide(withRoute: Boolean = false) {
        permissionMessage = ""
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
            beginRide(withRoute)
        } else {
            pendingRoute = withRoute
            locationPermission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val path = withContext(Dispatchers.IO) { copyPhoto(context, uri) }
            if (path != null) {
                val existing = db.bikeProfileDao().getBikeProfile()
                if (existing != null) db.bikeProfileDao().updateBikeProfile(existing.copy(customImageUri = path))
            } else permissionMessage = "Unable to read that image."
        }
    }
    BackHandler(tab != "Ride") { tab = "Ride" }
    RETripperPodTheme(darkTheme = settings.theme != "light" && (settings.theme != "system" ||
        androidx.compose.foundation.isSystemInDarkTheme()), cockpitTheme = settings.cockpitTheme) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            bottomBar = {
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                    tabs.forEachIndexed { index, name ->
                        NavigationBarItem(selected = tab == name, onClick = { tab = name },
                            icon = { Icon(painterResource(tabIcons[index]), contentDescription = null, modifier = Modifier.size(23.dp)) },
                            label = { Text(name) })
                    }
                }
            }
        ) { padding ->
            Box(Modifier.fillMaxSize().padding(padding)) {
                when (tab) {
                    "Ride" -> RidePage(profile?.ownerName ?: "Rider", profile?.bikeModel ?: "Classic 350 Reborn Chrome Red",
                        profile?.customImageUri, settings, fix, entries, odo?.totalDistanceKm ?: 0.0,
                        odo?.tripAKm ?: 0.0, odo?.tripBKm ?: 0.0, route, podState.phase == PodPhase.CONNECTED,
                        onStart = { startRide() }, onStop = { RideRuntime.stop(context) }, onPod = { tab = "Pod" },
                        onSettings = { tab = "Settings" },
                        onReset = { trip -> scope.launch(Dispatchers.IO) {
                            if (trip == "A") db.odometerDao().resetA("A") else db.odometerDao().resetB("B")
                        } }, onPhoto = { photoPicker.launch(arrayOf("image/*")) })
                    "Route" -> RoutePage(route, routeStore, fix.location, settings.mph,
                        onStart = { startRide(true) }, onStop = { routeStore.stop() })
                    "Pod" -> TripperDeviceListScreen(pod, onSettings = { tab = "Settings" })
                    "Fuel" -> FuelPage(entries, settings, odo?.totalDistanceKm ?: 0.0,
                        onSave = { entry -> scope.launch(Dispatchers.IO) { app.fuelRepository.insertFuelEntry(entry) } },
                        onFuel = { prefs.save(settings.copy(fuelLiters = it)) })
                    "Settings" -> SettingsPage(settings, onSave = { prefs.save(it) },
                        onPhoto = { photoPicker.launch(arrayOf("image/*")) },
                        onClearPhoto = { scope.launch(Dispatchers.IO) {
                            db.bikeProfileDao().getBikeProfile()?.let { db.bikeProfileDao().updateBikeProfile(it.copy(customImageUri = null)) }
                        } },
                        odometer = odo?.totalDistanceKm ?: 0.0, rideActive = fix.running,
                        onCalibrate = { km -> scope.launch(Dispatchers.IO) { db.odometerDao().calibrate(km, System.currentTimeMillis()) } },
                        onProfile = { owner, bike -> scope.launch(Dispatchers.IO) {
                            db.bikeProfileDao().getBikeProfile()?.let { db.bikeProfileDao().updateBikeProfile(it.copy(ownerName = owner, bikeModel = bike)) }
                        } }, owner = profile?.ownerName ?: "Rider", bike = profile?.bikeModel ?: "Classic 350 Reborn Chrome Red")
                }
                if (permissionMessage.isNotBlank()) {
                    LaunchedEffect(permissionMessage) { kotlinx.coroutines.delay(5000); permissionMessage = "" }
                    Snackbar(Modifier.align(Alignment.BottomCenter).padding(12.dp), action = {
                        TextButton(onClick = { permissionMessage = "" }) { Text("Dismiss") }
                    }) { Text(permissionMessage) }
                }
            }
        }
    }
}

private fun copyPhoto(context: Context, uri: Uri): String? = try {
    val resolver = context.contentResolver
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) sample *= 2
    val bitmap = resolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
    } ?: throw IllegalArgumentException("Invalid image")
    val file = File(context.filesDir, "rider_bike_${java.util.UUID.randomUUID()}.jpg")
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) }
    bitmap.recycle()
    file.absolutePath
} catch (_: Exception) { null }

@Composable
private fun Page(title: String, subtitle: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("RETRIPPERPOD", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Text(title, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
        Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        content()
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

private fun distance(km: Double, mph: Boolean) = "%.1f %s".format(if (mph) km * 0.621371 else km, if (mph) "mi" else "km")
@Composable
private fun RidePage(owner: String, bike: String, photo: String?, settings: RiderSettings,
    fix: com.retripperpod.util.RideFix, entries: List<FuelEntryEntity>, odo: Double, a: Double, b: Double, route: RouteState, connected: Boolean,
    onStart: () -> Unit, onStop: () -> Unit, onPod: () -> Unit, onSettings: () -> Unit,
    onReset: (String) -> Unit, onPhoto: () -> Unit) {
    var reset by remember { mutableStateOf<String?>(null) }
    Page("Welcome $owner", bike) {
        val bitmap = remember(photo) { photo?.let { BitmapFactory.decodeFile(it) } }
        if (bitmap != null) {
            Image(bitmap.asImageBitmap(), "Bike photo", Modifier.fillMaxWidth().height(150.dp).clickable(onClick = onPhoto),
                contentScale = ContentScale.Crop)
        }
        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = CockpitStyles.palette(settings.cockpitTheme).gauge)) {
            Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("${settings.cockpitTheme.uppercase()} · " + if (!fix.running) "RIDE DASHBOARD" else if (fix.location == null) "ACQUIRING GPS" else "GPS ACTIVE",
                    color = CockpitStyles.palette(settings.cockpitTheme).secondary, fontSize = 12.sp, letterSpacing = 2.sp, fontWeight = FontWeight.Bold)
                Box(Modifier.size(if (settings.compactGauge) 150.dp else 210.dp), contentAlignment = Alignment.Center) {
                    val speed = fix.speedKmh?.let { if (settings.mph) it * 0.621371f else it }
                    if (settings.animatedScene) DashboardScene(settings.sceneStyle, fix.speedKmh, settings.cockpitTheme)
                    CockpitGauge(settings.cockpitTheme, speed, settings.mph)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(speed?.roundToInt()?.toString() ?: "—", color = Color.White, fontSize = if (settings.compactGauge) 40.sp else 58.sp, fontWeight = FontWeight.Bold)
                        Text(if (settings.mph) "mph" else "km/h", color = Color.LightGray, fontSize = 16.sp)
                    }
                }
                Text(fix.error ?: fix.location?.let { "Accuracy ±%.0f m".format(it.accuracy) }
                    ?: if (fix.running) "Waiting for GPS. Move outdoors for a clearer signal." else "Start a ride for live speed",
                    color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                if (fix.running && settings.cruiseTargetKmh > 0 && fix.speedKmh != null) {
                    val current = fix.speedKmh
                    val target = settings.cruiseTargetKmh
                    val advice = when {
                        current > target + 5 -> "Above target"
                        current < target - 5 -> "Below target"
                        else -> "In target range"
                    }
                    Text("Cruise advisory · $advice", color = CockpitStyles.palette(settings.cockpitTheme).secondary,
                        style = MaterialTheme.typography.bodySmall)
                }
                if (fix.error != null) {
                    val context = LocalContext.current
                    TextButton(onClick = {
                        try { context.startActivity(Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)) } catch (_: Exception) {}
                    }) { Text("Open location settings") }
                }
                Spacer(Modifier.height(12.dp))
                Button(onClick = if (fix.running) onStop else onStart, modifier = Modifier.fillMaxWidth()) {
                    Text(if (fix.running) "End ride" else "Start GPS ride")
                }
            }
        }
        settings.widgetOrder.forEach { widget ->
            if (widget !in settings.hiddenWidgets) when (widget) {
                DashboardWidget.COMPASS -> CompassWidget()
                DashboardWidget.RIDE_STATS -> Panel {
                    Text("Ride statistics", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    if (fix.running) RideStatsWidget(fix.startedElapsedMs, fix.maxSpeedKmh, settings.mph)
                    else Text("Start a GPS ride to track duration and maximum speed.")
                }
                DashboardWidget.TRIPS -> Panel {
                    Text("Trip meters", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text("App distance  ·  ${distance(odo, settings.mph)}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    listOf("A" to a, "B" to b).forEach { (name, value) ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Trip $name", Modifier.weight(1f))
                            Text(distance(value, settings.mph), fontWeight = FontWeight.Bold)
                            TextButton(onClick = { reset = name }) { Text("Reset") }
                        }
                    }
                }
                DashboardWidget.FUEL -> Panel {
                    Text("Fuel range estimate", style = MaterialTheme.typography.titleLarge)
                    val sorted = entries.sortedBy { it.odometerReading }
                    val liters = sorted.drop(1).sumOf { it.liters }
                    val economy = if (sorted.size >= 2 && liters > 0)
                        ((sorted.last().odometerReading - sorted.first().odometerReading) / liters).takeIf { it > 0 } else null
                    Text(economy?.let { "Estimated range · ${distance(it * settings.fuelLiters, settings.mph)}" }
                        ?: "Log two full refills to estimate range.")
                }
                DashboardWidget.ENGINE -> EngineWidget(settings, onSettings = null)
                DashboardWidget.WEATHER -> WeatherWidget(settings, onSettings)
                DashboardWidget.MEDIA -> MediaWidget(settings, onSettings)
                DashboardWidget.DEVICE -> DeviceWidget()
                DashboardWidget.POD -> Panel {
                    Text(if (connected) "Pod authorized" else "Tripper Pod disconnected", style = MaterialTheme.typography.titleMedium)
                    Text(route.next?.let { "Next waypoint · ${it.name}" } ?: "Pair a pod or configure a waypoint route.")
                    OutlinedButton(onClick = onPod) { Text("Open pod controls") }
                }
            }
        }
    }
    reset?.let { trip ->
        AlertDialog(onDismissRequest = { reset = null }, title = { Text("Reset Trip $trip?") },
            confirmButton = { TextButton(onClick = { onReset(trip); reset = null }) { Text("Reset") } },
            dismissButton = { TextButton(onClick = { reset = null }) { Text("Cancel") } })
    }
}

@Composable
private fun RoutePage(route: RouteState, store: RouteStore, location: android.location.Location?, mph: Boolean,
    onStart: () -> Unit, onStop: () -> Unit) {
    var editing by remember { mutableStateOf<Waypoint?>(null) }
    var dialog by remember { mutableStateOf(false) }
    Page("Route planner", "Build an ordered waypoint route with your own instructions.") {
        Panel {
            Text(if (route.next != null) "Guidance active" else "Route controls",
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            val next = route.next
            if (next != null) {
                Text("Next · ${next.name}", style = MaterialTheme.typography.titleMedium)
                if (next.instruction.isNotBlank()) Text(next.instruction)
                if (location != null) {
                    val (meters, bearing) = directionTo(location, next)
                    Text("${distance(meters / 1000.0, mph)} · bearing ${bearing.roundToInt()}°")
                } else Text("Waiting for GPS")
                Button(onClick = onStop, modifier = Modifier.fillMaxWidth()) { Text("Stop guidance") }
            } else {
                Button(onClick = onStart, enabled = route.points.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                    Text("Start waypoint guidance")
                }
            }
            Text("Guidance follows straight lines between points. The pod shows supported turn arrows and distance. Roundabouts and destinations use the bearing compass. Notes remain on the phone.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Waypoints", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            FilledTonalButton(onClick = { editing = null; dialog = true }) { Text("Add point") }
        }
        if (route.points.isEmpty()) Panel { Text("No waypoints yet. Add a place, coordinates or your current location.") }
        route.points.forEachIndexed { index, point ->
            Panel {
                Text("${index + 1}  ·  ${point.name}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("${point.maneuver.name.lowercase().replace('_', ' ')} · %.5f, %.5f".format(point.latitude, point.longitude),
                    style = MaterialTheme.typography.bodySmall)
                if (point.instruction.isNotBlank()) Text(point.instruction)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = { editing = point; dialog = true }) { Text("Edit") }
                    TextButton(onClick = {
                        val list = route.points.toMutableList()
                        if (index > 0) { list[index] = list[index - 1]; list[index - 1] = point; store.setPoints(list) }
                    }, enabled = index > 0) { Text("Move up") }
                    TextButton(onClick = { store.setPoints(route.points.filterNot { it.id == point.id }) }) { Text("Remove") }
                }
            }
        }
    }
    if (dialog) WaypointDialog(editing, location, onDismiss = { dialog = false }, onSave = { point ->
        val list = route.points.toMutableList()
        val index = list.indexOfFirst { it.id == point.id }
        if (index >= 0) list[index] = point else list.add(point)
        store.setPoints(list); dialog = false
    })
}

@Suppress("DEPRECATION")
@Composable
private fun WaypointDialog(existing: Waypoint?, location: android.location.Location?, onDismiss: () -> Unit, onSave: (Waypoint) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember(existing) { mutableStateOf(existing?.name ?: "") }
    var lat by remember(existing) { mutableStateOf(existing?.latitude?.toString() ?: "") }
    var lon by remember(existing) { mutableStateOf(existing?.longitude?.toString() ?: "") }
    var note by remember(existing) { mutableStateOf(existing?.instruction ?: "") }
    var maneuver by remember(existing) { mutableStateOf(existing?.maneuver ?: Maneuver.CONTINUE) }
    var search by remember { mutableStateOf("") }
    var result by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val latitude = lat.toDoubleOrNull()
    val longitude = lon.toDoubleOrNull()
    val valid = name.isNotBlank() && latitude != null && latitude in -90.0..90.0 &&
        longitude != null && longitude in -180.0..180.0
    AlertDialog(onDismissRequest = onDismiss, title = { Text(if (existing == null) "Add waypoint" else "Edit waypoint") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(search, { search = it }, label = { Text("Search place") }, singleLine = true)
                TextButton(enabled = search.isNotBlank() && !searching, onClick = {
                    searching = true
                    scope.launch {
                        val found = withContext(Dispatchers.IO) {
                            try { if (Geocoder.isPresent()) Geocoder(context).getFromLocationName(search, 1)?.firstOrNull() else null }
                            catch (_: Exception) { null }
                        }
                        if (found != null) {
                            lat = found.latitude.toString(); lon = found.longitude.toString()
                            if (name.isBlank()) name = found.featureName ?: search
                            result = found.getAddressLine(0) ?: "Location found"
                        } else result = "Search unavailable. Enter coordinates below."
                        searching = false
                    }
                }) { Text(if (searching) "Searching…" else "Find place") }
                if (result.isNotBlank()) Text(result, style = MaterialTheme.typography.bodySmall)
                if (location != null) TextButton(onClick = {
                    lat = location.latitude.toString(); lon = location.longitude.toString()
                    if (name.isBlank()) name = "Current location"
                }) { Text("Use current GPS location") }
                OutlinedTextField(name, { name = it.take(80) }, label = { Text("Waypoint name") }, singleLine = true)
                OutlinedTextField(lat, { lat = it }, label = { Text("Latitude") }, singleLine = true)
                OutlinedTextField(lon, { lon = it }, label = { Text("Longitude") }, singleLine = true)
                OutlinedTextField(note, { note = it.take(240) }, label = { Text("Ride instruction / note") })
                Box {
                    OutlinedButton(onClick = { menu = true }) { Text(maneuver.name.replace('_', ' ')) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        Maneuver.values().forEach { value ->
                            DropdownMenuItem(text = { Text(value.name.replace('_', ' ')) }, onClick = { maneuver = value; menu = false })
                        }
                    }
                }
            }
        }, confirmButton = {
            TextButton(enabled = valid, onClick = {
                if (latitude != null && longitude != null) {
                    val point = existing?.copy(name = name.trim(), latitude = latitude, longitude = longitude, instruction = note.trim(), maneuver = maneuver)
                        ?: Waypoint(name = name.trim(), latitude = latitude, longitude = longitude, instruction = note.trim(), maneuver = maneuver)
                    onSave(point)
                }
            }) { Text("Save") }
        }, dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } })
}

@Composable
private fun FuelPage(entries: List<FuelEntryEntity>, settings: RiderSettings, odometer: Double,
    onSave: (FuelEntryEntity) -> Unit, onFuel: (Float) -> Unit) {
    var adding by remember { mutableStateOf(false) }
    var liters by remember { mutableStateOf("") }
    var cost by remember { mutableStateOf("") }
    var odo by remember { mutableStateOf("") }
    var fuel by remember(settings.fuelLiters) { mutableStateOf(settings.fuelLiters.toString()) }
    // Entries represent full-tank refills. Exclude the first fill from the measured interval.
    val sorted = entries.sortedBy { it.odometerReading }
    val litersUsed = sorted.drop(1).sumOf { it.liters }
    val economy = if (sorted.size >= 2 && litersUsed > 0)
        ((sorted.last().odometerReading - sorted.first().odometerReading) / litersUsed).takeIf { it > 0 } else null
    Page("Fuel log", "Record full-tank refills to estimate trip fuel efficiency.") {
        Panel {
            Text("Fuel trip efficiency", style = MaterialTheme.typography.titleMedium)
            Text(economy?.let { "%.1f km/L".format(it) } ?: "— km/L", style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Text(if (economy != null) "Estimated range · ${distance(economy * settings.fuelLiters, false)}" else "Add two full refills with odometer readings.")
            OutlinedTextField(fuel, { fuel = it }, label = { Text("Fuel currently in tank (L)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            val amount = fuel.toFloatOrNull()
            TextButton(onClick = { if (amount != null) onFuel(amount) }, enabled = amount != null && amount in 0f..settings.tankLiters) { Text("Save fuel estimate") }
        }
        Button(onClick = { liters = ""; cost = ""; odo = if (odometer > 0) "%.1f".format(java.util.Locale.US, odometer) else ""; adding = true },
            modifier = Modifier.fillMaxWidth()) { Text("Log full refill") }
        Text("Refill history", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (entries.isEmpty()) Panel { Text("No refills recorded yet.") }
        entries.forEach { entry ->
            Panel {
                Text("%.2f L  ·  ₹%.2f".format(entry.liters, entry.cost), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("${DateFormat.getDateInstance().format(Date(entry.timestamp))} · %.1f km".format(entry.odometerReading))
            }
        }
    }
    if (adding) {
        val l = liters.toDoubleOrNull()
        val c = cost.toDoubleOrNull()
        val o = odo.toDoubleOrNull()
        val valid = l != null && l > 0 && l <= settings.tankLiters && c != null && c >= 0 && o != null && o >= 0
        AlertDialog(onDismissRequest = { adding = false }, title = { Text("Log full refill") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val keyboard = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                OutlinedTextField(liters, { liters = it }, label = { Text("Liters added") }, keyboardOptions = keyboard, singleLine = true)
                OutlinedTextField(cost, { cost = it }, label = { Text("Cost (₹)") }, keyboardOptions = keyboard, singleLine = true)
                OutlinedTextField(odo, { odo = it }, label = { Text("Bike odometer (km)") }, keyboardOptions = keyboard, singleLine = true)
                Text("Use the bike's odometer reading consistently.", style = MaterialTheme.typography.bodySmall)
            }
        }, confirmButton = {
            TextButton(enabled = valid, onClick = {
                if (l != null && c != null && o != null) { onSave(FuelEntryEntity(liters = l, cost = c, odometerReading = o)); adding = false }
            }) { Text("Save") }
        }, dismissButton = { TextButton(onClick = { adding = false }) { Text("Cancel") } })
    }
}

@Composable
private fun SettingsPage(settings: RiderSettings, onSave: (RiderSettings) -> Unit, onPhoto: () -> Unit,
    onClearPhoto: () -> Unit, onProfile: (String, String) -> Unit, owner: String, bike: String,
    odometer: Double, rideActive: Boolean, onCalibrate: (Double) -> Unit) {
    var tank by remember(settings.tankLiters) { mutableStateOf(settings.tankLiters.toString()) }
    var rider by remember(owner) { mutableStateOf(owner) }
    var model by remember(bike) { mutableStateOf(bike) }
    var calibration by remember(odometer) { mutableStateOf("%.1f".format(java.util.Locale.US, odometer)) }
    Page("Settings", "Personalize your rider dashboard and pod display.") {
        Panel {
            Text("Rider profile", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(rider, { rider = it.take(40) }, label = { Text("Rider name") }, singleLine = true)
            OutlinedTextField(model, { model = it.take(80) }, label = { Text("Bike model") }, singleLine = true)
            Button(onClick = { onProfile(rider.trim(), model.trim()) }, enabled = rider.isNotBlank() && model.isNotBlank()) { Text("Save profile") }
            OutlinedButton(onClick = onPhoto) { Text("Choose bike photo") }
            TextButton(onClick = onClearPhoto) { Text("Remove photo") }
        }
        Panel {
            Text("Appearance", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("dark", "light", "system").forEach { mode ->
                    if (settings.theme == mode) Button(onClick = {}) { Text(mode.replaceFirstChar { it.uppercase() }) }
                    else OutlinedButton(onClick = { onSave(settings.copy(theme = mode)) }) { Text(mode.replaceFirstChar { it.uppercase() }) }
                }
            }
            Text("Speed and distance units")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onSave(settings.copy(mph = false)) }, enabled = settings.mph) { Text("km/h") }
                OutlinedButton(onClick = { onSave(settings.copy(mph = true)) }, enabled = !settings.mph) { Text("mph") }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Pod night mode", Modifier.weight(1f))
                Switch(checked = settings.nightPod, onCheckedChange = { onSave(settings.copy(nightPod = it)) })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Animated dashboard", Modifier.weight(1f))
                Switch(checked = settings.animatedScene, onCheckedChange = { onSave(settings.copy(animatedScene = it)) })
            }
            if (settings.animatedScene) {
                Text("Dashboard scene color")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Ember", "Ocean", "Midnight").forEach { scene ->
                        OutlinedButton(onClick = { onSave(settings.copy(sceneStyle = scene)) },
                            enabled = settings.sceneStyle != scene) { Text(scene) }
                    }
                }
            }
        }
        DashboardSettings(settings, onSave)
        ExtrasSettings(settings, onSave)
        Panel {
            Text("Cruise advisory", style = MaterialTheme.typography.titleLarge)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Show target speed range", Modifier.weight(1f))
                Switch(settings.cruiseTargetKmh > 0, { onSave(settings.copy(cruiseTargetKmh = if (it) 60f else 0f)) })
            }
            if (settings.cruiseTargetKmh > 0) {
                Text("Target · ${settings.cruiseTargetKmh.roundToInt()} km/h")
                Slider(settings.cruiseTargetKmh, { onSave(settings.copy(cruiseTargetKmh = it)) }, valueRange = 20f..130f)
            }
            Text("Visual guidance only. This feature does not control the motorcycle.", style = MaterialTheme.typography.bodySmall)
        }
        EngineSettings(settings, onSave)
        Panel {
            Text("Navigation display", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Planning speed · ${settings.plannedSpeedKmh.roundToInt()} km/h")
            Slider(value = settings.plannedSpeedKmh, onValueChange = { onSave(settings.copy(plannedSpeedKmh = it)) }, valueRange = 5f..130f)
            Text("Pod arrival and time estimates use straight-line route distance and this speed.", style = MaterialTheme.typography.bodySmall)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Speak waypoint notes", Modifier.weight(1f))
                Switch(settings.voiceGuidance, { onSave(settings.copy(voiceGuidance = it)) })
            }
        }
        Panel {
            Text("Maps navigation", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Forward supported Maps / Waze turns", Modifier.weight(1f))
                Switch(checked = settings.externalNavigation, onCheckedChange = { onSave(settings.copy(externalNavigation = it)) })
            }
            Text("Requires notification access. Only recognized English turn instructions are forwarded.",
                style = MaterialTheme.typography.bodySmall)
            val context = LocalContext.current
            OutlinedButton(onClick = {
                try { context.startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) } catch (_: Exception) {}
            }) { Text("Notification access") }
        }
        Panel {
            Text("Odometer calibration", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("Set the app distance to the bike's current odometer in kilometres.")
            OutlinedTextField(calibration, { calibration = it }, label = { Text("Odometer (km)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            val km = calibration.toDoubleOrNull()
            Button(onClick = { if (km != null) onCalibrate(km) },
                enabled = !rideActive && km != null && km.isFinite() && km >= 0 && km <= 1000000) { Text("Save reading") }
            if (rideActive) Text("End the ride before calibrating.", style = MaterialTheme.typography.bodySmall)
        }
        Panel {
            Text("Fuel tank", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(tank, { tank = it }, label = { Text("Capacity (L)") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            val amount = tank.toFloatOrNull()
            Button(onClick = { if (amount != null) onSave(settings.copy(tankLiters = amount, fuelLiters = settings.fuelLiters.coerceAtMost(amount))) },
                enabled = amount != null && amount in 1f..100f) { Text("Save tank capacity") }
        }
        Text("RETripperPod · local rider companion", color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
