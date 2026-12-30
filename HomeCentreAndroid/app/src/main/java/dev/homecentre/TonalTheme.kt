@file:Suppress("RestrictedApi")
package dev.homecentre

import androidx.compose.material3.*
import androidx.compose.ui.graphics.*
import com.google.android.material.color.utilities.*

internal enum class PaletteStyle(val title: String) {
    TONAL("Tonal spot"), VIBRANT("Vibrant"), CONTENT("Content"), EXPRESSIVE("Expressive"),
    FIDELITY("Fidelity"), FRUIT("Fruit salad"), MONO("Monochrome"), NEUTRAL("Neutral"),
    RAINBOW("Rainbow"), SMART("Smart")
}

internal fun readScheme(name: String) = PaletteStyle.entries.find { it.name == name } ?: PaletteStyle.TONAL

internal fun tonal(seed: Color, style: PaletteStyle, dark: Boolean): DynamicScheme {
    val source = Hct.fromInt(seed.toArgb())
    return when (style) {
        PaletteStyle.TONAL -> SchemeTonalSpot(source,dark,0.0)
        PaletteStyle.VIBRANT -> SchemeVibrant(source,dark,0.0)
        PaletteStyle.CONTENT -> SchemeContent(source,dark,0.0)
        PaletteStyle.EXPRESSIVE -> SchemeExpressive(source,dark,0.0)
        PaletteStyle.FIDELITY -> SchemeFidelity(source,dark,0.0)
        PaletteStyle.FRUIT -> SchemeFruitSalad(source,dark,0.0)
        PaletteStyle.MONO -> SchemeMonochrome(source,dark,0.0)
        PaletteStyle.NEUTRAL -> SchemeNeutral(source,dark,0.0)
        PaletteStyle.RAINBOW -> SchemeRainbow(source,dark,0.0)
        PaletteStyle.SMART -> when {
            source.chroma < 10 -> SchemeNeutral(source,dark,0.0)
            source.chroma > 48 -> SchemeFidelity(source,dark,0.0)
            else -> SchemeTonalSpot(source,dark,0.0)
        }
    }
}

internal fun accents(seed: Color, style: PaletteStyle = PaletteStyle.TONAL) =
    tonal(seed, style, true).run {
        Accents(Color(primaryPalette.tone(83)), Color(tertiaryPalette.tone(82)),
            Color(secondaryPalette.tone(86)), Color(primaryPalette.tone(21)),
            Color(secondaryPalette.tone(11)), Color(primaryPalette.tone(35)),
            Color(secondaryPalette.tone(12)), Color(secondaryPalette.tone(96)))
    }

internal fun DynamicScheme.material(): ColorScheme {
    fun TonalPalette.at(light: Int, dark: Int) = Color(tone(if (isDark) dark else light))
    val p = primaryPalette
    val s = secondaryPalette
    val t = tertiaryPalette
    val n = neutralPalette
    val v = neutralVariantPalette
    val base = if (isDark) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = p.at(40,80), onPrimary = p.at(100,20), primaryContainer = p.at(90,30),
        onPrimaryContainer = p.at(10,90), inversePrimary = p.at(80,40),
        secondary = s.at(40,80), onSecondary = s.at(100,20), secondaryContainer = s.at(90,30),
        onSecondaryContainer = s.at(10,90), tertiary = t.at(40,80), onTertiary = t.at(100,20),
        tertiaryContainer = t.at(90,30), onTertiaryContainer = t.at(10,90),
        primaryFixed = p.at(90,90), primaryFixedDim = p.at(80,80), onPrimaryFixed = p.at(10,10),
        onPrimaryFixedVariant = p.at(30,30), secondaryFixed = s.at(90,90), secondaryFixedDim = s.at(80,80),
        onSecondaryFixed = s.at(10,10), onSecondaryFixedVariant = s.at(30,30),
        tertiaryFixed = t.at(90,90), tertiaryFixedDim = t.at(80,80), onTertiaryFixed = t.at(10,10),
        onTertiaryFixedVariant = t.at(30,30),
        background = n.at(98,6), onBackground = n.at(10,90), surface = n.at(98,6),
        onSurface = n.at(10,90), surfaceVariant = v.at(90,30), onSurfaceVariant = v.at(30,80),
        inverseSurface = n.at(20,90), inverseOnSurface = n.at(95,20), surfaceTint = p.at(40,80),
        outline = v.at(50,60), outlineVariant = v.at(80,30), scrim = n.at(0,0),
        surfaceDim = n.at(87,6), surfaceBright = n.at(98,24), surfaceContainerLowest = n.at(100,4),
        surfaceContainerLow = n.at(96,10), surfaceContainer = n.at(94,12),
        surfaceContainerHigh = n.at(92,17), surfaceContainerHighest = n.at(90,22)
    )
}
