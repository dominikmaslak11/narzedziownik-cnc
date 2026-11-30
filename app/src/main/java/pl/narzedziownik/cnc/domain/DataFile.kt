package pl.narzedziownik.cnc.domain

import org.json.JSONObject

/** Zawartość jednego pliku danych: narzędzia albo prędkości skrawania. */
class DataFile(val catalog: Catalog, val speeds: Speeds, val fileName: String) {
    companion object {
        /** Rzuca wyjątek dla pustego albo obcego pliku. [fileName] to nazwa zapisu w aplikacji. */
        fun parse(text: String): DataFile {
            val root = JSONObject(text)
            if (Speeds.isSpeedFile(root)) {
                val speeds = Speeds.parse(root)
                require(!speeds.isEmpty) { "Plik nie zawiera danych" }
                return DataFile(Catalog.EMPTY, speeds, "predkosci.json")
            }
            val catalog = Catalog.parse(text)
            require(!catalog.isEmpty) { "Plik nie zawiera danych" }
            val source = (catalog.holders.firstOrNull() ?: catalog.inserts.first()).catalog
            return DataFile(catalog, Speeds.EMPTY, source.replace(Regex("[^A-Za-z0-9._-]"), "_") + ".json")
        }
    }
}
