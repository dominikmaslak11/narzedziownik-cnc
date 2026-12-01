package pl.narzedziownik.cnc.ui

import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import pl.narzedziownik.cnc.domain.Calc
import pl.narzedziownik.cnc.domain.Contour
import pl.narzedziownik.cnc.domain.FIXING
import pl.narzedziownik.cnc.domain.Insert
import pl.narzedziownik.cnc.domain.Material
import pl.narzedziownik.cnc.domain.Parameters
import pl.narzedziownik.cnc.domain.Range
import pl.narzedziownik.cnc.domain.Shape
import pl.narzedziownik.cnc.domain.Stage
import pl.narzedziownik.cnc.domain.ThreadStandard
import pl.narzedziownik.cnc.domain.Threads
import pl.narzedziownik.cnc.domain.TurningAdvice
import pl.narzedziownik.cnc.domain.TurningAdvisor
import pl.narzedziownik.cnc.domain.TurningTask
import pl.narzedziownik.cnc.domain.parsePositive
import pl.narzedziownik.cnc.domain.speedGroupFor
import pl.narzedziownik.cnc.domain.pl

private const val SOURCE_NOTE =
    "Parametry to ogólne wartości orientacyjne dla węglika, NIE z katalogu producenta i niezweryfikowane. " +
        "Pierwszeństwo mają dane z pudełka płytki i DTR maszyny. Zacznij ostrożnie."

/** Kolory grup materiałowych wg ISO. */
private fun color(material: Material) = when (material) {
    Material.P -> Color(0xFF64B5F6)
    Material.M -> Color(0xFFFFF176)
    Material.K -> Color(0xFFE57373)
    Material.N -> Color(0xFF81C784)
    Material.S -> Color(0xFFFFB74D)
    Material.H -> Color(0xFFBDBDBD)
    Material.PLASTIC -> Color(0xFFCE93D8)
}

@Composable
private fun Materials(onSelect: (Material) -> Unit) =
    Tiles(Material.entries.map { Choice(it, "${it.code} – ${it.title}", color = color(it)) }, onSelect = onSelect)

@Composable
fun WizardScreen(model: AppViewModel) {
    Page("Czego potrzebujesz?", model::back) {
        Tiles(
            listOf(
                Choice(Screen.TURNING, "Toczenie i wytaczanie", "Płytka, nóż, parametry", picture = { ShapeDrawing(Shape.C) }),
                Choice(Screen.THREAD, "Gwint", "M, MF, UNC, UNF, G"),
                Choice(Screen.DRILLS, "Wiertło", "Średnica, głębokość, chłodzenie"),
                Choice(Screen.HORN, "Rowek w otworze", "Podcięcia i kanałki, Horn"),
            ),
            onSelect = model::open,
        )
        Text("Frezowanie i przecinanie dojdą w kolejnych wersjach.")
    }
}

@Composable
fun TurningScreen(model: AppViewModel) {
    val form = model.turning
    val titles = listOf(
        "Gdzie toczysz?", "Jaki materiał?", "Jaki kształt?", "Jaka obróbka?", "Jak sztywno?", "Wymiary", "Propozycja",
    )
    fun next() = form.next()
    Page("${titles[form.step]}  (${form.step + 1}/${titles.size})", model::back, scrollKey = form.step) {
        when (form.step) {
            0 -> Tiles(
                listOf(
                    Choice(false, "Zewnątrz", "Nóż tokarski"),
                    Choice(true, "Wewnątrz", "Wytaczak"),
                ),
            ) { form.internal = it; next() }
            1 -> {
                if (!model.materials.isEmpty) {
                    OutlinedButton({ model.open(Screen.MATERIALS) }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                        Text("Znam oznaczenie materiału – wyszukaj")
                    }
                }
                Materials {
                form.material = it
                // Prędkości zależą od materiału, więc wcześniejszy wybór traci ważność.
                form.speedMaker = null
                form.speedGroup = null
                form.speed = null
                form.breaker = null
                next()
                }
            }
            2 -> Tiles(
                Contour.entries.map { contour ->
                    val shape = when (contour) {
                        Contour.SIMPLE -> Shape.C
                        Contour.COPY -> Shape.D
                        Contour.DEEP -> Shape.V
                    }
                    Choice(contour, contour.title, contour.description, picture = { ShapeDrawing(shape, Modifier.width(96.dp)) })
                },
                columns = 1,
            ) { form.contour = it; next() }
            3 -> Tiles(
                listOf(
                    Choice(Stage.ROUGH, "Zgrubna", "Dużo materiału"),
                    Choice(Stage.MEDIUM, "Średnia", "Uniwersalnie"),
                    Choice(Stage.FINISH, "Wykańczająca", "Wymiar i gładkość"),
                ),
                columns = 1,
            ) { form.stage = it; form.breaker = null; next() }
            4 -> Tiles(
                listOf(
                    Choice(false, "Stabilnie", "Sztywne mocowanie, ciągły skraw"),
                    Choice(true, "Niestabilnie", "Przerywany skraw, drgania, cienka lub długa część"),
                ),
                columns = 1,
            ) { form.unstable = it; next() }
            5 -> {
                NumberField(if (form.internal) "Średnica otworu [mm]" else "Średnica toczona [mm]", form.diameter) { form.diameter = it }
                if (form.internal) NumberField("Wysięg wytaczaka [mm] (można pominąć)", form.overhang) { form.overhang = it }
                NumberField("Maks. obroty wrzeciona (można pominąć)", form.maxRpm) { form.maxRpm = it }
                val valid = parsePositive(form.diameter) != null &&
                    listOf(form.overhang, form.maxRpm).all { it.isBlank() || parsePositive(it) != null }
                Button(::next, Modifier.fillMaxWidth().heightIn(min = 56.dp), enabled = valid) { Text("Dobierz narzędzie") }
            }
            else -> {
                val diameter = parsePositive(form.diameter) ?: return@Page
                val task = TurningTask(
                    form.internal, form.material, form.contour, form.stage, form.unstable, diameter,
                    overhang = if (form.internal) parsePositive(form.overhang) else null,
                    maxRpm = parsePositive(form.maxRpm),
                )
                TurningResult(task, TurningAdvisor.advise(task), model)
            }
        }
    }
}

@Composable
private fun InsertCard(title: String, insert: Insert, model: AppViewModel) {
    Section(title) {
        Text(insert.code, style = MaterialTheme.typography.headlineMedium)
        ShapeDrawing(insert.shape, Modifier.width(140.dp), FIXING.getValue(insert.fixing).hole, insert.radiusMm)
        Text("${insert.shape.title}, krawędź ${insert.edgeLength?.pl()} mm, promień ${insert.radiusMm?.pl()} mm")
        CatalogButton(model, insert.code)
        OutlinedButton({
            model.decode(insert.code)
        }) { Text("Szczegóły i oprawki") }
    }
}

/** Przypomnienie, z jakiego oznaczenia wynika grupa materiałowa. */
@Composable
private fun PresetMaterial(model: AppViewModel) {
    val preset = model.turning.preset ?: return
    Text("Materiał: ${preset.title} → grupa ${preset.group}", style = MaterialTheme.typography.titleMedium)
}

@Composable
private fun TurningResult(task: TurningTask, advice: TurningAdvice, model: AppViewModel) {
    PresetMaterial(model)
    advice.warnings.forEach { Warning(it) }
    advice.insert?.let { InsertCard("Płytka", it, model) }
    CatalogBreakers(task, advice, model)
    CatalogSpeeds(task, advice, model)
    Section("Gatunek i oprawka") {
        Facts(
            buildList {
                add("Gatunek – szukaj płytki w zakresie ISO" to advice.grade)
                advice.holder?.let { add("Przykładowa oprawka ISO (prawa)" to it) }
            },
        )
    }
    Section("Parametry orientacyjne (nie z katalogu)") {
        Facts(
            buildList {
                add("Prędkość skrawania vc" to "${advice.startSpeed.pl(0)} m/min (zakres ${advice.speed.text(0)})")
                add("Obroty n" to "${advice.rpm.pl(0)} obr/min (vc ${advice.actualSpeed.pl(0)} m/min)")
                add("Posuw f" to "${advice.startFeed.pl()} mm/obr (zakres ${advice.feed.text()})")
                add("Posuw minutowy vf" to "${Calc.feedPerMinute(advice.startFeed, advice.rpm).pl(0)} mm/min")
                add("Głębokość skrawania ap" to "${advice.depth.text()} mm")
                advice.ra?.let { add("Teoretyczna chropowatość" to "Ra ≈ ${it.pl(1)} µm") }
            },
        )
        Text(SOURCE_NOTE, style = MaterialTheme.typography.bodySmall)
    }
    advice.alternative?.let { InsertCard("Zamiennie", it, model) }
}

/** Posuw i głębokość dla łamacza wióra dobranego do materiału, obróbki i rodzaju płytki. */
@Composable
private fun CatalogBreakers(task: TurningTask, advice: TurningAdvice, model: AppViewModel) {
    val insert = advice.insert ?: return
    if (model.breakers.isEmpty) return
    val form = model.turning
    Section("Posuw i głębokość z katalogu (Kennametal)") {
        val options = model.breakers.suggest(task.material, task.stage, !insert.negative)
        if (options.isEmpty()) {
            Text("Wczytany katalog nie ma łamacza dla tego materiału, obróbki i rodzaju płytki.")
            return@Section
        }
        Text("Który łamacz wióra?")
        Tiles(
            options.map { Choice(it, it.style, if (it.wiper) "wiper (wygładzający)" else it.note) },
            selected = form.breaker,
        ) { form.breaker = it }
        val breaker = form.breaker?.takeIf { it in options } ?: return@Section
        breaker.cautions(insert).forEach { Warning(it) }
        Facts(
            buildList {
                add("Posuw f" to "${breaker.feed.text(3)} mm/obr")
                add("Posuw na start (środek zakresu)" to "${breaker.startFeed.pl(3)} mm/obr")
                add("Głębokość skrawania ap" to "${breaker.depth.text()} mm")
                add("Źródło" to "${breaker.maker}, ${breaker.catalog}, strona ${breaker.page} pliku PDF")
            },
        )
        Text(
            "Zakresy dotyczą geometrii Kennametal. Płytka innego producenta ma własne wartości na pudełku.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** Wybór: producent, grupa materiału, gatunek; wynik to prędkość i obroty z numerem strony. */
@Composable
private fun CatalogSpeeds(task: TurningTask, advice: TurningAdvice, model: AppViewModel) {
    val form = model.turning
    val speeds = model.speeds
    val makers = speeds.makers(task.material)
    Section("Prędkość z katalogu") {
        if (makers.isEmpty()) {
            Text(
                if (speeds.isEmpty) "Nie wczytano pliku z prędkościami (Katalog → Wczytaj plik danych)."
                else "Wczytane dane nie obejmują tego materiału.",
            )
            return@Section
        }
        Tiles(makers.map { Choice(it, it) }, selected = form.speedMaker) {
            form.speedMaker = it
            form.speedGroup = null
            form.speed = null
        }
        val maker = form.speedMaker ?: return@Section
        val group = form.speedGroup
        if (group == null) {
            val all = speeds.groups(task.material, maker)
            // Grupy Iscar mają własną numerację, więc zawężamy tylko listę Kennametal.
            val listed = form.preset?.group?.takeIf { maker == "Kennametal" }
            val code = listed?.let(::speedGroupFor)
            val matching = if (code == null) emptyList() else all.filter { it.covers(code) }
            if (listed != null && matching.isEmpty()) {
                Warning(
                    "Nie dopasowuję automatycznie prędkości do grupy $listed. Wybierz tabelę tylko wtedy, " +
                        "gdy jej twardość lub skład zgadza się z Twoim materiałem.",
                )
            }
            Text("Który materiał?")
            Tiles(matching.ifEmpty { all }.map { Choice(it, it.title) }, columns = 1) { form.speedGroup = it }
            return@Section
        }
        Text(group.title, style = MaterialTheme.typography.titleMedium)
        if (group.maker == "Kennametal" && group.material.isNotEmpty()) {
            Text("W katalogu: ${group.material}", style = MaterialTheme.typography.bodySmall)
        }
        TextButton({ form.speedGroup = null; form.speed = null }) { Text("Zmień materiał") }
        Text("Który gatunek płytki?")
        Tiles(speeds.grades(group).map { Choice(it, it.grade, it.text) }, selected = form.speed) { form.speed = it }
        val speed = form.speed ?: return@Section
        val vc = speed.startSpeed(task.unstable)
        val wanted = Calc.rpm(vc, task.diameter)
        val rpm = task.maxRpm?.let { minOf(it, wanted) } ?: wanted
        Facts(
            buildList {
                add("Prędkość skrawania vc" to "${vc.pl(0)} m/min (katalog: ${speed.text})")
                add(
                    "Obroty n" to "${rpm.pl(0)} obr/min" +
                        if (rpm < wanted) " (limit maszyny, vc ${Calc.cuttingSpeed(rpm, task.diameter).pl(0)} m/min)" else "",
                )
                val feed = form.breaker?.startFeed ?: advice.startFeed
                val origin = if (form.breaker == null) "orientacyjnym" else "z katalogu łamaczy"
                add("Posuw minutowy przy f ${feed.pl(3)} ($origin)" to "${Calc.feedPerMinute(feed, rpm).pl(0)} mm/min")
                add("Źródło" to "${speed.maker}, ${speed.catalog}, strona ${speed.page} pliku PDF")
            },
        )
        Text(
            "Wartość dotyczy gatunku i grupy materiału, nie konkretnej płytki. Sprawdź pudełko i zacznij ostrożnie.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
fun ThreadScreen(model: AppViewModel) {
    val form = model.thread
    val titles = listOf("Jaki gwint?", "Jaki rozmiar?", "Gdzie?", "Kierunek", "Materiał", "Propozycja")
    fun next() { form.step++ }
    Page("${titles[form.step]}  (${form.step + 1}/${titles.size})", model::back, scrollKey = form.step) {
        when (form.step) {
            0 -> Tiles(ThreadStandard.entries.map { Choice(it, it.title) }, columns = 1) { form.standard = it; next() }
            1 -> if (form.standard == ThreadStandard.MF) {
                var diameter by rememberSaveable { mutableStateOf("") }
                NumberField("Średnica gwintu [mm]", diameter) { diameter = it }
                Text("Potem wybierz skok [mm]:")
                val d = parsePositive(diameter)
                Tiles(Threads.finePitches.map { Choice(it, it.pl()) }, columns = 3) { pitch ->
                    // Skok musi być wyraźnie mniejszy od średnicy.
                    if (d != null && d > 2 * pitch) {
                        form.spec = Threads.fine(d, pitch)
                        next()
                    }
                }
            } else {
                var filter by rememberSaveable { mutableStateOf("") }
                if (form.standard != ThreadStandard.M) {
                    NumberField("Zwoje na cal (filtr, np. 20)", filter) { filter = it }
                }
                val list = Threads.list(form.standard)
                    .filter { filter.isBlank() || it.tpi?.toString() == filter.trim() }
                if (list.isEmpty()) Text("Brak gwintu o tej liczbie zwojów w tabeli.")
                Tiles(
                    list.map { Choice(it, it.name, "⌀ ${it.major.pl()} mm, skok ${it.pitch.pl(3)}") },
                ) { form.spec = it; next() }
            }
            2 -> Tiles(
                listOf(Choice(false, "Zewnętrzny", "Na wałku"), Choice(true, "Wewnętrzny", "W otworze")),
            ) { form.internal = it; next() }
            3 -> Tiles(listOf(Choice(false, "Prawy"), Choice(true, "Lewy"))) { form.leftHand = it; next() }
            4 -> Materials { form.material = it; next() }
            else -> ThreadResult(model)
        }
    }
}

@Composable
private fun ThreadResult(model: AppViewModel) {
    val form = model.thread
    val spec = form.spec ?: return
    val advice = Threads.insertFor(spec, form.internal, form.leftHand)
    val depth = if (form.internal) spec.depthInternal else spec.depthExternal
    Text("${spec.name}, ${if (form.internal) "wewnętrzny" else "zewnętrzny"}", style = MaterialTheme.typography.titleLarge)
    Section("Płytka do gwintu") {
        val insert = advice.insert
        if (insert != null) {
            Text(insert.code, style = MaterialTheme.typography.headlineMedium)
            Facts(insert.details)
        }
        advice.notes.forEach { Text(it) }
    }
    Section("Wymiary (zarys podstawowy, bez tolerancji)") {
        Facts(
            buildList {
                add("Średnica zewnętrzna" to "${spec.major.pl(3)} mm")
                add("Skok" to "${spec.pitch.pl(3)} mm" + (spec.tpi?.let { " ($it zwojów na cal)" }.orEmpty()))
                add("Średnica podziałowa" to "${spec.pitchDiameter.pl(3)} mm")
                if (form.internal) {
                    add("Średnica otworu D1" to "${spec.minorInternal.pl(3)} mm")
                    add("Wiertło pod gwintownik skrawający" to "ok. ${spec.tapDrill.pl()} mm")
                } else {
                    add("Średnica rdzenia śruby" to "${spec.minorExternal.pl(3)} mm")
                }
                add("Głębokość zarysu (promieniowo)" to "${depth.pl(3)} mm")
            },
        )
    }
    val diameter = if (form.internal) spec.minorInternal else spec.major
    val catalogSpeeds = model.threading.speedsFor(form.material)
    if (catalogSpeeds.isNotEmpty()) {
        CatalogThreadSpeed(catalogSpeeds, model.threading.source, diameter, spec.pitch)
    } else {
        GenericThreadSpeed(form.material, diameter, spec.pitch)
    }
    val catalogInfeed = model.threading.infeedFor(spec, form.internal)
    if (catalogInfeed != null) {
        CatalogPasses(catalogInfeed, model.threading.source)
        if (catalogInfeed.caution.isEmpty()) return
    }
    val passes = Threads.suggestedPasses(spec.pitch)
    val depths = Threads.passDepths(depth, passes)
    Section("Przejścia (stały przekrój wióra), $passes + wygładzające") {
        depths.forEachIndexed { i, total ->
            val step = total - (depths.getOrNull(i - 1) ?: 0.0)
            Text("${i + 1}.  dosuw ${step.pl(3)}   łącznie ${total.pl(3)} mm  (⌀ ${(2 * total).pl(3)})")
        }
        Text("Liczba przejść jest orientacyjna.", style = MaterialTheme.typography.bodySmall)
    }
}

/** Gdy w danych nie ma prędkości z katalogu dla tej grupy materiału. */
@Composable
private fun GenericThreadSpeed(material: Material, diameter: Double, pitch: Double) {
    // Toczenie gwintu: ostrożniej niż toczenie średnie.
    val base = Parameters.speed(material, Stage.MEDIUM)
    val speed = Range(base.min * 0.6, base.max * 0.7)
    val rpm = Calc.rpm(speed.at(0.3), diameter)
    Section("Toczenie gwintu – parametry startowe") {
        Facts(
            listOf(
                "Prędkość skrawania vc" to "${speed.at(0.3).pl(0)} m/min (zakres ${speed.text(0)})",
                "Obroty n" to "${rpm.pl(0)} obr/min",
                "Posuw f = skok" to "${pitch.pl(3)} mm/obr",
                "Posuw osiowy przy tych obrotach" to "${Calc.feedPerMinute(pitch, rpm).pl(0)} mm/min – sprawdź, czy maszyna nadąży",
            ),
        )
        Text(SOURCE_NOTE, style = MaterialTheme.typography.bodySmall)
    }
}
