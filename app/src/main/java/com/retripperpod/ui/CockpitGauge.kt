package com.retripperpod.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.retripperpod.ui.theme.CockpitStyles
import kotlin.math.*

/** Original instrument graphics for each cockpit style. */
@Composable
internal fun CockpitGauge(theme: String, speed: Float?, mph: Boolean) {
    val palette = CockpitStyles.palette(theme)
    Canvas(Modifier.fillMaxSize().padding(8.dp)) {
        val c = center
        val radius = size.minDimension / 2 - 5.dp.toPx()
        val fraction = ((speed ?: 0f) / if (mph) 100f else 160f).coerceIn(0f, 1f)
        val arcSize = Size(radius * 2, radius * 2)
        val top = Offset(c.x - radius, c.y - radius)
        when (theme) {
            "Iron Man" -> {
                drawArc(Color(0xFF743535), 140f, 260f, false, top, arcSize, style = Stroke(8.dp.toPx()))
                drawArc(palette.accent, 140f, 260f * fraction, false, top, arcSize, style = Stroke(8.dp.toPx()))
                for (i in 0..35) {
                    val a = Math.toRadians(140.0 + i * 260.0 / 35)
                    val v = Offset(cos(a).toFloat(), sin(a).toFloat())
                    drawLine(palette.secondary, c + v * (radius - 16.dp.toPx()),
                        c + v * (radius - 11.dp.toPx()), 1.5.dp.toPx())
                }
            }
            "Batman" -> {
                val corners = listOf(Offset(.08f, .32f), Offset(.25f, .08f), Offset(.75f, .08f),
                    Offset(.92f, .32f), Offset(.92f, .72f), Offset(.72f, .92f), Offset(.28f, .92f), Offset(.08f, .72f))
                val path = Path().apply {
                    corners.forEachIndexed { i, p ->
                        if (i == 0) moveTo(p.x * size.width, p.y * size.height)
                        else lineTo(p.x * size.width, p.y * size.height)
                    }
                    close()
                }
                drawPath(path, Color(0xFF525762), style = Stroke(4.dp.toPx()))
                val length = (size.width * .5f) * fraction
                drawLine(palette.accent, Offset(c.x - length / 2, size.height * .82f),
                    Offset(c.x + length / 2, size.height * .82f), 4.dp.toPx())
            }
            "Optimus" -> {
                drawArc(Color(0xFF39547C), 140f, 260f, false, top, arcSize, style = Stroke(7.dp.toPx()))
                drawArc(palette.accent, 140f, 260f * fraction, false, top, arcSize, style = Stroke(7.dp.toPx()))
                for (side in listOf(-1, 1)) for (i in 0..2) {
                    val x = c.x + side * radius * .72f
                    val y = c.y - radius * .28f + i * 8.dp.toPx()
                    drawLine(palette.secondary, Offset(x - 4.dp.toPx(), y + 3.dp.toPx()),
                        Offset(x + 4.dp.toPx(), y - 3.dp.toPx()), 2.dp.toPx())
                }
            }
            else -> {
                drawArc(Color(0xFF383D45), 140f, 260f, false, top, arcSize,
                    style = Stroke(9.dp.toPx(), cap = StrokeCap.Round))
                drawArc(palette.accent, 140f, 260f * fraction, false, top, arcSize,
                    style = Stroke(9.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}
