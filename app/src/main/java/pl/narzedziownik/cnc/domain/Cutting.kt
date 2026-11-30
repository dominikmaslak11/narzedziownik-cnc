package pl.narzedziownik.cnc.domain

import kotlin.math.PI
import kotlin.math.sqrt

object Calc {
    /** Obroty [obr/min] z prędkości skrawania [m/min] i średnicy [mm]. */
    fun rpm(vc: Double, diameter: Double) = 1000 * vc / (PI * diameter)
    fun cuttingSpeed(rpm: Double, diameter: Double) = PI * diameter * rpm / 1000
    /** Posuw minutowy [mm/min]. */
    fun feedPerMinute(feedPerRev: Double, rpm: Double) = feedPerRev * rpm
    /** Teoretyczne Ra [µm] z posuwu [mm/obr] i promienia naroża [mm]. */
    fun roughnessRa(feed: Double, radius: Double) = 1000 * feed * feed / (32 * radius)
    fun feedForRa(ra: Double, radius: Double) = sqrt(32 * radius * ra / 1000)
}

enum class Material(val code: String, val title: String) {
    P("P", "Stal"),
    M("M", "Nierdzewna"),
    K("K", "Żeliwo"),
    N("N", "Aluminium, miedź, mosiądz"),
    S("S", "Tytan, superstopy"),
    H("H", "Stal hartowana"),
    PLASTIC("TW", "Tworzywa sztuczne"),
}

enum class Stage(val title: String) { FINISH("Wykańczająca"), MEDIUM("Średnia"), ROUGH("Zgrubna") }

data class Range(val min: Double, val max: Double) {
    fun at(fraction: Double) = min + (max - min) * fraction
    fun text(decimals: Int = 2) = "${min.pl(decimals)}–${max.pl(decimals)}"
}

/**
 * Ogólne, orientacyjne zakresy dla płytek z węglika. NIE pochodzą z katalogu żadnego producenta;
 * wartości z pudełka płytki mają pierwszeństwo.
 */
object Parameters {
    fun speed(material: Material, stage: Stage): Range {
        val (rough, medium, finish) = when (material) {
            Material.P -> Triple(Range(120.0, 200.0), Range(160.0, 250.0), Range(200.0, 300.0))
            Material.M -> Triple(Range(90.0, 150.0), Range(120.0, 180.0), Range(150.0, 220.0))
            Material.K -> Triple(Range(120.0, 200.0), Range(150.0, 250.0), Range(180.0, 300.0))
            Material.N -> Range(300.0, 800.0).let { Triple(it, it, it) }
            Material.S -> Triple(Range(25.0, 45.0), Range(30.0, 55.0), Range(35.0, 65.0))
            Material.H -> Triple(Range(35.0, 60.0), Range(40.0, 75.0), Range(50.0, 90.0))
            Material.PLASTIC -> Range(150.0, 400.0).let { Triple(it, it, it) }
        }
        return when (stage) {
            Stage.ROUGH -> rough
            Stage.MEDIUM -> medium
            Stage.FINISH -> finish
        }
    }

    /** Klasa zastosowania gatunku wg ISO 513. */
    fun grade(material: Material, stage: Stage, unstable: Boolean): String {
        val step = if (unstable) 2 else stage.ordinal
        return when (material) {
            Material.P -> listOf("P05–P15", "P15–P25", "P25–P35")[step]
            Material.M -> listOf("M05–M15", "M15–M25", "M25–M35")[step]
            Material.K -> listOf("K05–K15", "K10–K20", "K20–K30")[step]
            Material.N -> "N05–N20, węglik niepowlekany polerowany albo PCD"
            Material.S -> listOf("S05–S15", "S15–S20", "S20–S30")[step]
            Material.H -> "H05–H20; do wykańczania zwykle CBN"
            Material.PLASTIC -> "N10–N20, ostra polerowana krawędź"
        }
    }
}
