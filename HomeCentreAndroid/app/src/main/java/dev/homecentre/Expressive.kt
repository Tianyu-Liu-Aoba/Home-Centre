@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)
package dev.homecentre

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*

@Composable internal fun CentreTheme(scheme: ColorScheme, type: Typography, dark: Boolean = true, body: @Composable () -> Unit) {
    val tones = remember(scheme,dark) {
        if (!dark) scheme else scheme.copy(
            background = Color(0xff131315), surface = Color(0xff1a1a1e),
            surfaceContainerLowest = Color(0xff101012),
            surfaceContainerLow = lerp(Color(0xff222326),scheme.primary,.035f),
            surfaceContainer = lerp(Color(0xff262629),scheme.primary,.045f),
            surfaceContainerHigh = lerp(Color(0xff303033),scheme.primary,.05f),
            surfaceContainerHighest = lerp(Color(0xff38383c),scheme.primary,.065f))
    }
    MaterialExpressiveTheme(colorScheme = tones, typography = type,
        motionScheme = MotionScheme.expressive(),
        shapes = Shapes(extraSmall = RoundedCornerShape(10.dp),small = RoundedCornerShape(16.dp),
            medium = RoundedCornerShape(22.dp),large = RoundedCornerShape(30.dp),extraLarge = RoundedCornerShape(38.dp)),
        content = body)
}

@Composable internal fun Emblem(icon: ImageVector, diameter: Dp = 38.dp,
    fill: Color = colors.primaryContainer, foreground: Color = colors.onPrimaryContainer) {
    Box(Modifier.size(diameter), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) { flower(10,fill,.045f) }
        Icon(icon,null,Modifier.size(diameter * .52f),tint = foreground)
    }
}

@Composable internal fun PageHeading(label: String, icon: ImageVector) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Emblem(icon,48.dp,sky,ink)
        Text(label,fontFamily = headingFamily,fontWeight = FontWeight.SemiBold.adjusted(),fontSize = 32.sp,color = frost)
    }
}

@Composable internal fun SegmentRow(labels: List<String>, index: Int, choose: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()).background(ink.copy(.82f),CircleShape).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.forEachIndexed { i, label ->
            val active = index == i
            val fill by animateColorAsState(if (active) sky else Color.Transparent,label = "Selection")
            Box(Modifier.clip(CircleShape).background(fill).selectable(active,role = Role.Tab) { choose(i) }
                .heightIn(min = 48.dp).padding(horizontal = 20.dp),contentAlignment = Alignment.Center) {
                Text(label,color = if (active) ink else frost,style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}
