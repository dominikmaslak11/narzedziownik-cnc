package pl.narzedziownik.cnc.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import pl.narzedziownik.cnc.domain.Calc
import pl.narzedziownik.cnc.domain.parsePositive
import pl.narzedziownik.cnc.domain.pl

private class Calculator(
    val title: String,
    val first: String,
    val second: String,
    val result: (Double, Double) -> String,
)

private val CALCULATORS = listOf(
    Calculator("Obroty wrzeciona", "Prędkość skrawania vc [m/min]", "Średnica [mm]") { vc, d ->
        "n = ${Calc.rpm(vc, d).pl(0)} obr/min"
    },
    Calculator("Prędkość skrawania", "Obroty n [obr/min]", "Średnica [mm]") { n, d ->
        "vc = ${Calc.cuttingSpeed(n, d).pl(1)} m/min"
    },
    Calculator("Posuw minutowy", "Posuw f [mm/obr]", "Obroty n [obr/min]") { f, n ->
        "vf = ${Calc.feedPerMinute(f, n).pl(1)} mm/min = ${(Calc.feedPerMinute(f, n) / 1000).pl(3)} m/min"
    },
    Calculator("Chropowatość", "Posuw f [mm/obr]", "Promień naroża [mm]") { f, r ->
        "Ra ≈ ${Calc.roughnessRa(f, r).pl()} µm (teoretycznie)"
    },
    Calculator("Posuw dla zadanej Ra", "Ra [µm]", "Promień naroża [mm]") { ra, r ->
        "f ≈ ${Calc.feedForRa(ra, r).pl(3)} mm/obr (teoretycznie)"
    },
)

@Composable
fun CalculatorScreen(onBack: () -> Unit) {
    Page("Kalkulatory", onBack) {
        CALCULATORS.forEach { c ->
            Section(c.title) {
                var a by rememberSaveable(key = "${c.title}1") { mutableStateOf("") }
                var b by rememberSaveable(key = "${c.title}2") { mutableStateOf("") }
                NumberField(c.first, a) { a = it }
                NumberField(c.second, b) { b = it }
                val x = parsePositive(a)
                val y = parsePositive(b)
                if (x != null && y != null) {
                    Text(c.result(x, y), style = MaterialTheme.typography.headlineSmall)
                }
            }
        }
    }
}
