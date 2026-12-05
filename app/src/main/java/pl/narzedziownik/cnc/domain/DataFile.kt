package pl.narzedziownik.cnc.domain

import org.json.JSONObject

/** Zawartość jednego pliku danych: narzędzia, prędkości, materiały, łamacze wióra, wiertła, narzędzia Horn, części, rowki i odcinanie, karty materiałów, frezy albo parametry wiercenia i gwintowania. */
class DataFile(
    val fileName: String,
    val catalog: Catalog = Catalog.EMPTY,
    val speeds: Speeds = Speeds.EMPTY,
    val materials: Materials = Materials.EMPTY,
    val breakers: Breakers = Breakers.EMPTY,
    val drills: Drills = Drills.EMPTY,
    val horn: Horn = Horn.EMPTY,
    val parts: Parts = Parts.EMPTY,
    val threading: ThreadData = ThreadData.EMPTY,
    val drilling: DrillCutting = DrillCutting.EMPTY,
    val hss: HssData = HssData.EMPTY,
    val grooving: Grooving = Grooving.EMPTY,
    val cards: MaterialCards = MaterialCards.EMPTY,
    val endmills: Endmills = Endmills.EMPTY,
    val millCutters: MillCutters = MillCutters.EMPTY,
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
            if (ThreadData.isThreadingFile(root)) {
                val threading = ThreadData.parse(root)
                require(!threading.isEmpty) { "Plik nie zawiera danych" }
                return DataFile("gwinty-${root.getString("maker").filter { it.isLetterOrDigit() }}.json", threading = threading)
            }
            if (DrillCutting.isDrillingFile(root)) {
                val drilling = DrillCutting.parse(root)
                require(!drilling.isEmpty) { "Plik nie zawiera danych" }
                val name = root.getString("kind") + "-" + root.getString("maker").filter { it.isLetterOrDigit() }
                return DataFile("$name.json", drilling = drilling)
            }
            if (Grooving.isGroovingFile(root)) {
                val grooving = Grooving.parse(root)
                require(!grooving.isEmpty) { "Plik nie zawiera danych" }
                return DataFile("rowki-${root.getString("maker").filter { it.isLetterOrDigit() }}.json", grooving = grooving)
            }
            if (MillCutters.isMillCutterFile(root)) {
                val cutters = MillCutters.parse(root)
                require(!cutters.isEmpty) { "Plik nie zawiera danych" }
                return DataFile("frezy-skladane-${root.getString("maker").filter { it.isLetterOrDigit() }}.json", millCutters = cutters)
            }
            if (Endmills.isEndmillFile(root)) {
                val endmills = Endmills.parse(root)
                require(!endmills.isEmpty) { "Plik nie zawiera danych" }
                return DataFile("frezy-${root.getString("maker").filter { it.isLetterOrDigit() }}.json", endmills = endmills)
            }
            if (MaterialCards.isCardFile(root)) {
                val cards = MaterialCards.parse(root)
                require(!cards.isEmpty) { "Plik nie zawiera danych" }
                return DataFile("karty-materialow.json", cards = cards)
            }
            if (HssData.isHssFile(root)) {
                val hss = HssData.parse(root)
                require(!hss.isEmpty) { "Plik nie zawiera danych" }
                return DataFile("hss.json", hss = hss)
            }
            if (Parts.isPartsFile(root)) {
                val parts = Parts.parse(root)
                require(!parts.isEmpty) { "Plik nie zawiera danych" }
                return DataFile("czesci-${root.getString("maker").filter { it.isLetterOrDigit() }}.json", parts = parts)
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
