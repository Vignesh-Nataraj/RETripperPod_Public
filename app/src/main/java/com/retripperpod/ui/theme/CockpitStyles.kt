package com.retripperpod.ui.theme

import androidx.compose.ui.graphics.Color

data class CockpitPalette(val accent: Color, val secondary: Color, val gauge: Color, val panel: Color)

object CockpitStyles {
    val names = listOf("Classic", "Iron Man", "Batman", "Optimus")
    fun palette(name: String): CockpitPalette = when (name) {
        "Iron Man" -> CockpitPalette(Color(0xFFFFBE55), Color(0xFF62DDF5), Color(0xFF30191B), Color(0xFF25191A))
        "Batman" -> CockpitPalette(Color(0xFFFFCE45), Color(0xFF9BA9BC), Color(0xFF15171D), Color(0xFF202329))
        "Optimus" -> CockpitPalette(Color(0xFF75ADFF), Color(0xFFFF5555), Color(0xFF15223C), Color(0xFF182238))
        else -> CockpitPalette(Color(0xFFFF5252), Color(0xFFFF6868), Color(0xFF181B20), Color(0xFF242424))
    }
}
