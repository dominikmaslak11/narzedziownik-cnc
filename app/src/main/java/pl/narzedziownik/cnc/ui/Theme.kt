package pl.narzedziownik.cnc.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class ThemeMode(val title: String) { DARK("Ciemny"), LIGHT("Jasny"), CONTRAST("Wysoki kontrast") }

val LocalThemeMode = staticCompositionLocalOf { ThemeMode.DARK }
val LocalThemeSwitch = staticCompositionLocalOf<(ThemeMode) -> Unit> { {} }

private val Amber = Color(0xFFFFC107)

private val DARK = darkColorScheme(
    primary = Amber,
    onPrimary = Color(0xFF1B1B1B),
    background = Color(0xFF121416),
    surface = Color(0xFF121416),
)

private val LIGHT = lightColorScheme(
    primary = Color(0xFF765600),
    onPrimary = Color.White,
    secondaryContainer = Color(0xFFFFE08A),
    onSecondaryContainer = Color(0xFF241A00),
    background = Color(0xFFFFFBF2),
    surface = Color(0xFFFFFBF2),
    surfaceContainer = Color(0xFFF3EEE2),
    surfaceContainerHigh = Color(0xFFEFE9DC),
    surfaceContainerHighest = Color(0xFFEAE4D6),
    onSurface = Color(0xFF1B1B16),
    onSurfaceVariant = Color(0xFF46443B),
)

/** Czarne tło, białe napisy i obrysy: na jasną halę, odblaski i słaby wzrok. */
private val CONTRAST = darkColorScheme(
    primary = Color(0xFFFFFF00),
    onPrimary = Color.Black,
    secondaryContainer = Color(0xFFFFFF00),
    onSecondaryContainer = Color.Black,
    background = Color.Black,
    surface = Color.Black,
    surfaceContainer = Color.Black,
    surfaceContainerHigh = Color.Black,
    surfaceContainerHighest = Color.Black,
    onBackground = Color.White,
    onSurface = Color.White,
    onSurfaceVariant = Color.White,
    outline = Color.White,
    outlineVariant = Color.White,
    errorContainer = Color(0xFF8B0000),
    onErrorContainer = Color.White,
)

@Composable
fun AppTheme(mode: ThemeMode, onSwitch: (ThemeMode) -> Unit, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalThemeMode provides mode, LocalThemeSwitch provides onSwitch) {
        MaterialTheme(
            colorScheme = when (mode) {
                ThemeMode.DARK -> DARK
                ThemeMode.LIGHT -> LIGHT
                ThemeMode.CONTRAST -> CONTRAST
            },
            content = content,
        )
    }
}

/** Obrys kart w trybie wysokiego kontrastu. */
@Composable
fun cardBorder(): BorderStroke? =
    if (LocalThemeMode.current == ThemeMode.CONTRAST) BorderStroke(2.dp, Color.White) else null

/** Ikona: księżyc, słońce albo koło w połowie wypełnione. */
@Composable
private fun ThemeIcon(mode: ThemeMode, modifier: Modifier = Modifier) {
    val color = LocalContentColor.current
    Canvas(modifier.size(24.dp)) {
        val r = size.minDimension / 2
        val c = Offset(size.width / 2, size.height / 2)
        when (mode) {
            ThemeMode.DARK -> {
                val full = Path().apply { addOval(androidx.compose.ui.geometry.Rect(c, r * 0.85f)) }
                val bite = Path().apply {
                    addOval(androidx.compose.ui.geometry.Rect(c + Offset(r * 0.5f, -r * 0.35f), r * 0.75f))
                }
                drawPath(Path.combine(PathOperation.Difference, full, bite), color)
            }
            ThemeMode.LIGHT -> {
                drawCircle(color, r * 0.4f, c)
                repeat(8) {
                    val a = it * PI.toFloat() / 4
                    val d = Offset(cos(a), sin(a))
                    drawLine(color, c + d * (r * 0.62f), c + d * (r * 0.95f), r * 0.16f, StrokeCap.Round)
                }
            }
            ThemeMode.CONTRAST -> {
                drawCircle(color, r * 0.85f, c, style = Stroke(r * 0.16f))
                drawArc(color, -90f, 180f, true, c - Offset(r * 0.85f, r * 0.85f), Size(r * 1.7f, r * 1.7f))
            }
        }
    }
}

@Composable
fun ThemeButton() {
    val mode = LocalThemeMode.current
    val switch = LocalThemeSwitch.current
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }, Modifier.semantics { contentDescription = "Zmień motyw" }) { ThemeIcon(mode) }
        DropdownMenu(open, { open = false }) {
            ThemeMode.entries.forEach {
                DropdownMenuItem(
                    text = { Text(if (it == mode) "${it.title}  ✓" else it.title) },
                    leadingIcon = { ThemeIcon(it) },
                    onClick = { switch(it); open = false },
                )
            }
        }
    }
}
