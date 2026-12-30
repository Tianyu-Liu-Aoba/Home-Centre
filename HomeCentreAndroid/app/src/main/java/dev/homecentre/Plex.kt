package dev.homecentre

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.layout.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

private val ibmSans = FontFamily(
    Font(R.font.plex_sans_regular, FontWeight.Normal),
    Font(R.font.plex_sans_medium, FontWeight.Medium),
    Font(R.font.plex_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plex_sans_bold, FontWeight.Bold),
)

private val ibmSerif = FontFamily(
    Font(R.font.plex_serif_regular, FontWeight.Normal),
    Font(R.font.plex_serif_medium, FontWeight.Medium),
    Font(R.font.plex_serif_semibold, FontWeight.SemiBold),
    Font(R.font.plex_serif_bold, FontWeight.Bold),
)

private val defaults = Typography()
private val options = linkedMapOf(
    "IBM Plex Sans" to ibmSans, "IBM Plex Serif" to ibmSerif, "System sans" to FontFamily.SansSerif,
    "System serif" to FontFamily.Serif, "Monospace" to FontFamily.Monospace, "Cursive" to FontFamily.Cursive
)
private val localType = staticCompositionLocalOf { TypeChoice() }
val headingFamily @Composable get() = localType.current.headingFont
@Composable fun FontWeight.adjusted() = FontWeight((weight + localType.current.weight - 400).coerceIn(100,900))
val numberFont @Composable get() = localType.current.numberFont

data class TypeChoice(
    val body: String = "IBM Plex Sans", val heading: String = "IBM Plex Serif",
    val numbers: String = "IBM Plex Sans", val weight: Int = 400, val scale: Int = 100
) {
    val bodyFont = options.getValue(body)
    val headingFont = options.getValue(heading)
    val numberFont = options.getValue(numbers)
    private fun TextStyle.adjust(family: FontFamily): TextStyle = copy(fontFamily = family,
        fontWeight = FontWeight(((fontWeight?.weight ?: 400) + weight - 400).coerceIn(100,900)))
    val typography = Typography(
        displayLarge = defaults.displayLarge.adjust(headingFont),
        displayMedium = defaults.displayMedium.adjust(headingFont),
        displaySmall = defaults.displaySmall.adjust(headingFont),
        headlineLarge = defaults.headlineLarge.adjust(headingFont),
        headlineMedium = defaults.headlineMedium.adjust(headingFont),
        headlineSmall = defaults.headlineSmall.adjust(headingFont),
        titleLarge = defaults.titleLarge.adjust(headingFont),
        titleMedium = defaults.titleMedium.adjust(bodyFont),
        titleSmall = defaults.titleSmall.adjust(bodyFont),
        bodyLarge = defaults.bodyLarge.adjust(bodyFont),
        bodyMedium = defaults.bodyMedium.adjust(bodyFont),
        bodySmall = defaults.bodySmall.adjust(bodyFont),
        labelLarge = defaults.labelLarge.adjust(bodyFont),
        labelMedium = defaults.labelMedium.adjust(bodyFont),
        labelSmall = defaults.labelSmall.adjust(bodyFont),
    )
}

fun Household.typeSettings(member: Member): TypeChoice {
    val fields = value(member, "fonts").split('|')
    return runCatching {
        TypeChoice(fields[0], fields[1], fields[2], fields[3].toInt().coerceIn(100,900), fields[4].toInt().coerceIn(75,150))
    }.getOrDefault(TypeChoice())
}

@Composable fun TypeScope(type: TypeChoice, content: @Composable () -> Unit) {
    val base = LocalDensity.current
    CompositionLocalProvider(localType provides type,
        LocalDensity provides Density(base.density, base.fontScale * type.scale / 100f), content = content)
}

@Composable private fun FamilyPicker(label: String, selected: String, pick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton({ open = true }, Modifier.fillMaxWidth()) {
            Text(label, Modifier.weight(1f))
            Text(selected, fontFamily = options[selected])
        }
        DropdownMenu(open, { open = false }) {
            options.forEach { (name, family) ->
                DropdownMenuItem({ Text(name, fontFamily = family) }, { open = false; pick(name) })
            }
        }
    }
}

@Composable fun TypeSettings() {
    val h = hub
    val type = h.fonts
    fun save(next: TypeChoice) {
        h.fonts = next
        h.storage.value(h.member, "fonts", listOf(next.body,next.heading,next.numbers,next.weight,next.scale).joinToString("|"))
    }
    Tile(color = colors.secondaryContainer) {
        Text("Morning at home", style = MaterialTheme.typography.headlineMedium)
        Text("Aa Bb Cc  ·  The kitchen is ready.")
        Text("08:45:30", fontFamily = numberFont, fontSize = 24.sp, fontWeight = FontWeight(type.weight))
    }
    FamilyPicker("Interface", type.body) { save(type.copy(body = it)) }
    FamilyPicker("Headings", type.heading) { save(type.copy(heading = it)) }
    FamilyPicker("Clock & timers", type.numbers) { save(type.copy(numbers = it)) }
    Text("Weight  ·  ${type.weight}")
    Slider(type.weight.toFloat(), { save(type.copy(weight = kotlin.math.round(it / 100f).toInt()*100)) }, valueRange = 100f..900f, steps = 7)
    Text("Scale  ·  ${type.scale}%")
    Slider(type.scale.toFloat(), { save(type.copy(scale = kotlin.math.round(it / 5f).toInt()*5)) }, valueRange = 75f..150f, steps = 14)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ h.sheet = null }) { Text("Done") }
        TextButton({ save(type.copy(heading = type.body, numbers = type.body)) }) { Text("Use interface font everywhere") }
        TextButton({ save(TypeChoice()) }) { Text("Reset fonts") }
    }
}
