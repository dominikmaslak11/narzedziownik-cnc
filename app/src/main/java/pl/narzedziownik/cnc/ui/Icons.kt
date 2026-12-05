package pl.narzedziownik.cnc.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Własne ikonki kreskowe 24×24; kolor nadaje miejsce użycia. */
object AppIcons {
    private fun icon(name: String, path: String) = ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
        addPathNodes(path), stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f,
        strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()

    private fun circle(x: Float, y: Float, r: Float) = "M${x - r},${y}a$r,$r 0 1,0 ${2 * r},0a$r,$r 0 1,0 ${-2 * r},0Z"

    private val assistant = icon("asystent", "M4,4H20V16H11L6,20.5V16H4Z M8,10h0.1 M12,10h0.1 M16,10h0.1")
    private val wizard = icon("kreator", "M4,20L15,9 M13,7L17,11 M18,2V6 M16,4H20 M21,12V15 M19.5,13.5H22.5 M8,3V6 M6.5,4.5H9.5")
    private val drill = icon("wiertlo", "M9,2H15V8H9Z M9,8V18L12,22L15,18V8 M9,13L15,10 M9,17.5L15,14.5")
    private val parting = icon("odcinanie", "M10,2V14H14V2 M3,9H7.5V17H16.5V9H21V21H3Z")
    private val bore = icon("rowek-w-otworze", "M3,4H21V20H3Z M3,9H9V7H15V9H21 M3,15H9V17H15V15H21")
    private val gauge = icon("obroty", "M3.5,18A9,9 0 1,1 20.5,18 M12,15L16.5,9.5 M8,20H16")
    private val screw = icon("sruba", "M6,3H18L16.5,8H7.5Z M10,3V5H14V3 M10,8V19L12,22L14,19V8 M9,12.5L15,11 M9,16.5L15,15")
    private val bars = icon("materialy", circle(7.5f, 16f, 4.5f) + circle(16.5f, 16f, 4.5f) + circle(12f, 7.5f, 4.5f))
    private val book = icon(
        "katalog", "M12,6C10,4.5 7,4 3,4.5V19C7,18.5 10,19 12,20.5C14,19 17,18.5 21,19V4.5C17,4 14,4.5 12,6Z M12,6V20.5",
    )
    private val scanner = icon("skaner", "M3,8V4H7 M17,4H21V8 M21,16V20H17 M7,20H3V16 M8,8V16 M11,8V16 M13,8V16 M16,8V16")
    private val saved = icon("zapamietane", "M6,3H18V21L12,16.5L6,21Z M9,8H15 M9,11.5H15")
    private val decoder = icon("dekoder", circle(10f, 10f, 6.5f) + "M14.8,14.8L21,21 M7.5,10H12.5 M10,7.5V12.5")
    private val insert = icon("plytki", "M12,2L20,12L12,22L4,12Z" + circle(12f, 12f, 2.5f))
    private val calculator = icon(
        "kalkulator", "M5,2.5H19V21.5H5Z M8,5.5H16V9H8Z M8.5,13h0.1 M12,13h0.1 M15.5,13h0.1 M8.5,17.5h0.1 M12,17.5h0.1 M15.5,17.5h0.1",
    )
    val settings = icon("ustawienia", "M3,7H21 M3,17H21 M9,4V10 M15,14V20")
    val home = icon("start", "M3,11L12,3L21,11 M5.5,9V21H18.5V9 M10,21V14H14V21")

    /** Uchwyt tokarski, wałek i nóż. */
    val turning = icon("toczenie", "M2.5,3H8V19H2.5Z M8,7H21V13H8 M13,22L15,15L19,22Z")
    val drilling = icon("wiercenie", "M9,2V11L12,14L15,11V2 M9,7L15,4.5 M3,15H9L12,18L15,15H21V22H3Z")
    val grooves = icon("rowki", "M3,6H6.5V13H10V6H14V13H17.5V6H21V19H3Z")
    /** Ekierka. */
    val measuring = icon("obliczenia", "M4,3V21H22Z M8,13V17H12Z")
    /** Frez palcowy: chwyt i pióra. */
    val milling = icon("frezowanie", "M9,2H15V9H9Z M9,9H15V20L12,22.5L9,20Z M9,12L15,10 M9,16L15,14")
    val boxes = icon("pudelka", "M3,8L12,3.5L21,8V17L12,21.5L3,17Z M3,8L12,12.5L21,8 M12,12.5V21.5 M7.5,5.8L16.5,10.3")

    fun of(screen: Screen): ImageVector = when (screen) {
        Screen.HOME -> home
        Screen.SETTINGS -> settings
        Screen.ASSISTANT -> assistant
        Screen.WIZARD -> wizard
        Screen.DRILLS -> drill
        Screen.GROOVING -> parting
        Screen.HORN -> bore
        Screen.HSS -> gauge
        Screen.PARTS -> screw
        Screen.MATERIALS -> bars
        Screen.CATALOG -> book
        Screen.SCANNER -> scanner
        Screen.CODES -> saved
        Screen.DECODER -> decoder
        Screen.SHAPES -> insert
        Screen.CALCULATORS -> calculator
        Screen.MILLING -> milling
        else -> home
    }
}
