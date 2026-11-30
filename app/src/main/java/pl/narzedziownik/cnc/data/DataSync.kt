package pl.narzedziownik.cnc.data

import org.json.JSONArray
import pl.narzedziownik.cnc.domain.DataFile
import java.io.File
import java.io.IOException

data class RemoteFile(val name: String, val sha: String, val size: Long) {
    companion object {
        /** Odpowiedź GitHuba z listą plików w katalogu; bierzemy tylko pliki .json o prostych nazwach. */
        fun parseList(json: String): List<RemoteFile> {
            val array = JSONArray(json)
            return (0 until array.length()).map { array.getJSONObject(it) }
                .filter { it.getString("type") == "file" && NAME.matches(it.getString("name")) }
                .map { RemoteFile(it.getString("name"), it.getString("sha"), it.getLong("size")) }
        }

        private val NAME = Regex("""[A-Za-z0-9_][A-Za-z0-9._-]*\.json""")
    }
}

interface RemoteData {
    fun list(): List<RemoteFile>
    fun download(file: RemoteFile): ByteArray
}

/** Co zostało pobrane: nazwa w repozytorium -> (suma z GitHuba, nazwa pliku w aplikacji). */
interface SyncMemory {
    var entries: Map<String, Pair<String, String>>
}

data class SyncResult(val downloaded: Int, val removed: Int, val failed: List<String>)

class DataSync(private val remote: RemoteData, private val dir: File, private val memory: SyncMemory) {

    /**
     * Pobiera nowe i zmienione pliki, usuwa te, które zniknęły ze źródła. Plik z błędami nie zastępuje
     * działającej wersji. Pliki wczytane ręcznie z innych źródeł zostają nietknięte.
     */
    fun run(): SyncResult {
        val files = remote.list()
        val old = memory.entries
        val new = old.toMutableMap()
        var downloaded = 0
        var removed = 0
        val failed = mutableListOf<String>()
        for (file in files) {
            val known = old[file.name]
            if (known != null && known.first == file.sha && File(dir, known.second).isFile) continue
            try {
                if (file.size > MAX_SIZE) throw IOException("Plik jest za duży")
                val text = remote.download(file).decodeToString()
                val data = DataFile.parse(text)
                dir.mkdirs()
                // Najpierw plik tymczasowy, żeby przerwane zapisywanie nie uszkodziło danych.
                val temp = File(dir, data.fileName + ".tmp")
                temp.writeText(text)
                if (!temp.renameTo(File(dir, data.fileName))) throw IOException("Nie można zapisać pliku")
                if (known != null && known.second != data.fileName) File(dir, known.second).delete()
                new[file.name] = file.sha to data.fileName
                downloaded++
            } catch (e: Exception) {
                failed += "${file.name}: ${e.message?.take(100)}"
            }
        }
        // Pusta lista wygląda na pomyłkę po stronie źródła; wtedy niczego nie kasujemy.
        if (files.isNotEmpty()) {
            val present = files.map { it.name }.toSet()
            for (name in old.keys - present) {
                val local = new.remove(name)!!.second
                if (new.values.none { it.second == local }) {
                    File(dir, local).delete()
                    removed++
                }
            }
        }
        memory.entries = new
        return SyncResult(downloaded, removed, failed)
    }

    companion object {
        const val MAX_SIZE = 30L * 1024 * 1024
    }
}
