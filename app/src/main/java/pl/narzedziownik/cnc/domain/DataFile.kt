package pl.narzedziownik.cnc.domain

import org.json.JSONObject

/** Zawartość jednego pliku danych: narzędzia, prędkości, materiały, łamacze wióra, wiertła albo narzędzia Horn. */
class DataFile(
    val fileName: String,
    val catalog: Catalog = Catalog.EMPTY,
    val speeds: Speeds = Speeds.EMPTY,
    val materials: Materials = Materials.EMPTY,
    val breakers: Breakers = Breakers.EMPTY,
    val drills: Drills = Drills.EMPTY,
    val horn: Horn = Horn.EMPTY,
) {
    companion object {
        /** Rzuca wyjątek dla pustego albo obcego pliku. [fileName] to nazwa zapisu w aplikacji. */
        fun parse(text: String): DataFile {
            val root = JSONObject(text)
            if (Speeds.isSpeedFile(root)) {
                val speeds = Speeds.parse(root)
                require(!speeds.isEmpty) { "Plik nie zawiera danych" }
                return DataFile("predkosci.json", speeds = speeds)
            }
            if (Horn.isHornFile(root)) {
                val horn = Horn.parse(root)
                require(!horn.isEmpty) { "Plik nie zawiera danych" }
                return DataFile("horn-${root.getString("source").filter { it.isLetterOrDigit() }}.json", horn = horn)
            }
            if (Drills.isDrillFile(root)) {
                val drills = Drills.parse(root)
                require(!drills.isEmpty) { "Plik nie zawiera danych" }
                return DataFile("wiertla-${root.getString("maker").filter { it.isLetterOrDigit() }}.json", drills = drills)
            }
            if (Breakers.isBreakerFile(root)) {
                val breakers = Breakers.parse(root)
                require(!breakers.isEmpty) { "Plik nie zawiera danych" }
                return DataFile("lamacze.json", breakers = breakers)
            }
            if (Materials.isMaterialFile(root)) {
                val materials = Materials.parse(root)
                require(!materials.isEmpty) { "Plik nie zawiera danych" }
                return DataFile("materialy.json", materials = materials)
            }
            val catalog = Catalog.parse(text)
            require(!catalog.isEmpty) { "Plik nie zawiera danych" }
            val source = (catalog.holders.firstOrNull() ?: catalog.inserts.first()).catalog
            return DataFile(source.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".json", catalog = catalog)
        }
    }
}
