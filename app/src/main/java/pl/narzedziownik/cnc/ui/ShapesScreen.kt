package pl.narzedziownik.cnc.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import pl.narzedziownik.cnc.domain.Shape

@Composable
fun ShapesScreen(onBack: () -> Unit) {
    var left by rememberSaveable { mutableStateOf(Shape.W) }
    var right by rememberSaveable { mutableStateOf(Shape.C) }
    Page("Kształty płytek", onBack) {
        Section("Porównanie") {
            Picker(left) { left = it }
            Picker(right) { right = it }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(left, right).forEach { shape ->
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        ShapeDrawing(shape)
                        Text("${shape.code} – ${shape.title}", style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (shape == Shape.R) "Ostrze na całym obwodzie"
                            else "Ostrza: ${shape.corners} na stronę",
                        )
                        Text(shape.use, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            Text(
                "Linia przerywana to okrąg wpisany – w porównaniu ma tę samą wielkość.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Section("Wszystkie kształty") {
            Shape.entries.forEach { shape ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ShapeDrawing(shape, Modifier.width(88.dp))
                    Column {
                        Text("${shape.code} – ${shape.title}", style = MaterialTheme.typography.titleMedium)
                        Text(shape.use, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun Picker(selected: Shape, onSelect: (Shape) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Shape.entries.forEach {
            FilterChip(selected = it == selected, onClick = { onSelect(it) }, label = { Text("${it.code}") })
        }
    }
}
