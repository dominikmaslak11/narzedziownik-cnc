package pl.narzedziownik.cnc.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import pl.narzedziownik.cnc.domain.CLEARANCE
import pl.narzedziownik.cnc.domain.FIXING
import pl.narzedziownik.cnc.domain.Geometry
import pl.narzedziownik.cnc.domain.Hole
import pl.narzedziownik.cnc.domain.Insert
import pl.narzedziownik.cnc.domain.Point
import pl.narzedziownik.cnc.domain.Shape
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.tan

private val Carbide = Color(0xFFFFC107)
private val Edge = Color(0xFFFFF3C4)
private val EdgeOnLight = Color(0xFF3D2E00)
private val Dark = Color(0xFF121416)
/** Wnętrze otworu na przekroju: ciemniejsze od węglika, żeby płytka nie wyglądała na dwie części. */
private val Bore = Color(0xFF6B5200)

/**
 * Widok z góry. Wszystkie płytki są rysowane z tym samym okręgiem wpisanym,
 * dzięki czemu można porównywać kształty. Promienie naroży są poglądowe.
 */
@Composable
fun ShapeDrawing(shape: Shape, modifier: Modifier = Modifier, hole: Hole = Hole.CYLINDRICAL, radiusMm: Double? = null) {
    // Na jasnym tle obrys musi być ciemny.
    val edge = if (LocalThemeMode.current == ThemeMode.LIGHT) EdgeOnLight else Edge
    Canvas(modifier.fillMaxWidth().aspectRatio(1f).semantics { contentDescription = "Płytka: ${shape.title}" }) {
        val center = Offset(size.width / 2, size.height / 2)
        val points = Geometry.outline(shape.angles)
        // Skala wspólna dla rombów 80° i pozostałych; bardzo ostre kształty są pomniejszane, by się zmieścić.
        val reach = points.maxOfOrNull { hypot(it.x, it.y) } ?: 1.0
        val scale = (size.minDimension / 2 * 0.96f) / maxOf(reach, 1.6).toFloat()
        if (shape == Shape.R) {
            drawCircle(Carbide, scale, center)
        } else {
            val rounding = (0.08 + (radiusMm ?: 0.8) * 0.09).toFloat() * scale
            val path = roundedPath(points, center, scale, rounding)
            drawPath(path, Carbide)
            drawPath(path, edge, style = Stroke(scale * 0.04f))
        }
        // Okrąg wpisany
        drawCircle(
            Dark.copy(alpha = 0.5f), scale * 0.98f, center,
            style = Stroke(scale * 0.025f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))),
        )
        if (hole == Hole.CYLINDRICAL || hole == Hole.COUNTERSUNK) {
            if (hole == Hole.COUNTERSUNK) drawCircle(Color(0xFFB58900), scale * 0.55f, center)
            drawCircle(Dark, scale * 0.38f, center)
        }
    }
}

private fun DrawScope.roundedPath(points: List<Point>, center: Offset, scale: Float, rounding: Float): Path {
    val p = points.map { center + Offset((it.x * scale).toFloat(), (it.y * scale).toFloat()) }
    fun towards(from: Offset, to: Offset): Offset {
        val d = to - from
        val length = d.getDistance()
        return from + d * (min(rounding, length / 3) / length)
    }
    return Path().apply {
        p.indices.forEach { i ->
            val corner = p[i]
            val a = towards(corner, p[(i + p.size - 1) % p.size])
            val b = towards(corner, p[(i + 1) % p.size])
            if (i == 0) moveTo(a.x, a.y) else lineTo(a.x, a.y)
            quadraticTo(corner.x, corner.y, b.x, b.y)
        }
        close()
    }
}

/** Przekrój z boku: pokazuje kąt przyłożenia, otwór i łamacz wióra. */
@Composable
fun SideDrawing(insert: Insert, modifier: Modifier = Modifier) {
    val angle = CLEARANCE[insert.clearance] ?: 0
    val fixing = FIXING.getValue(insert.fixing)
    Canvas(modifier.fillMaxWidth().aspectRatio(2.6f).semantics { contentDescription = "Przekrój płytki, kąt $angle stopni" }) {
        val w = size.width * 0.7f
        val h = size.height * 0.6f
        val left = (size.width - w) / 2
        val top = (size.height - h) / 2
        val slant = (h * tan(Math.toRadians(angle.toDouble()))).toFloat()
        drawPath(
            Path().apply {
                moveTo(left, top); lineTo(left + w, top)
                lineTo(left + w - slant, top + h); lineTo(left + slant, top + h); close()
            },
            Carbide,
        )
        // Rowki łamacza wióra
        val faces = fixing.breakerFaces ?: 0
        val groove = h * 0.12f
        listOf(top to groove, top + h - groove to groove).take(faces).forEach { (y, height) ->
            listOf(left + w * 0.08f + slant, left + w * 0.76f - slant).forEach { x ->
                drawRect(Dark, Offset(x, y), androidx.compose.ui.geometry.Size(w * 0.16f, height))
            }
        }
        val mid = size.width / 2
        val r = w * 0.07f
        if (fixing.hole == Hole.CYLINDRICAL) {
            drawRect(Bore, Offset(mid - r, top), androidx.compose.ui.geometry.Size(2 * r, h))
        } else if (fixing.hole == Hole.COUNTERSUNK) {
            drawPath(
                Path().apply {
                    moveTo(mid - r * 1.8f, top); lineTo(mid + r * 1.8f, top)
                    lineTo(mid + r, top + h * 0.4f); lineTo(mid + r, top + h)
                    lineTo(mid - r, top + h); lineTo(mid - r, top + h * 0.4f); close()
                },
                Bore,
            )
        }
    }
}
