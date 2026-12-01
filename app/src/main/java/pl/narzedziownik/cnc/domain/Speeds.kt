package pl.narzedziownik.cnc.domain

import org.json.JSONObject

/**
 * Prędkość skrawania z katalogu dla gatunku i grupy materiału.
 * Iscar podaje zakres ([min], [max]), Kennametal jedną prędkość startową ([start]).
 */
data class CuttingSpeed(
    val maker: String,
    val catalog: String,
    val iso: String,
    val group: String,
    val material: String,
    val section: String,
    val grade: String,
    val min: Int?,
    val max: Int?,
    val start: Int?,
    val page: Int,
) {
    /** Prędkość do rozpoczęcia pracy [m/min]; z zakresu bierzemy dolną część, tym niższą przy niestabilnym skrawie. */
    fun startSpeed(unstable: Boolean): Double =
        start?.toDouble() ?: Range(min!!.toDouble(), max!!.toDouble()).at(if (unstable) 0.1 else 0.3)

    val text: String get() = if (start != null) "start $start m/min" else "$min–$max m/min"
}

/** Grupa materiału w jednym katalogu; strona rozróżnia tabele dla różnych rodzajów płytek. */
data class SpeedGroup(val maker: String, val group: String, val material: String, val section: String, val page: Int) {
    val title: String
        get() {
            if (maker != "Kennametal") return "$group – $material"
            val name = when (group) {
                "H1" -> "stal i żeliwo hartowane 48–65 HRC"
                "N1" -> "aluminium do 12,2% Si"
                else -> kennametalGroupName(group) ?: material
            }
            val wiper = if ("Wiper" in section) ", płytki wiper" else ""
            return "$group – $name$wiper (str. $page)"
        }

    /** Czy tabela dotyczy grupy [code]; zapis „P0/P1” obejmuje obie. */
    fun covers(code: String) = code in group.split("/")
}

/**
 * Grupa w tabelach prędkości odpowiadająca grupie z listy materiałów. Katalog numeruje je różnie:
 * na liście aluminium do 12,2% Si to N2, w prędkościach N1; stale hartowane dzieli lista na H1–H4,
 * a prędkości mają jedną tabelę 48–65 HRC. null = nie wolno dopasowywać automatycznie.
 */
fun speedGroupFor(listGroup: String): String? = when {
    listGroup == "N2" -> "N1"
    listGroup == "N1" || listGroup.startsWith("H") -> null
    else -> listGroup
}

/** Polskie nazwy grup z katalogu Kennametal (opisy własne). */
fun kennametalGroupName(group: String): String? = KENNAMETAL_GROUPS[group]

private val KENNAMETAL_GROUPS = mapOf(
    "P0/P1" to "stal niskowęglowa i automatowa", "P0" to "stal niskowęglowa, długi wiór",
    "P1" to "stal niskowęglowa i automatowa", "P2" to "stal średnio- i wysokowęglowa",
    "P3" to "stal stopowa i narzędziowa do 330 HB", "P4" to "stal stopowa i narzędziowa 340–450 HB",
    "P5" to "nierdzewna ferryt./martenz./PH do 330 HB", "P6" to "nierdzewna ferryt./martenz./PH 340–450 HB",
    "M1" to "nierdzewna austenityczna", "M2" to "nierdzewna austenityczna o wyższej wytrzymałości i staliwa",
    "M3" to "nierdzewna duplex", "K1" to "żeliwo szare",
    "K2" to "żeliwo sferoidalne i ciągliwe, niższa wytrzymałość",
    "K3" to "żeliwo sferoidalne i ciągliwe, wyższa wytrzymałość", "N1" to "aluminium przerabiane plastycznie",
    "N2" to "aluminium do 12,2% Si i stopy magnezu", "N3" to "aluminium powyżej 12,2% Si",
    "N4" to "miedź, mosiądz, cynk", "N5" to "tworzywa, guma, włókno szklane", "N6" to "węgiel, grafit, kompozyty",
    "N7" to "kompozyty na osnowie aluminium", "N8" to "stopy cyny", "S1" to "superstopy na bazie żelaza",
    "S2" to "superstopy na bazie kobaltu", "S3" to "superstopy na bazie niklu", "S4" to "tytan i stopy tytanu",
    "H1" to "materiały hartowane 44–48 HRC", "H2" to "materiały hartowane 48–55 HRC",
    "H3" to "materiały hartowane 56–60 HRC", "H4" to "materiały hartowane powyżej 60 HRC",
)

class Speeds(val rows: List<CuttingSpeed>) {
    val isEmpty get() = rows.isEmpty()

    private fun iso(material: Material) = if (material == Material.PLASTIC) "N" else material.code

    fun makers(material: Material): List<String> = rows.filter { it.iso == iso(material) }.map { it.maker }.distinct()

    fun groups(material: Material, maker: String): List<SpeedGroup> =
        rows.filter { it.iso == iso(material) && it.maker == maker }
            .map { SpeedGroup(it.maker, it.group, it.material, it.section, it.page) }
            // Poza Kennametalem jedna grupa może mieć gatunki na kilku stronach – to nadal jedna pozycja.
            .distinctBy { if (it.maker == "Kennametal") it else it.copy(page = 0) }

    fun grades(group: SpeedGroup): List<CuttingSpeed> = rows.filter {
        it.maker == group.maker && it.group == group.group && it.material == group.material &&
            it.section == group.section && (group.maker != "Kennametal" || it.page == group.page)
    }

    operator fun plus(other: Speeds) = Speeds(rows + other.rows)

    companion object {
        val EMPTY = Speeds(emptyList())

        fun isSpeedFile(root: JSONObject) = root.optString("kind") == "speeds"

        /** Czyta plik z tools/ekstrakcja/parametry.py. Rzuca wyjątek dla błędnych danych. */
        fun parse(root: JSONObject): Speeds {
            val sources = root.getJSONObject("sources")
            val rows = root.getJSONArray("rows")
            return Speeds(
                (0 until rows.length()).map { i ->
                    val r = rows.getJSONObject(i)
                    val maker = r.getString("maker")
                    fun number(key: String) = if (r.has(key)) r.getInt(key) else null
                    val speed = CuttingSpeed(
                        maker, sources.getString(maker), r.getString("iso"), r.getString("group"), r.getString("material"),
                        r.optString("section"), r.getString("grade"), number("min"), number("max"), number("start"),
                        r.getInt("page"),
                    )
                    val valid = speed.start?.let { it > 0 }
                        ?: (speed.min != null && speed.max != null && speed.min > 0 && speed.min < speed.max)
                    if (!valid) throw org.json.JSONException("Błędna prędkość w wierszu ${i + 1}")
                    speed
                },
            )
        }
    }
}
