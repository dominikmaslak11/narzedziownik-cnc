package pl.narzedziownik.cnc.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import pl.narzedziownik.cnc.scan.ScannedCode

/** Wyniki bieżącego skanowania. */
class ScanState {
    val codes = mutableStateListOf<ScannedCode>()
    val designations = mutableStateListOf<String>()
    var selected by mutableStateOf<ScannedCode?>(null)
    var message by mutableStateOf<String?>(null)
    private val seen = mutableMapOf<String, Int>()

    /**
     * @param trusted wynik ze zdjęcia jest przyjmowany od razu; cecha z podglądu na żywo
     * musi pojawić się dwa razy, bo pojedyncze klatki bywają błędnie odczytane.
     */
    fun add(found: List<ScannedCode>, labels: List<String>, trusted: Boolean) {
        found.forEach { code ->
            if (codes.none { it.key == code.key }) {
                codes.add(0, code)
                if (codes.size > LIMIT) codes.removeAt(codes.lastIndex)
                selected = code
            }
        }
        labels.forEach { label ->
            val count = (seen[label] ?: 0) + 1
            seen[label] = count
            if ((trusted || count >= 2) && label !in designations) {
                designations.add(0, label)
                if (designations.size > LIMIT) designations.removeAt(designations.lastIndex)
            }
        }
    }

    fun clear() {
        codes.clear()
        designations.clear()
        seen.clear()
        selected = null
        message = null
    }

    private companion object {
        const val LIMIT = 6
    }
}
