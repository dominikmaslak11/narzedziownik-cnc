package pl.narzedziownik.cnc.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import pl.narzedziownik.cnc.domain.CodeBook
import pl.narzedziownik.cnc.domain.KnownCode
import pl.narzedziownik.cnc.scan.readPhoto
import pl.narzedziownik.cnc.domain.Contour
import pl.narzedziownik.cnc.domain.Material
import pl.narzedziownik.cnc.domain.Stage
import pl.narzedziownik.cnc.domain.ThreadSpec
import pl.narzedziownik.cnc.domain.ThreadStandard

enum class Screen { HOME, WIZARD, TURNING, THREAD, DECODER, SHAPES, CALCULATORS, SCANNER, CODES }

/** Odpowiedzi kreatora toczenia. [step] to numer bieżącego pytania. */
class TurningForm {
    var step by mutableStateOf(0)
    var internal by mutableStateOf(false)
    var material by mutableStateOf(Material.P)
    var contour by mutableStateOf(Contour.SIMPLE)
    var stage by mutableStateOf(Stage.MEDIUM)
    var unstable by mutableStateOf(false)
    var diameter by mutableStateOf("")
    var overhang by mutableStateOf("")
    var maxRpm by mutableStateOf("")
}

class ThreadForm {
    var step by mutableStateOf(0)
    var standard by mutableStateOf(ThreadStandard.M)
    var spec by mutableStateOf<ThreadSpec?>(null)
    var internal by mutableStateOf(false)
    var leftHand by mutableStateOf(false)
    var material by mutableStateOf(Material.P)
}

/** Stan nawigacji i formularzy; przetrwa obrót ekranu. */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("kody", Context.MODE_PRIVATE)
    private val book = CodeBook(
        read = { prefs.getString("lista", null) },
        write = { prefs.edit().putString("lista", it).apply() },
    )
    var knownCodes by mutableStateOf(book.all())
        private set
    val scan = ScanState()

    fun save(code: KnownCode) {
        book.save(code)
        knownCodes = book.all()
    }

    fun delete(key: String) {
        book.delete(key)
        knownCodes = book.all()
    }

    fun decode(designation: String) {
        decoderText = designation
        matchText = ""
        open(Screen.DECODER)
    }

    fun readFrom(context: Context, uri: Uri) {
        scan.message = null
        readPhoto(
            context.applicationContext, uri,
            onResult = { codes, labels ->
                scan.add(codes, labels, trusted = true)
                if (codes.isEmpty() && labels.isEmpty()) scan.message = "Na zdjęciu nie znalazłem kodu ani znanej cechy."
            },
            onError = { scan.message = it },
        )
    }

    private val stack = mutableStateListOf(Screen.HOME)
    val screen get() = stack.last()
    val canGoBack get() = stack.size > 1

    var turning by mutableStateOf(TurningForm())
        private set
    var thread by mutableStateOf(ThreadForm())
        private set
    var decoderText by mutableStateOf("")
    var matchText by mutableStateOf("")

    fun open(screen: Screen) {
        if (screen == Screen.TURNING) turning = TurningForm()
        if (screen == Screen.THREAD) thread = ThreadForm()
        if (screen == Screen.SCANNER) scan.clear()
        stack.add(screen)
    }

    /** Cofa pytanie w kreatorze albo wraca na poprzedni ekran. */
    fun back() {
        when {
            screen == Screen.TURNING && turning.step > 0 -> turning.step--
            screen == Screen.THREAD && thread.step > 0 -> thread.step--
            canGoBack -> stack.removeAt(stack.lastIndex)
        }
    }
}
