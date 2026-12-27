package com.retripperpod.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.retripperpod.util.CompassTracker
import kotlinx.coroutines.delay
import kotlin.math.*

/** Subscribe only while the screen is started. */
@Composable
internal fun screenStarted(): Boolean {
    val owner = LocalLifecycleOwner.current
    var started by remember(owner) { mutableStateOf(owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) }
    DisposableEffect(owner) {
        val observer = LifecycleEventObserver { _, _ ->
            started = owner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
    return started
}

@Composable
internal fun CompassWidget() {
    val context = LocalContext.current
    val compass = remember(context) { CompassTracker.get(context) }
    val started = screenStarted()
    DisposableEffect(compass, started) {
        if (started) compass.acquire()
        onDispose { if (started) compass.release() }
    }
    val heading by compass.heading.collectAsState()
    Panel {
        Text("Compass", style = MaterialTheme.typography.titleLarge)
        val degrees = heading
        if (!compass.available) Text("This phone has no supported compass sensor.")
        else if (degrees == null) Text("Waiting for compass sensor…")
        else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Canvas(Modifier.size(96.dp)) {
                    val c = center
                    val r = size.minDimension * .45f
                    drawCircle(Color(0xFF626975), r, c, style = Stroke(2.dp.toPx()))
                    for (i in 0 until 12) {
                        val a = Math.toRadians((i * 30 - degrees - 90).toDouble())
                        val x = cos(a).toFloat()
                        val y = sin(a).toFloat()
                        drawLine(if (i == 0) Color(0xFFFF5656) else Color.Gray,
                            Offset(c.x + x * r * .82f, c.y + y * r * .82f),
                            Offset(c.x + x * r, c.y + y * r), 2.dp.toPx())
                    }
                    val needle = Path().apply {
                        moveTo(c.x, c.y - r * .65f)
                        lineTo(c.x - r * .18f, c.y + r * .2f)
                        lineTo(c.x + r * .18f, c.y + r * .2f)
                        close()
                    }
                    drawPath(needle, Color(0xFFFF5656))
                }
                Text("${CompassTracker.direction(degrees)}  ·  ${degrees.roundToInt() % 360}°",
                    style = MaterialTheme.typography.headlineSmall)
            }
            Text("Magnetic heading · keep the phone away from metal and magnets.",
                style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Low-rate decorative scene, paused when the dashboard is off screen. */
@Composable
internal fun DashboardScene(style: String, speedKmh: Float?) {
    val started = screenStarted()
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(started, speedKmh) {
        if (started) while (true) {
            delay(100)
            tick = (tick + if ((speedKmh ?: 0f) > 3f) 4 else 1) % 1000
        }
    }
    val accent = when (style) {
        "Ocean" -> Color(0xFF37B9DE)
        "Midnight" -> Color(0xFF9C84EF)
        "Iron Man" -> Color(0xFFFFBE55)
        "Batman" -> Color(0xFFFFCE45)
        "Optimus" -> Color(0xFF75ADFF)
        else -> Color(0xFFFF5E48)
    }
    Canvas(Modifier.fillMaxSize().padding(14.dp)) {
        val horizon = size.height * .57f
        val phase = tick / 1000f
        val faint = accent.copy(alpha = .22f)
        when (style) {
            "Iron Man" -> {
                for (i in 0 until 3) {
                    val r = size.minDimension * (.22f + i * .07f)
                    drawCircle(Color(0xFF62DDF5).copy(alpha = .10f), r, center, style = Stroke(1.dp.toPx()))
                }
            }
            "Batman" -> {
                val skyline = Path().apply {
                    moveTo(0f, horizon)
                    for (i in 0 until 10) {
                        val x = size.width * i / 10
                        val h = horizon - (i * 7 % 5 + 1) * size.height * .035f
                        lineTo(x, h); lineTo(x + size.width / 10, h)
                    }
                    lineTo(size.width, horizon)
                }
                drawPath(skyline, faint, style = Stroke(1.5.dp.toPx()))
            }
            "Optimus" -> {
                for (i in 0 until 5) {
                    val x = ((i / 5f + phase) % 1f) * size.width
                    drawLine(Color(0xFFFF5555).copy(alpha = .20f),
                        Offset(x, 0f), Offset(x - size.width * .2f, horizon), 2.dp.toPx())
                }
            }
        }
        for (i in -5..5) {
            drawLine(faint, Offset(size.width / 2, horizon),
                Offset(size.width / 2 + i * size.width * .21f, size.height), 1.dp.toPx())
        }
        for (i in 0 until 7) {
            val p = ((i / 7f + phase) % 1f)
            val y = horizon + p * p * (size.height - horizon)
            drawLine(faint, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
        }
        for (i in 0 until 12) {
            val x = ((i * 73 + 19) % 100) / 100f * size.width
            val y = ((i * 37 + 13) % 52) / 100f * size.height
            drawCircle(accent.copy(alpha = .12f + .12f * sin((phase + i) * 6.28f).toFloat()),
                1.2.dp.toPx(), Offset(x, y))
        }
    }
}

@Composable
internal fun RideStatsWidget(started: Long, maxSpeed: Float?, mph: Boolean) {
    val visible = screenStarted()
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(started, visible) {
        if (visible && started > 0) while (true) {
            now = SystemClock.elapsedRealtime()
            delay(1000)
        }
    }
    val seconds = ((now - started) / 1000).coerceAtLeast(0)
    val time = "%02d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
    val speed = maxSpeed?.let { (if (mph) it * .621371f else it).roundToInt().toString() } ?: "—"
    Text("Ride time · $time     Max GPS speed · $speed ${if (mph) "mph" else "km/h"}",
        style = MaterialTheme.typography.bodyMedium)
}
