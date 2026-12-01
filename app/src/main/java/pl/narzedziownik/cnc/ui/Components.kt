package pl.narzedziownik.cnc.ui

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

/** Otwiera menu boczne; null, gdy wybrany układ go nie używa. */
val LocalMenu = staticCompositionLocalOf<(() -> Unit)?> { null }

/** Ekran z tytułem, przyciskiem „Wstecz” i przewijaną treścią. */
@Composable
fun Page(
    title: String,
    onBack: (() -> Unit)?,
    scrollKey: Any = title,
    bottomBar: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val menu = LocalMenu.current
    Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (menu != null) {
                IconButton(menu, Modifier.semantics { contentDescription = "Menu" }) {
                    Text("☰", style = MaterialTheme.typography.titleLarge)
                }
            }
            if (onBack != null) TextButton(onBack) { Text("‹ Wstecz") }
            Spacer(Modifier.weight(1f))
            ThemeButton()
        }
        // Nowa zawartość (np. kolejne pytanie) zaczyna się od góry.
        key(scrollKey) {
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                content()
            }
        }
        bottomBar?.invoke()
    }
}

data class Choice<T>(
    val value: T,
    val title: String,
    val description: String = "",
    val color: Color? = null,
    val picture: (@Composable () -> Unit)? = null,
    val icon: ImageVector? = null,
)

/** Duże kafle do wyboru jednym dotknięciem. */
@Composable
fun <T> Tiles(choices: List<Choice<T>>, columns: Int = 2, selected: T? = null, onSelect: (T) -> Unit) {
    choices.chunked(columns).forEach { row ->
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            row.forEach { choice ->
                val colors = when {
                    choice.color != null -> CardDefaults.cardColors(choice.color, Color(0xFF111111))
                    choice.value == selected -> CardDefaults.cardColors(
                        MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary,
                    )
                    else -> CardDefaults.cardColors()
                }
                Card(
                    Modifier.weight(1f).fillMaxHeight().heightIn(min = 72.dp).clickable { onSelect(choice.value) },
                    colors = colors,
                    border = cardBorder(),
                ) {
                    val texts: @Composable ColumnScope.() -> Unit = {
                        Text(choice.title, style = MaterialTheme.typography.titleMedium)
                        if (choice.description.isNotEmpty()) {
                            Text(choice.description, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    // Na kolorowych kaflach ikona ma kolor tekstu, na zwykłych – kolor przewodni.
                    val tint = if (choice.color != null || choice.value == selected) LocalContentColor.current
                    else MaterialTheme.colorScheme.primary
                    if (columns == 1 && choice.icon != null) {
                        // Szeroki kafel: ikona obok tekstu, żeby nie zabierał wysokości.
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(choice.icon, null, Modifier.padding(end = 16.dp).size(36.dp), tint = tint)
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp), content = texts)
                        }
                    } else {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            choice.icon?.let { Icon(it, null, Modifier.size(36.dp), tint = tint) }
                            choice.picture?.invoke()
                            texts()
                        }
                    }
                }
            }
            repeat(columns - row.size) { Spacer(Modifier.weight(1f)) }
        }
    }
}

@Composable
fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), border = cardBorder()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            content()
        }
    }
}

@Composable
fun Facts(facts: List<Pair<String, String>>) {
    facts.forEachIndexed { i, (name, value) ->
        if (i > 0) HorizontalDivider()
        Column {
            Text(name, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@Composable
fun Warning(text: String) {
    Card(
        Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    ) { Text(text, Modifier.padding(16.dp)) }
}

@Composable
fun NumberField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        isError = value.isNotBlank() && pl.narzedziownik.cnc.domain.parsePositive(value) == null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}
