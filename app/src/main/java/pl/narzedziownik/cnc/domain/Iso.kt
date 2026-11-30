package pl.narzedziownik.cnc.domain

import java.util.Locale

/** Liczba po polsku: przecinek dziesiętny, bez zbędnych zer. */
fun Double.pl(decimals: Int = 2): String {
    val s = String.format(Locale.US, "%.${decimals}f", this)
    return (if ('.' in s) s.trimEnd('0').trimEnd('.') else s).replace('.', ',')
}

/** Czyta liczbę wpisaną z kropką albo przecinkiem; tylko skończone wartości dodatnie. */
fun parsePositive(text: String): Double? =
    text.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it.isFinite() }

/**
 * Kształt płytki (1. litera wg ISO 1832).
 * [angles] to kąty wewnętrzne kolejnych naroży wielokąta opisanego na okręgu.
 */
enum class Shape(
    val code: Char,
    val title: String,
    val angles: List<Double>,
    val corners: Int,
    val use: String,
) {
    C('C', "Romb 80°", listOf(80.0, 100.0, 80.0, 100.0), 2, "Uniwersalna: toczenie wzdłużne i planowanie jednym nożem (95°)."),
    D('D', "Romb 55°", listOf(55.0, 125.0, 55.0, 125.0), 2, "Kopiowanie, stożki i płytsze podcięcia."),
    V('V', "Romb 35°", listOf(35.0, 145.0, 35.0, 145.0), 2, "Głębokie profile i podcięcia; ostrze najsłabsze z rombów."),
    W('W', "Trygon 80°", listOf(80.0, 160.0, 80.0, 160.0, 80.0, 160.0), 3, "Jak C (80°), ale więcej ostrzy; krótsza krawędź skrawająca."),
    T('T', "Trójkąt 60°", listOf(60.0, 60.0, 60.0), 3, "Toczenie z kątem 90°/93°, trzy ostrza na stronę."),
    S('S', "Kwadrat 90°", List(4) { 90.0 }, 4, "Mocne naroże: zgrubna obróbka, fazy, planowanie."),
    R('R', "Okrągła", emptyList(), 1, "Najmocniejsze ostrze, promienie i ciężka obróbka; duże siły promieniowe."),
    E('E', "Romb 75°", listOf(75.0, 105.0, 75.0, 105.0), 2, "Rzadziej spotykana."),
    M('M', "Romb 86°", listOf(86.0, 94.0, 86.0, 94.0), 2, "Rzadziej spotykana."),
    F('F', "Romb 50°", listOf(50.0, 130.0, 50.0, 130.0), 2, "Rzadziej spotykana."),
    H('H', "Sześciokąt 120°", List(6) { 120.0 }, 6, "Głównie frezowanie."),
    O('O', "Ośmiokąt 135°", List(8) { 135.0 }, 8, "Głównie frezowanie."),
    P('P', "Pięciokąt 108°", List(5) { 108.0 }, 5, "Rzadziej spotykana.");

    companion object {
        fun of(code: Char) = entries.firstOrNull { it.code == code }
    }
}

/** Kąt przyłożenia (2. litera). null oznacza wykonanie specjalne. */
val CLEARANCE: Map<Char, Int?> = mapOf(
    'N' to 0, 'A' to 3, 'B' to 5, 'C' to 7, 'P' to 11, 'D' to 15, 'E' to 20, 'F' to 25, 'G' to 30, 'O' to null,
)

fun clearanceText(code: Char): String = when (val a = CLEARANCE[code]) {
    null -> "specjalny"
    0 -> "0° (płytka negatywowa)"
    else -> "$a° (płytka pozytywowa)"
}

/** Tolerancja wykonania (3. litera). */
val TOLERANCE: Map<Char, String> = "AFCHEGJKLMNU".associateWith {
    when (it) {
        'G' -> "G: dokładna, często szlifowana"
        'M' -> "M: średnia, najczęściej spotykana"
        'U' -> "U: zgrubniejsza"
        else -> "$it: klasa tolerancji wg ISO 1832"
    }
}

enum class Hole { NONE, CYLINDRICAL, COUNTERSUNK, SPECIAL }

data class Fixing(val hole: Hole, val breakerFaces: Int?, val text: String)

/** Mocowanie i łamacz wióra (4. litera). */
val FIXING: Map<Char, Fixing> = buildMap {
    fun add(c: Char, hole: Hole, faces: Int?) {
        val holeText = when (hole) {
            Hole.NONE -> "bez otworu"
            Hole.CYLINDRICAL -> "otwór walcowy"
            Hole.COUNTERSUNK -> "otwór ze stożkowym pogłębieniem (na śrubę)"
            Hole.SPECIAL -> "wykonanie specjalne"
        }
        val breaker = when (faces) {
            0 -> ", bez łamacza wióra"
            1 -> ", łamacz po jednej stronie"
            2 -> ", łamacz po obu stronach"
            else -> ""
        }
        put(c, Fixing(hole, faces, holeText + breaker))
    }
    add('N', Hole.NONE, 0); add('R', Hole.NONE, 1); add('F', Hole.NONE, 2)
    add('A', Hole.CYLINDRICAL, 0); add('M', Hole.CYLINDRICAL, 1); add('G', Hole.CYLINDRICAL, 2)
    add('W', Hole.COUNTERSUNK, 0); add('T', Hole.COUNTERSUNK, 1)
    add('Q', Hole.COUNTERSUNK, 0); add('U', Hole.COUNTERSUNK, 2)
    add('B', Hole.COUNTERSUNK, 0); add('H', Hole.COUNTERSUNK, 1)
    add('C', Hole.COUNTERSUNK, 0); add('J', Hole.COUNTERSUNK, 2)
    add('X', Hole.SPECIAL, null)
}

/** Kod rozmiaru -> (okrąg wpisany mm, długość krawędzi mm). */
val SIZES: Map<Shape, Map<String, Pair<Double, Double>>> = mapOf(
    Shape.C to mapOf("06" to (6.35 to 6.45), "09" to (9.525 to 9.7), "12" to (12.7 to 12.9), "16" to (15.875 to 16.1), "19" to (19.05 to 19.3), "25" to (25.4 to 25.8)),
    Shape.D to mapOf("07" to (6.35 to 7.75), "11" to (9.525 to 11.6), "15" to (12.7 to 15.5)),
    Shape.S to mapOf("06" to (6.35 to 6.35), "09" to (9.525 to 9.525), "12" to (12.7 to 12.7), "15" to (15.875 to 15.875), "19" to (19.05 to 19.05), "25" to (25.4 to 25.4)),
    Shape.T to mapOf("06" to (3.97 to 6.9), "08" to (4.76 to 8.2), "09" to (5.56 to 9.6), "11" to (6.35 to 11.0), "16" to (9.525 to 16.5), "22" to (12.7 to 22.0), "27" to (15.875 to 27.5), "33" to (19.05 to 33.0)),
    Shape.V to mapOf("11" to (6.35 to 11.1), "16" to (9.525 to 16.6), "22" to (12.7 to 22.1)),
    Shape.W to mapOf("04" to (6.35 to 4.3), "06" to (9.525 to 6.5), "08" to (12.7 to 8.7)),
)

val THICKNESS: Map<String, Double> = mapOf(
    "01" to 1.59, "T1" to 1.98, "02" to 2.38, "03" to 3.18, "T3" to 3.97,
    "04" to 4.76, "05" to 5.56, "06" to 6.35, "07" to 7.94, "09" to 9.52,
)

val RADII: Map<String, Double> = mapOf(
    "005" to 0.05, "00" to 0.0, "01" to 0.1, "02" to 0.2, "04" to 0.4, "08" to 0.8,
    "12" to 1.2, "16" to 1.6, "20" to 2.0, "24" to 2.4, "32" to 3.2,
)
