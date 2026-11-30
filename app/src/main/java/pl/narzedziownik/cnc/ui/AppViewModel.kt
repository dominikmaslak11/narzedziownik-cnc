package pl.narzedziownik.cnc.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import pl.narzedziownik.cnc.domain.Contour
import pl.narzedziownik.cnc.domain.Material
import pl.narzedziownik.cnc.domain.Stage
import pl.narzedziownik.cnc.domain.ThreadSpec
import pl.narzedziownik.cnc.domain.ThreadStandard

enum class Screen { HOME, WIZARD, TURNING, THREAD, DECODER, SHAPES, CALCULATORS }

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
class AppViewModel : ViewModel() {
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
