package app.htp1.controller.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** "Cinema Native" design tokens. Dark-first; the single amber accent marks
 * selected/active/primary only. */
object Theme {
    val bg = Color(0xFF0D0D10)
    val surface1 = Color(0xFF17171B)
    val surface2 = Color(0xFF1E1E23)
    val surface3 = Color(0xFF26262C)
    val surfaceInset = Color(0xFF101013)

    val textHi = Color(0xFFF2EFE9)
    val textMid = Color(0xFFA29C8F)
    val textLow = Color(0xFF8A857A)
    val textDisabled = Color(0xFF57554F)
    val textControl = Color(0xFFE5E1D8)

    val accent = Color(0xFFE0A458)
    val accentText = Color(0xFFF0C684)
    val onAccent = Color(0xFF141310)
    val selectedFill = Color(0xFF33322E)

    val readout = Color(0xFFF7E9CF)

    val warnSurface = Color(0xFF1D1712)
    val warnBorder = Color(0xFF4A3517)
    val warnText = Color(0xFFD9A556)

    /** Fault states only (Dirac engine error). */
    val errorText = Color(0xFFE0685C)

    /** Status dots only (engaged/healthy); never text or fills. */
    val okDot = Color(0xFF64B27E)

    val accentFill = Brush.verticalGradient(
        listOf(Color(0xFFEAB271), Color(0xFFDD9E4E))
    )

    val radiusCard = 14.dp
    val radiusCardLg = 16.dp
    val radiusTile = 11.dp
    val pageGutter = 16.dp
    val cardPadding = 14.dp
    val gridGap = 8.dp
    val hitTargetMin = 48.dp
    val stepperPrimary = 54.dp

    /** Tabular numerals for every numeric readout: columns never jitter. */
    fun numeric(size: Int, weight: FontWeight = FontWeight.Medium) = TextStyle(
        fontSize = size.sp, fontWeight = weight, fontFeatureSettings = "tnum",
    )

    val title = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    val rowTitle = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
    val control = TextStyle(fontSize = 16.sp)
    val label = TextStyle(fontSize = 15.sp)
    val controlLabel = TextStyle(fontSize = 13.sp)
    val sectionLabel = TextStyle(
        fontSize = 11.sp, fontWeight = FontWeight.Normal, letterSpacing = 1.4.sp,
    )
}

private val cinemaNative: ColorScheme = darkColorScheme(
    primary = Theme.accent,
    onPrimary = Theme.onAccent,
    secondary = Theme.accentText,
    background = Theme.bg,
    onBackground = Theme.textHi,
    surface = Theme.surface1,
    onSurface = Theme.textHi,
    surfaceVariant = Theme.surface2,
    onSurfaceVariant = Theme.textMid,
    error = Theme.errorText,
    outline = Theme.textLow,
)

@Composable
fun Htp1Theme(content: @Composable () -> Unit) {
    // Dark-first by design regardless of system setting.
    MaterialTheme(colorScheme = cinemaNative, content = content)
}
