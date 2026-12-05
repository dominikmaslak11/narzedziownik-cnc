package pl.narzedziownik.cnc.domain

/** Przycisk pod odpowiedzią asystenta. */
sealed interface Link {
    val label: String

    data class ToDrill(val drill: Drill) : Link {
        override val label get() = "${drill.code}  (${drill.maker})"
    }

    data class ToItem(val item: CatalogItem) : Link {
        override val label get() = "${item.code}  (${item.maker})"
    }

    data class ToHorn(val tool: HornTool) : Link {
        override val label get() = "${tool.code}  (Horn)"
    }

    /** Zapis wymaga potwierdzenia, żeby literówka nie stała się „sprawdzoną” wiedzą. */
    data class SaveNote(val entry: MyTool) : Link {
        override val label get() = "✔ Zapisz: ${entry.text}"
    }

    data class DeleteNote(val entry: MyTool) : Link {
        override val label get() = "Usuń zapis: ${entry.text}"
    }

    /** Wysłanie pytania do modelu językowego, gdy zwykła odpowiedź nie pasuje. */
    data class AskAi(val question: String) : Link {
        override val label get() = "Źle zrozumiane? Zapytaj AI (DeepSeek)"
    }

    data class ToDecoder(val code: String) : Link {
        override val label get() = "Dekoduj $code"
    }

    data class ToMaterial(val query: String) : Link {
        override val label get() = "Materiał $query – szczegóły"
    }

    data class ToParts(val query: String) : Link {
        override val label get() = "Części: $query"
    }

    data class ToGroove(val tool: GrooveTool) : Link {
        override val label get() = tool.code
    }

    data class ToHss(val diameter: Double, val material: String?) : Link {
        override val label get() = "Wiertło HSS ⌀ ${diameter.pl()}"
    }
}

/** O czym była ostatnia odpowiedź; pozwala dopytać skrótem, np. „szerokość 3” albo „a oprawka?”. */
sealed interface Topic {
    data class Grooving(val task: HornTask, val bore: Double, val width: Double?, val depth: Double?) : Topic
    data class Drilling(val query: DrillQuery) : Topic
    /** Rodzina o nazwie [name], np. „tcap”, i ostatnio pytany rozmiar. */
    data class Family(val name: String, val size: Double?) : Topic
    data class Speed(val vc: Double?, val diameter: Double?) : Topic
    data class Tools(val drills: List<Drill> = emptyList(), val horn: List<HornTool> = emptyList()) : Topic
}

data class Reply(
    val text: String,
    val links: List<Link> = emptyList(),
    val topic: Topic? = null,
    /** Fałsz, gdy pytania nie rozpoznano: wtedy poprzedni temat zostaje. */
    val understood: Boolean = true,
    /** Rozpoznano temat, ale brakuje danych – np. liczbę zapisano słownie. Warto zapytać AI. */
    val incomplete: Boolean = false,
)

data class Knowledge(
    val drills: Drills,
    val catalog: Catalog,
    val materials: Materials,
    val horn: Horn = Horn.EMPTY,
    val notes: List<MyTool> = emptyList(),
    val parts: Parts = Parts.EMPTY,
    val threading: ThreadData = ThreadData.EMPTY,
    val hss: HssData = HssData.EMPTY,
    val grooving: Grooving = Grooving.EMPTY,
    val cards: MaterialCards = MaterialCards.EMPTY,
    val speeds: Speeds = Speeds.EMPTY,
    val endmills: Endmills = Endmills.EMPTY,
    val millCutters: MillCutters = MillCutters.EMPTY,
)

/**
 * Prosty asystent: rozpoznaje słowa kluczowe i liczby, a odpowiada wyłącznie z wczytanych danych.
 * To nie jest model językowy – niczego nie dopowiada.
 */
object Assistant {
    const val HELP = "Napisz na przykład:\n" +
        "• wiertło TCAP 25 – pasujące płytki\n" +
        "• wiertło fi 8 węglik z chłodzeniem głębokość 40\n" +
        "• płytki SOMT 09 – jakie wiertło\n" +
        "• rowek w otworze 12 szerokość 2 głębokość 1\n" +
        "• materiał 1.4301 albo sama nazwa, np. 35NCD16\n" +
        "• gwint M20\n" +
        "• frez do nierdzewki fi 10 – parametry i jaki wybrać\n" +
        "• wiertło HSS fi 10 mosiądz – obroty i posuw\n" +
        "• TDC 2 nierdzewna – płytka do odcinania, parametry i oprawki\n" +
        "• śrubka do MCLNR 2525M12 albo „do czego pasuje 3008-M2.5x6”\n" +
        "• obroty vc 180 fi 50\n" +
        "• CNMG 120408\n" +
        "• zapamiętaj: TCAP 22 płytka … (Twoja wiedza z hali)\n" +
        "• co pamiętasz\n" +
        "Potem możesz dopytać krótko: „szerokość 3”, „a oprawka?”, „a 22?”."

    private const val LIMIT = 6

    private const val DEPTH_TOLERANCE = 2.5

    fun answer(message: String, knowledge: Knowledge, topic: Topic? = null): Reply {
        val text = plain(message)
        if (text.isBlank()) return Reply(HELP, understood = false)
        memory(message, text, knowledge.notes, topic)?.let { return it }
        val reply = byDimensions(text, knowledge)
            ?: holderMaterial(message, text, knowledge)
            ?: millCutter(message, text, knowledge.millCutters)
            ?: endmill(text, knowledge.endmills)
            ?: parts(text, knowledge, topic)
            ?: hss(text, knowledge.hss)
            ?: grooving(text, knowledge.grooving, knowledge.cards.findIn(message))
            ?: speed(text, topic)
            ?: hornCode(message, knowledge.horn)
            ?: hornTask(text, knowledge.horn, topic)
            ?: family(text, knowledge.drills)
            ?: drillByDiameter(text, knowledge.drills, topic)
            ?: card(message, knowledge)
            ?: material(message, text, knowledge.materials)
            ?: thread(text, knowledge.threading)
            ?: followUp(text, knowledge, topic)
            ?: code(message, knowledge)
        // Własne zapisy użytkownika idą przed danymi z katalogów.
        val mine = knowledge.notes.filter { it.mentionedIn(message) }
        if (mine.isEmpty()) {
            return reply ?: Reply("Nie rozumiem tego pytania albo nie mam takich danych.\n\n$HELP", understood = false)
        }
        val head = mine.joinToString("\n") { "✔ Twój zapis: ${it.text}" }
        return reply?.copy(text = "$head\n\nZ katalogów:\n${reply.text}") ?: Reply(head)
    }

    // ------------------------------------------------------------ pamięć

    private val REMEMBER = Regex("""^\s*(zapamietaj|zapisz|pamietaj)\b""")
    private val FORGET = Regex("""^\s*(zapomnij|usun zapis)\b""")
    private val SPLIT = Regex(
        """\s*(?:\s(płytk\p{L}*|plytk\p{L}*|głowic\p{L}*|glowic\p{L}*|oprawk\p{L}*|gatunek|pasuje|to)\s|=|→|->)\s*[:\-]?\s*""",
        RegexOption.IGNORE_CASE,
    )

    private fun memory(message: String, text: String, notes: List<MyTool>, topic: Topic?): Reply? {
        if (Regex("""co pamietasz|moje (narzedzia|zapisy)|co zapamietales""").containsMatchIn(text)) {
            return Reply(
                if (notes.isEmpty()) "Nie mam jeszcze żadnych Twoich zapisów." else notes.joinToString("\n") { "✔ ${it.text}" },
                topic = topic,
            )
        }
        if (FORGET.containsMatchIn(text)) {
            val found = notes.filter { it.mentionedIn(message) }
            return Reply(
                if (found.isEmpty()) "Nie mam takiego zapisu." else "Który zapis usunąć?",
                found.map { Link.DeleteNote(it) }, topic,
            )
        }
        if (!REMEMBER.containsMatchIn(text)) return null
        // Zostawiamy oryginalną pisownię (wielkie litery, polskie znaki).
        val body = " " + message.trim().replaceFirst(Regex("""^\p{L}+\s*[:,]?\s*((że|ze)\s+)?""", RegexOption.IGNORE_CASE), "")
        val split = SPLIT.find(body)
        var tool = split?.let { body.substring(0, it.range.first) }.orEmpty()
        tool = tool.trim().replaceFirst(Regex("""^((do|dla|że|ze|wiertła|wiertla|wiertło|wiertlo)\s+)+""", RegexOption.IGNORE_CASE), "").trim(' ', ':', ',')
        val part = split?.let { body.substring(it.range.last + 1) }?.trim(' ', '.', ',').orEmpty()
        val word = plain(split?.groupValues?.get(1).orEmpty())
        val kind = when {
            word.startsWith("plytk") -> "płytka"
            word.startsWith("glowic") -> "głowica"
            word.startsWith("oprawk") -> "oprawka"
            word == "gatunek" -> "gatunek"
            else -> ""
        }
        // „zapamiętaj płytkę X” po pytaniu o TCAP 22 dotyczy właśnie jego.
        if (tool.isEmpty() && topic is Topic.Family && topic.size != null) tool = "${topic.name.uppercase()} ${topic.size.pl()}"
        if (tool.isEmpty() || part.isEmpty()) {
            return Reply(
                "Napisz, do czego i co mam zapamiętać, np. „zapamiętaj: TCAP 22 płytka XCMT …”.", topic = topic,
            )
        }
        val entry = MyTool(tool, kind, part)
        val old = notes.firstOrNull { MyTool.key(it.tool) == MyTool.key(tool) && it.kind == kind }
        return Reply(
            "Sprawdź i potwierdź:\n${entry.text}" + (old?.let { "\nZastąpi zapis: ${it.text}" } ?: ""),
            listOf(Link.SaveNote(entry)), topic,
        )
    }

    // ------------------------------------------------------------ płytka po wymiarach

    private val CLEARANCE = mapOf('A' to 3, 'B' to 5, 'C' to 7, 'D' to 15, 'E' to 20, 'F' to 25, 'G' to 30, 'N' to 0, 'P' to 11)
    private val NUMBER = """(\d+(?:\.\d+)?)"""

    private fun number(text: String, pattern: String) =
        Regex(pattern + """\s*$NUMBER""").find(text)?.groupValues?.get(1)?.toDoubleOrNull()

    /**
     * „Długość ostrza 16, wysokość płytki 4, promień 0,1, typ V”: szuka w katalogach wszystkich producentów.
     * Wymiary podane w przybliżeniu (16 to w katalogu 16,5–16,6, grubość 4 to 4,76 albo 3,97), więc dopuszczamy tolerancję.
     */
    private fun byDimensions(text: String, knowledge: Knowledge): Reply? {
        if (knowledge.catalog.inserts.isEmpty()) return null
        val shape = Regex("""\b(?:typ|ksztalt|rodzaj|kod)\s+([a-z])\b""").find(text)?.groupValues?.get(1)?.uppercase()?.first()
        val length = number(text, """(?:dlugosc\w*|ostrz\w*|krawedz\w*)(?:\s+(?:ostrza|krawedzi|skrawajacej|plytki))*""")
        val thickness = number(text, """(?:wysokosc|grubosc)\w*(?:\s+plytki)?""")
        val radius = number(text, """promien\w*(?:\s+naroza)?""")
        if (shape == null || listOfNotNull(length, thickness, radius).size < 2) return null
        val group = ISO_WORDS.firstOrNull { it.first.containsMatchIn(text) }?.second
        fun dim(insert: CatalogInsert, label: String) = insert.dimensions.firstOrNull { it.first == label }?.second?.toDoubleOrNull()
        val found = knowledge.catalog.inserts.filter { insert ->
            val key = Catalog.normalize(insert.code)
            if (key.firstOrNull() != shape) return@filter false
            val iso = Decoder.decode(insert.code) as? Insert
            val l = dim(insert, "Krawędź skrawająca [mm]") ?: iso?.edgeLength
            val t = dim(insert, "Grubość [mm]")
            val r = dim(insert, "Promień naroża [mm]") ?: iso?.radiusMm
            (length == null || (l != null && Math.abs(l - length) <= 1.0)) &&
                (thickness == null || (t != null && Math.abs(t - thickness) <= 0.8)) &&
                (radius == null || (r != null && Math.abs(r - radius) < 0.03)) &&
                (group == null || insert.grades.any { it.iso == group })
        }
        val wanted = listOfNotNull(
            "kształt $shape", length?.let { "krawędź ≈ ${it.pl(1)} mm" }, thickness?.let { "grubość ≈ ${it.pl(1)} mm" },
            radius?.let { "promień ${it.pl(2)} mm" }, group?.let { "materiał $it" },
        ).joinToString(", ")
        if (found.isEmpty()) return Reply("Szukam: $wanted.\nNie ma takiej płytki w wczytanych katalogach.")
        fun line(insert: CatalogInsert): String {
            val angle = Catalog.normalize(insert.code).getOrNull(1)?.let { CLEARANCE[it] }?.let { ", przyłożenie $it°" }.orEmpty()
            val grades = insert.grades.filter { group == null || it.iso == group }
            val iso = grades.map { it.iso }.distinct().filter { it.isNotEmpty() }.joinToString("")
            val names = grades.map { it.name }.distinct().take(4).joinToString(", ")
            val dims = insert.dimensions.toMap()
            val ap = dims["Głębokość skrawania ap [mm]"]?.replace('.', ',')?.let { "; ap $it" }.orEmpty()
            val f = dims["Posuw f [mm/obr]"]?.replace('.', ',')?.let { "; f $it" }.orEmpty()
            return "• ${insert.code}$angle – ${if (iso.isEmpty()) "" else "materiały $iso; "}$names$ap$f".trimEnd(' ', ';', '–')
        }
        val body = found.groupBy { it.maker }.entries.joinToString("\n") { (maker, items) ->
            "$maker:\n" + items.take(8).joinToString("\n") { line(it) } + if (items.size > 8) "\n… i ${items.size - 8} więcej" else ""
        }
        val note = "Szukanie po wymiarach jest przybliżone. Oprawka przyjmuje tylko płytki o tym samym kącie przyłożenia " +
            "(np. oprawka VC.. – 7°, więc nie VB.. 5°). Sprawdź oprawkę i katalog."
        return Reply("Szukam: $wanted.\n$body\n$note", found.take(LIMIT).map { Link.ToItem(it) })
    }

    // ------------------------------------------------------------ oprawka z katalogu + materiał

    /** Słowo z pytania -> grupa ISO. Kolejność ma znaczenie: „stal nierdzewna” przed samą „stal”. */
    private val ISO_WORDS = listOf(
        Regex("""nierdzew|kwasowk|\binox\b""") to "M",
        Regex("""hartowan""") to "H",
        Regex("""alumin|\balu\b|miedz|mosiadz|mosiez|braz\b|magnez""") to "N",
        Regex("""zeliw""") to "K",
        Regex("""tytan|inconel|hastelloy|superstop|waspaloy""") to "S",
        Regex("""\bstal""") to "P",
    )

    /** Okno 1–3 kolejnych słów, które jest początkiem cechy oprawki z katalogu (np. „S25S SVQCR-16”). */
    private fun holdersIn(message: String, catalog: Catalog): List<CatalogHolder> {
        val words = Regex("""[^\s,;:]+""").findAll(message).map { it.value }.toList()
        var best = emptyList<CatalogHolder>()
        var bestLength = 0
        for (start in words.indices) {
            for (size in 1..3) {
                if (start + size > words.size) break
                val window = words.subList(start, start + size).joinToString(" ")
                val key = Catalog.normalize(window)
                if (key.length < 6 || key.none { it.isDigit() } || key.length <= bestLength) continue
                val found = catalog.searchHolders(window).filter { Catalog.normalize(it.code).startsWith(key) }
                if (found.isNotEmpty()) { best = found; bestLength = key.length }
            }
        }
        return best
    }

    private fun holderMaterial(message: String, text: String, knowledge: Knowledge): Reply? {
        if (knowledge.catalog.isEmpty) return null
        val group = ISO_WORDS.firstOrNull { it.first.containsMatchIn(text) }?.second ?: return null
        val holders = holdersIn(message, knowledge.catalog)
        if (holders.isEmpty()) return null
        val holder = holders.first()
        val groupName = Material.entries.first { it.code == group }.title
        val all = knowledge.catalog.insertsFor(holder)
        val fitting = all.filter { insert -> insert.grades.any { it.iso == group } }
        val head = "${holder.code} (${holder.maker})" +
            (if (holder.size.isNotEmpty()) " przyjmuje płytki ${holder.size}." else ".")
        if (fitting.isEmpty()) {
            val text2 = if (all.isEmpty()) "Nie mam w danych płytek do tej oprawki."
            else "W danych nie ma płytek tej oprawki dla grupy $group ($groupName). Są ${all.size} płytek do innych materiałów – pełna lista na ekranie oprawki."
            return Reply("$head\n$text2", listOf(Link.ToItem(holder)))
        }
        fun line(insert: CatalogInsert): String {
            val grades = insert.grades.filter { it.iso == group }.joinToString(", ") { it.name }
            val dims = insert.dimensions.toMap()
            val ap = dims["Głębokość skrawania ap [mm]"]?.replace('.', ',')?.let { "; ap $it" }.orEmpty()
            val f = dims["Posuw f [mm/obr]"]?.replace('.', ',')?.let { "; f $it" }.orEmpty()
            return "• ${insert.code} – $grades$ap$f"
        }
        val special = fitting.filter { it.family.contains("alumin", ignoreCase = true) && group == "N" }
        val rest = fitting - special.toSet()
        val lines = buildList {
            if (special.isNotEmpty()) {
                add("Zrobione do aluminium:")
                addAll(special.take(10).map(::line))
                if (special.size > 10) add("… i ${special.size - 10} więcej")
            }
            if (rest.isNotEmpty()) {
                add(if (special.isNotEmpty()) "Inne z gatunkiem do tej grupy:" else "Płytki do grupy $group ($groupName):")
                addAll(rest.take(10).map(::line))
                if (rest.size > 10) add("… i ${rest.size - 10} więcej")
            }
        }
        val links = listOf<Link>(Link.ToItem(holder)) + (special + rest).take(LIMIT).map { Link.ToItem(it) }
        val footer = "Dopasowanie z płytki wzorcowej i oznaczeń ISO. Przed zamówieniem potwierdź w katalogu."
        return Reply("$head\n${lines.joinToString("\n")}\n$footer", links)
    }

    // ------------------------------------------------------------ wiertła HSS

    /** Słowo z pytania -> początki nazw materiałów na karcie HSS. */
    private val HSS_WORDS = listOf(
        "nierdzew" to "Nierdzewna", "kwasowk" to "Nierdzewna", "inox" to "Nierdzewna", "inconel" to "Inconel",
        "tytan" to "Tytan", "zeliw" to "Żeliwo", "mosiadz" to "Mosiądz", "mosiez" to "Mosiądz", "braz" to "Brąz",
        "miedz" to "Miedź", "alumin" to "Aluminium", "magnez" to "Stopy magnezu", "tworzyw" to "Tworzywa",
        "plastik" to "Tworzywa", "poliam" to "Tworzywa", "c45" to "Stal C45", "automatow" to "Stal automatowa",
        "narzedziow" to "Stal narzędziowa", "42crmo4" to "Stal stopowa do ulepszania do 1400", "hartowan" to "Stal hartowana",
        "stal" to "Stal konstrukcyjna",
    )

    private fun hss(text: String, data: HssData): Reply? {
        if (!Regex("""\bhss\b|szybkotnac""").containsMatchIn(text)) return null
        if (data.isEmpty) return Reply("Nie ma wczytanych parametrów wierteł HSS.")
        val diameter = diameter(text)
            ?: Regex("""(?:hss|wiert\w*)\D{0,12}?(\d+(?:\.\d+)?)""").find(text)?.groupValues?.get(1)?.toDoubleOrNull()
            ?: return Reply("Podaj średnicę, np. „wiertło HSS fi 10 stal”.", incomplete = true)
        val coated = Regex("""\btin\b|powlek|zlot""").containsMatchIn(text)
        val variant = data.variants.getOrElse(if (coated) 1 else 0) { data.variants.first() }
        val wanted = HSS_WORDS.firstOrNull { it.first in text }?.second
        val found = variant.materials.filter { wanted == null || it.name.startsWith(wanted) }
        // Bez nazwy materiału pokazujemy kilka typowych.
        val shown = if (wanted == null) {
            listOf("Stal konstrukcyjna do 500", "Stal C45", "Żeliwo szare do 240", "Mosiądz długowiórowy", "Brąz długowiórowy do 850")
                .mapNotNull { start -> found.firstOrNull { it.name.startsWith(start) } }
        } else {
            found.take(LIMIT)
        }
        if (shown.isEmpty()) {
            return Reply(
                "Karta nie podaje parametrów dla „${wanted?.lowercase()}” i wiertła: ${variant.name}.",
                listOf(Link.ToHss(diameter, null)),
            )
        }
        val lines = shown.mapNotNull { m ->
            data.feed(diameter, m.column)?.let { f ->
                val rpm = Calc.rpm(m.vc, diameter)
                "${m.name}:\n  vc ${m.vc.pl(0)} → ${rpm.pl(0)} obr/min, f ${f.feed.pl(3)} mm/obr " +
                    "(${Calc.feedPerMinute(f.feed, rpm).pl(0)} mm/min)"
            }
        }
        if (lines.isEmpty()) return Reply("Średnica ${diameter.pl()} jest poza tabelą HSS.")
        return Reply(
            "${variant.name}, ⌀ ${diameter.pl()}, otwór do 5×D:\n" + lines.joinToString("\n"),
            listOf(Link.ToHss(diameter, shown.first().name.takeIf { wanted != null && !coated })),
        )
    }

    // ------------------------------------------------------------ frezy palcowe

    private val ENDMILL_WORDS = Regex("""\bfrez(?:y|u|em|a|ow\w*)?\b|\bend ?mill|palcow""")

    private val STAGE_TITLES = listOf(
        "rough" to "zgrubnie (ae do 40 %, ap 2×D)",
        "semi" to "półwykańczająco (ae 10–40 %, ap 2×D)",
        "finish" to "wykańczająco (ae 5–10 %, ap do pełnej długości ostrza)",
    )

    private fun ClosedFloatingPointRange<Double>.range(decimals: Int = 0) = "${start.pl(decimals)}–${endInclusive.pl(decimals)}"

    /** Liczba piór z pytania: „4 pióra”, „dwupiórowy”, „2 zęby”. */
    private fun flutes(text: String): Int? {
        Regex("""\b(\d{1,2})\s*(?:pior|zeb|flet|z\b)""").find(text)?.groupValues?.get(1)?.toIntOrNull()?.let { return it }
        return listOf("dwu" to 2, "trzy" to 3, "cztero" to 4, "piecio" to 5, "szescio" to 6, "siedmio" to 7)
            .firstOrNull { (word, _) -> Regex("""\b$word(?:pior|zeb|flet)""").containsMatchIn(text) }?.second
    }

    /** Numer materiału z tabeli producenta dla stali nierdzewnych; inne grupy zostają bez numeru. */
    private fun stainlessNumber(text: String): Int = when {
        Regex("""martenz|\b420\b|1\.4021""").containsMatchIn(text) -> 13
        Regex("""ferryt|\b430\b|1\.4016""").containsMatchIn(text) -> 12
        else -> 14
    }

    /** Korpus frezu składanego po oznaczeniu z katalogu (np. R390-040A32-11M): dane i pasujące płytki. */
    private fun millCutter(message: String, text: String, data: MillCutters): Reply? {
        if (data.isEmpty) return null
        val tokens = message.uppercase().split(Regex("""[\s,;:()]+""")).filter { it.length >= 6 }.toSet()
        val cutter = data.cutters.firstOrNull { it.code.uppercase() in tokens } ?: return null
        val group = ISO_WORDS.firstOrNull { it.first.containsMatchIn(text) }?.second
        val number = { v: Double -> v.toString().removeSuffix(".0").replace('.', ',') }
        val facts = listOfNotNull("Ø${number(cutter.diameter)}", cutter.teeth?.let { "$it ${if (it in 2..4) "zęby" else "zębów"}" },
            cutter.depth?.let { "ap max ${number(it)} mm" }, cutter.shank?.let { "trzpień ${number(it)}" })
        val head = "${cutter.code} (${cutter.maker}, ${cutter.family}): ${facts.joinToString(", ")}."
        val all = data.insertsFor(cutter)
        if (all.isEmpty()) {
            return Reply("$head\nKatalog nie podaje rozmiaru płytki w oznaczeniu tego korpusu, więc nie dobieram płytek. Sprawdź na stronie ${cutter.page} katalogu.")
        }
        val fitting = if (group == null) all else all.filter { insert -> insert.grades.any { it.iso == group } }
        val groupName = group?.let { g -> Material.entries.first { it.code == g }.title }
        if (fitting.isEmpty()) {
            return Reply("$head\nPłytki ${all.first().size} (${all.size} szt.) nie mają w katalogu gatunku do grupy $group ($groupName).")
        }
        fun line(insert: MillInsert): String {
            val grades = insert.grades.filter { group == null || it.iso == group }
            val text2 = grades.sortedByDescending { it.first }.take(4)
                .joinToString(", ") { it.name + if (it.first) " ●" else "" }
            val radius = insert.radius?.let { "; r ${number(it)}" }.orEmpty()
            return "• ${insert.code}$radius${if (text2.isEmpty()) "" else " – $text2"}"
        }
        val title = if (group == null) "Płytki do tego korpusu:" else "Płytki do grupy $group ($groupName):"
        val shown = fitting.take(12).joinToString("\n") { line(it) }
        val more = if (fitting.size > 12) "\n… i ${fitting.size - 12} więcej" else ""
        return Reply("$head\n$title\n$shown$more\n● = pierwszy wybór producenta. Dopasowanie z oznaczenia (seria i rozmiar płytki). Przed zamówieniem potwierdź w katalogu.")
    }

    private val OPERATION_TITLES = mapOf(
        "Side milling" to "frezowanie boczne", "Slotting" to "rowek na pełną szerokość", "HSM" to "obróbka szybkościowa (HSM)",
        "General" to "dane ogólne",
    )

    /** Producenci z tabelami parametrów przy seriach (np. Morse): serie z pasującą liczbą piór i średnicą oraz ich parametry. */
    private fun otherMakers(out: StringBuilder, data: Endmills, group: String, diameter: Double?, wantedFlutes: Int?) {
        val candidates = data.tools.filter { t ->
            val table = t.table ?: return@filter false
            table.rows.any { it.iso == group } && (diameter == null || Math.abs(t.diameter - diameter) < 0.01) &&
                (wantedFlutes == null || t.flutes == wantedFlutes) &&
                (group == "N" || !Regex("""alumin|non-ferrous""", RegexOption.IGNORE_CASE).containsMatchIn(t.description))
        }
        if (candidates.isEmpty()) return
        val byTable = candidates.groupBy { it.table!! }
        for ((table, tools) in byTable.entries.take(4)) {
            val flutes = tools.map { it.flutes }.distinct().sorted()
            out.append("\n\n${table.maker}, ${table.series.joinToString(" · ")} (${flutes.joinToString("/")} ${if (flutes.all { it in 2..4 }) "pióra" else "piór"}):")
            for (row in table.rows.filter { it.iso == group }.take(4)) {
                val fz = diameter?.let { row.fzFor(it) }
                val speed = if (fz != null && diameter != null) {
                    val low = Calc.rpm(row.vc.start, diameter)
                    val high = Calc.rpm(row.vc.endInclusive, diameter)
                    val z = wantedFlutes ?: flutes.singleOrNull()
                    "vc ${row.vc.range()} m/min, fz ${fz.range(3)} mm/ząb → ${low.pl(0)}–${high.pl(0)} obr/min" +
                        (z?.let { ", vf ${(fz.start * it * low).pl(0)}–${(fz.endInclusive * it * high).pl(0)} mm/min" }.orEmpty())
                } else {
                    "vc ${row.vc.range()} m/min, fz " + row.fz.entries.joinToString("; ") { (b, v) -> "⌀${b.split('-').let { p -> if (p.size == 2 && p[0] == p[1]) p[0] else b }}: ${v.range(3)}" } + " mm/ząb"
                }
                out.append("\n• ${OPERATION_TITLES[row.operation] ?: row.operation} (${row.material}): $speed (str. ${row.page})")
            }
            for (t in tools.take(3)) {
                val details = listOfNotNull("${t.flutes} ${if (t.flutes < 5) "pióra" else "piór"}", t.cutLength?.let { "ap ${it.pl()}" },
                    t.length?.let { "L ${it.pl()}" }, t.radius?.takeIf { it > 0 }?.let { "R ${it.pl(2)}" }, t.shank?.let { "chwyt ${it.pl()}" })
                out.append("\n  – ${t.code}: ⌀${t.diameter.pl()}, ${details.joinToString(", ")} (str. ${t.page})")
            }
            if (tools.size > 3) out.append("\n  … i ${tools.size - 3} więcej w tej serii")
        }
        if (byTable.size > 4) out.append("\n… i ${byTable.size - 4} serii więcej")
    }

    private fun endmill(text: String, data: Endmills): Reply? {
        if (!ENDMILL_WORDS.containsMatchIn(text) || "gwint" in text || "tarcz" in text) return null
        if (data.isEmpty) {
            return Reply("Nie mam wczytanych danych frezów. Pobierz najnowsze dane: Ustawienia → Aktualizacja danych (katalog Iscar, frezy monolityczne).")
        }
        val group = ISO_WORDS.firstOrNull { it.first.containsMatchIn(text) }?.second
            ?: return Reply("Z jakiego materiału ma być obróbka? Np. „frez do nierdzewki fi 10” albo „frez do aluminium fi 8”.", incomplete = true)
        val diameter = diameter(text) ?: Regex("""(\d+(?:\.\d+)?)\s*mm""").find(text)?.groupValues?.get(1)?.toDoubleOrNull()
            ?: Regex("""frez\w*\D{0,25}?(\d+(?:\.\d+)?)""").find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        val wantedFlutes = flutes(text)
        val no = if (group == "M") stainlessNumber(text) else null
        val groupName = Material.entries.first { it.code == group }.title
        val stages = when {
            Regex("""zgrub""").containsMatchIn(text) -> listOf("rough")
            Regex("""polwykoncz|\bsemi""").containsMatchIn(text) -> listOf("semi")
            Regex("""wykoncz|wykancz|na czysto|finish""").containsMatchIn(text) -> listOf("finish")
            else -> listOf("rough", "semi", "finish")
        }

        // Frezy zalecane przez producenta dla tej grupy, w kolejności wyboru.
        val recommended = stages.associateWith { stage ->
            data.priorities.filter { it.iso == group && it.rank(stage) != null }.sortedBy { it.rank(stage) }.take(3)
        }
        fun flutesOf(name: String) = data.tools.filter { data.belongsTo(it, name) }.map { it.flutes }.distinct().sorted()
        fun flutesText(name: String) = flutesOf(name).takeIf { it.isNotEmpty() }
            ?.let { " (${it.joinToString("/")} ${if (it.all { n -> n in 2..4 }) "pióra" else "piór"})" }.orEmpty()
        val families = recommended.values.flatten().map { it.tool }.distinct()
        val best = recommended[stages.first()]?.firstOrNull()?.let { flutesOf(it.tool).firstOrNull() }
        // Posuw minutowy liczymy dla liczby piór, którą producent zaleca; inną tylko wtedy, gdy jest wśród zalecanych.
        val z = wantedFlutes?.takeIf { w -> families.isEmpty() || families.any { w in flutesOf(it) } } ?: best

        val out = StringBuilder("Frez monolityczny z węglika, materiał: $groupName ($group).")
        if (no != null) {
            val label = data.materials.firstOrNull { it.no == no }?.name
            if (label != null) out.append("\nPrzyjmuję: $label. Dla innej napisz np. „martenzytyczna” albo „ferrytyczna”.")
        }
        fun speedLine(vc: ClosedFloatingPointRange<Double>, fz: ClosedFloatingPointRange<Double>, d: Double?): String {
            var line = "vc ${vc.range()} m/min, fz ${fz.range(3)} mm/ząb"
            if (d != null) {
                val nLow = Calc.rpm(vc.start, d)
                val nHigh = Calc.rpm(vc.endInclusive, d)
                line += " → ${nLow.pl(0)}–${nHigh.pl(0)} obr/min"
                if (z != null) line += ", vf ${(fz.start * z * nLow).pl(0)}–${(fz.endInclusive * z * nHigh).pl(0)} mm/min ($z ${if (z < 5) "pióra" else "piór"})"
            }
            return line
        }
        val rows = data.guide.filter { it.iso == group && (no == null || it.covers(no)) && it.stage in stages }
        if (rows.isNotEmpty()) {
            out.append("\n\nParametry z przewodnika producenta (gatunki IC900/IC608):")
            val shown = if (no == null && rows.map { it.group }.distinct().size > 3 && stages.size > 1) rows.filter { it.stage == "semi" } else rows
            for ((stage, title) in STAGE_TITLES) {
                for (row in shown.filter { it.stage == stage }) {
                    val head = (if (no == null) "grupa ${row.group}: " else "") + title
                    val band = diameter?.let { row.band(it) }
                    if (band != null) {
                        out.append("\n• $head\n  ${speedLine(row.vc, row.fz.getValue(band), diameter)}")
                    } else {
                        val bands = row.fz.entries.sortedBy { it.key }.joinToString("; ") { (b, fz) ->
                            "⌀${if (b == 6) "6–8" else if (b == 10) "10–12" else "16–20"}: ${fz.range(3)}"
                        }
                        out.append("\n• $head\n  vc ${row.vc.range()} m/min, fz $bands mm/ząb")
                    }
                    row.vcCoated?.let { out.append("\n  dla gatunków IC902/903/702: vc ${it.range()} m/min") }
                }
            }
            if (diameter == null) out.append("\n\nPodaj średnicę (np. fi 10), to policzę obroty i posuw. Tabela obejmuje ⌀6–20.")
            else if (rows.first().band(diameter) == null) out.append("\n\n⌀${diameter.pl()} jest poza tabelą przewodnika (6–20 mm), więc poniżej tylko parametry startowe.")
        }
        val start = data.materials.filter { it.iso == group && (no == null || it.no == no) }
        if (start.isNotEmpty() && (rows.isEmpty() || (diameter != null && rows.first().band(diameter) == null))) {
            out.append("\n\nParametry startowe producenta (fz jako ułamek średnicy):")
            for (m in start.take(4)) {
                val fz = diameter?.let { d -> " = ${(m.fz.start * d).pl(3)}–${(m.fz.endInclusive * d).pl(3)} mm/ząb" }.orEmpty()
                out.append("\n• ${m.name}: vc ${m.vc.range()} m/min, fz ${m.fz.range(3)}×D$fz")
            }
        }

        if (families.isNotEmpty()) {
            out.append("\n\nZalecane frezy dla tej grupy (producent, pierwszy = najlepszy):")
            for ((stage, title) in STAGE_TITLES) {
                val list = recommended[stage].orEmpty()
                if (list.isNotEmpty()) out.append("\n• ${title.substringBefore(" (")}: " + list.joinToString(", ") { it.tool + flutesText(it.tool) })
            }
        }

        // Pytanie o konkretną liczbę piór, której producent do tej grupy nie poleca.
        if (wantedFlutes != null && families.isNotEmpty() && families.none { wantedFlutes in flutesOf(it) }) {
            val own = data.tools.filter {
                it.table == null && it.flutes == wantedFlutes && (diameter == null || Math.abs(it.diameter - diameter) < 0.01) &&
                    (group == "N" || !Regex("""alumin|non-ferrous""", RegexOption.IGNORE_CASE).containsMatchIn(it.description))
            }
            out.append("\n\nUwaga: wśród frezów zalecanych przez Iscar do tej grupy nie ma frezów z $wantedFlutes piórami.")
            if (own.isEmpty()) {
                out.append(" W katalogu Iscar nie ma też takiego freza${diameter?.let { " ⌀${it.pl()}" }.orEmpty()}.")
            } else {
                out.append(" W katalogu Iscar są $wantedFlutes-piórowe (bez tych opisanych do aluminium), ale bez wskazania tej grupy materiałów:")
                for (t in own.distinctBy { it.description }.take(5)) {
                    out.append("\n• ${t.code} (str. ${t.page}): ${t.description.take(100)}")
                }
                out.append("\nLiczby powyżej dotyczą frezów zalecanych. Dla $wantedFlutes piór nie mam wartości z katalogu dla tej grupy – sprawdź kartę narzędzia.")
            }
        }

        if (diameter != null) {
            val wanted = data.tools.filter { t -> Math.abs(t.diameter - diameter) < 0.01 && families.any { data.belongsTo(t, it) } }
                .filter { wantedFlutes == null || it.flutes == wantedFlutes }
            if (wanted.isNotEmpty()) {
                out.append("\n\nZalecane frezy ⌀${diameter.pl()} z katalogu (${data.source.substringBefore(" –")}, numer strony = strona PDF):")
                for (t in wanted.take(6)) {
                    val details = listOfNotNull("${t.flutes} ${if (t.flutes < 5) "pióra" else "piór"}", t.cutLength?.let { "ap ${it.pl()}" },
                        t.length?.let { "L ${it.pl()}" }, t.radius?.takeIf { it > 0 }?.let { "R ${it.pl(2)}" },
                        t.shank?.let { "chwyt ${it.pl()}" }, t.grades.takeIf { it.isNotEmpty() }?.joinToString("/"), t.fz?.let { "fz ${it.replace('.', ',')}" })
                    out.append("\n• ${t.code} – ${details.joinToString(", ")} (str. ${t.page})")
                }
                if (wanted.size > 6) out.append("\n… i ${wanted.size - 6} więcej")
            } else if (families.isNotEmpty()) {
                out.append("\n\nW katalogu Iscar nie ma zalecanego freza ⌀${diameter.pl()}${wantedFlutes?.let { " z $it piórami" }.orEmpty()}.")
            }
        }
        otherMakers(out, data, group, diameter, wantedFlutes)
        out.append("\n\nWartości startowe z katalogów producentów. Dopasuj do sztywności maszyny i mocowania, zacznij od dolnych wartości.")
        return Reply(out.toString())
    }

    // ------------------------------------------------------------ odcinanie i rowki (T-Clamp)

    /** Oznaczenie rodziny T-Clamp i ewentualny rozmiar, np. „tdc 2”, „tter/l 2020-2”. */
    private val GROOVE_CODE = Regex(
        """\b(sfc|sfj|sfgb|sfer|sftb|td[a-z]{1,3}|ts[acgj]|tg[a-z]{1,4}|tt(?:er|ir|fr|fpr|fir|ser|sir)|tc(?:er|fr|aer))""" +
            """(?:/l)?(?:-tb)?(?![a-z])(?:\s*[- ]?\s*(\d[\d.]*(?:[a-z]*-[\w.]+)*[a-z]*(?:/[a-z]+)?))?""",
    )

    /** Słowo z pytania -> numery materiałów w tabelach prędkości. */
    private val GROOVE_WORDS = listOf(
        "kwasowk" to listOf(14), "austenit" to listOf(14), "nierdzew" to listOf(14, 12), "inox" to listOf(14, 12),
        "zeliw" to listOf(15, 17), "tytan" to listOf(37, 36), "inconel" to listOf(33, 34), "c45" to listOf(2, 3),
        "alumin" to listOf(21, 22), "mosiadz" to listOf(27), "42crmo4" to listOf(6, 7), "stal" to listOf(1, 2, 6),
    )

    private fun grooving(asked: String, data: Grooving, material: MaterialCard?): Reply? {
        if (data.isEmpty) return null
        // Gatunek bywa pisany z odstępem: „TT 9080”.
        val text = asked.replace(Regex("""\btt\s+(?=\d{4}\b)"""), "tt")
        val match = GROOVE_CODE.find(text) ?: return null
        val family = match.groupValues[1].uppercase()
        val size = match.groupValues[2].uppercase()
        // Rodziny oprawek mają w katalogu dopisek „/L” albo „-TB”, więc porównujemy sam początek.
        val holders = data.holders.filter { holder ->
            holder.family.substringBefore('/').substringBefore('-') == family &&
                (size.isEmpty() || Grooving.normalize(size) in Grooving.normalize(holder.code.substringAfter(' ')))
        }
        val inserts = data.inserts.filter { it.family == family }.let { all ->
            if (size.isEmpty()) all else data.search(all, family + size)
        }
        val insert = inserts.firstOrNull { Grooving.normalize(it.code) == Grooving.normalize(family + size) }
            ?: inserts.singleOrNull()
        if (insert != null) return grooveInsert(text, data, insert, material)
        val found: List<GrooveTool> = inserts.ifEmpty { holders }
        if (found.isEmpty()) return null
        val what = if (inserts.isEmpty()) "listwy i oprawki" else "płytki"
        return Reply(
            "TaeguTec $family – $what: ${found.size}. Wybierz albo dopisz rozmiar.",
            found.take(LIMIT).map { Link.ToGroove(it) },
        )
    }

    private fun grooveInsert(text: String, data: Grooving, insert: GrooveInsert, material: MaterialCard?): Reply {
        val asked = when {
            Regex("""czolow|wewnetrz|w otworze""").containsMatchIn(text) -> GrooveOperation.FACE
            "rowek" in text || "rowk" in text || "toczen" in text -> GrooveOperation.GROOVING
            "odcin" in text || "odciec" in text -> GrooveOperation.PARTING
            else -> null
        }
        val lines = mutableListOf("${insert.code} (TaeguTec), gniazdo ${insert.seat}.")
        insert.feed?.let { lines += "Posuw ${it.text()} mm/obr." }
        insert.turnFeed?.let { lines += "Toczenie: posuw ${it.text()} mm/obr." }
        val named = Regex("""\b(tt\d{4}|ct3000|k10|kp300|tb2015)\b""").find(text)?.value?.uppercase()
        if (named != null && named !in insert.grades) {
            lines += "Katalog nie wymienia tej płytki w gatunku $named (są: ${insert.grades.joinToString(", ")})."
        }
        if (asked != null && asked !in insert.operations) {
            lines += "Katalog nie przewiduje tej płytki do: ${asked.title.lowercase()}."
        }
        val operation = asked?.takeIf { it in insert.operations } ?: insert.operations.firstOrNull()
        val table = operation?.let { data.speedsFor(insert, it) }
        // Przy nieznanym gatunku z pytania nie podstawiamy po cichu innego.
        val grade = if (named != null) named.takeIf { it in insert.grades }
        else "TT9080".takeIf { it in insert.grades } ?: insert.grades.firstOrNull()
        // Karta materiału ma pierwszeństwo; bez przypisanej grupy nie podajemy prędkości „na oko”.
        val fromCard = material?.states?.mapNotNull { it.groups[insert.maker]?.toIntOrNull() }?.distinct()
        material?.let {
            lines += if (fromCard.isNullOrEmpty()) {
                "${it.name}: nie mam dla tego materiału grupy w tabelach, więc nie podaję prędkości."
            } else {
                "${it.name} – grupy ${fromCard.joinToString(", ")} (moje przyporządkowanie, stany w karcie materiału)."
            }
            it.states.filter { state -> insert.maker !in state.groups }.takeIf { _ -> !fromCard.isNullOrEmpty() }
                ?.forEach { state -> lines += "Stan „${state.title}” (${state.hardness}): tych prędkości nie stosuj." }
        }
        if (table != null && grade != null && fromCard?.isEmpty() != true) {
            val wanted = fromCard ?: GROOVE_WORDS.firstOrNull { it.first in text }?.second ?: listOf(2, 6, 14)
            val rows = wanted.mapNotNull { n -> table.materials.firstOrNull { it.number == n && grade in it.speeds } }
            if (rows.isEmpty()) {
                lines += "Katalog nie podaje prędkości dla $grade w tym materiale (${table.operation.title.lowercase()})."
            } else {
                lines += "${table.operation.title}, $grade:"
                rows.forEach { lines += "• ${it.name}: vc ${it.speeds.getValue(grade).text(0)} m/min" }
            }
        }
        lines += "Pasujące listwy i oprawki: ${data.holdersFor(insert).size} – pełna lista na ekranie płytki."
        val links = listOfNotNull(Link.ToGroove(insert), material?.let { Link.ToMaterial(it.aliases.first()) })
        return Reply(lines.joinToString("\n"), links)
    }

    // ------------------------------------------------------------ części mocujące

    private val PARTS_WORDS = Regex("""srub|czesci|klucz|podkladk|docisk|mocowan|mocujac|dzwigni|kolek|kolk|torx|imbus""")
    private val FITS_WHAT = Regex("""do czego|gdzie pasuje|w czym""")

    /** Słowa pytania, które nie są częścią cechy narzędzia. */
    private val PARTS_NOISE = Regex(
        """(?<![\w.\-])(srub\w*|czesc\w*|klucz\w*|podkladk\w*|docisk\w*|mocowan\w*|mocujac\w*|dzwigni\w*|kolek|kolk\w*|torx\w*|""" +
            """imbus\w*|jak\w*|ktor\w*|potrzeb\w*|szukam|mam|daj|podaj|pokaz|do|dla|od|na|w|we|z|i|a|to|co|za|czego|czym|gdzie|""" +
            """pasuj\w*|noz\w*|oprawk\w*|wytaczak\w*|wiert\w*|plytk\w*|tego|tej|nim|akko|iscar\w*|horn\w*|kennametal\w*)(?![\w.\-])""",
    )

    private fun parts(text: String, knowledge: Knowledge, topic: Topic?): Reply? {
        val asksParts = PARTS_WORDS.containsMatchIn(text)
        val asksWhat = FITS_WHAT.containsMatchIn(text)
        if (!asksParts && !asksWhat) return null
        val parts = knowledge.parts
        val rest = text.replace(PARTS_NOISE, " ").replace(Regex("""\s+"""), " ").trim(' ', '?', '.', ',', ':')
        // „do czego pasuje …” bez znanej części to zwykłe pytanie o płytki, nie o śrubki.
        if (!asksParts && parts.usedBy(rest).isEmpty()) return null
        if (parts.isEmpty) return Reply("Nie ma wczytanych danych o częściach mocujących.")
        val maker = listOf("Akko", "Iscar", "Horn", "Kennametal").firstOrNull { it.lowercase() in text }

        // Dopytanie „a śrubka?” po znalezionym narzędziu.
        if (rest.isEmpty()) {
            val tools = (topic as? Topic.Tools)?.let { t -> t.drills.map { it.maker to it.code } + t.horn.map { "Horn" to it.code } }
                .orEmpty()
            val found = tools.flatMap { (m, code) -> parts.forTool(m, code) }
            return if (found.isEmpty()) {
                Reply("Do którego narzędzia? Podaj cechę, np. „śrubka do MCLNR 2525M12”.", topic = topic, incomplete = true)
            } else {
                describeParts(found, topic, found.first().tool)
            }
        }

        // Wiertło po producencie i średnicy, np. „śrubka do akko 25”.
        val diameter = Regex("""^(?:fi\s*|ø\s*)?(\d+(?:\.\d+)?)$""").find(rest)?.groupValues?.get(1)?.toDoubleOrNull()
        if (diameter != null && (maker != null || "wiert" in text)) {
            val found = knowledge.drills.items
                .filter { (maker == null || it.maker == maker) && it.diameter != null && kotlin.math.abs(it.diameter - diameter) < 0.005 }
                .flatMap { parts.forTool(it.maker, it.code) }
            if (found.isNotEmpty()) return describeParts(found, topic, found.first().tool)
        }
        val tools = parts.searchTools(rest).filter { maker == null || it.maker == maker }
        if (tools.isNotEmpty() && !asksWhat) return describeParts(tools, topic, rest.uppercase())
        val users = parts.usedBy(rest).filter { maker == null || it.maker == maker }
        if (users.isNotEmpty()) {
            val key = Parts.normalize(rest)
            val roles = users.flatMap { it.parts }.filter { Parts.normalize(it.code).startsWith(key) }
                .map { "${it.role} ${it.code}" }.distinct().take(3)
            val names = users.map { "${it.tool} (${it.maker})" }.distinct()
            val list = names.take(LIMIT).joinToString("\n") + if (names.size > LIMIT) "\n…" else ""
            return Reply(
                "${roles.joinToString("; ")} – narzędzia w danych: ${names.size}\n$list",
                listOf(Link.ToParts(rest.uppercase())), topic,
            )
        }
        if (tools.isNotEmpty()) return describeParts(tools, topic, rest.uppercase())
        return Reply(
            "Nie mam w danych części dla „${rest.uppercase()}”. Podaj cechę wybitą na narzędziu.", topic = topic, incomplete = true,
        )
    }

    /** Narzędzia o tym samym komplecie części pokazujemy razem. */
    private fun describeParts(found: List<PartsEntry>, topic: Topic?, query: String): Reply {
        val groups = found.groupBy { it.maker to it.parts }.entries.toList()
        val blocks = groups.take(3).joinToString("\n\n") { (key, entries) ->
            val names = entries.map { it.tool }.distinct()
            val head = names.take(3).joinToString(", ") + if (names.size > 3) " i ${names.size - 3} innych" else ""
            "$head (${key.first}):\n" + key.second.joinToString("\n") { "• ${it.role}: ${it.code}" }
        }
        val more = if (groups.size > 3) "\n\nZestawów części jest ${groups.size} – podaj dokładniejszą cechę." else ""
        return Reply(blocks + more, listOf(Link.ToParts(query)), topic)
    }

    // ------------------------------------------------------------ dopytania

    private fun followUp(text: String, knowledge: Knowledge, topic: Topic?): Reply? {
        topic ?: return null
        val wantsHolder = "oprawk" in text
        val wantsPart = wantsHolder || Regex("""plytk|glowic|korpus|do tego|co pasuje""").containsMatchIn(text)
        return when (topic) {
            is Topic.Grooving -> if (wantsHolder) {
                val found = knowledge.horn.find(HornQuery(topic.task, topic.bore, topic.width.takeIf { topic.task.usesWidth }, topic.depth))
                partsOfHorn(found.take(3), knowledge.horn, topic)
            } else {
                hornTask(text, knowledge.horn, topic, followUp = true)
            }
            is Topic.Drilling -> if (wantsPart) {
                describe(knowledge.drills.find(topic.query), knowledge.drills).copy(topic = topic)
            } else {
                drillByDiameter(text, knowledge.drills, topic, followUp = true)
            }
            is Topic.Family -> {
                val size = Regex("""^\s*(?:a\s+|i\s+)?(?:fi\s*|ø\s*|⌀\s*)?(\d+(?:\.\d+)?)\s*\??\s*$""").find(text)?.groupValues?.get(1)
                if (size != null) {
                    family("${topic.name} $size", knowledge.drills)
                } else if (wantsPart && topic.size != null) {
                    family("${topic.name} ${topic.size.pl().replace(',', '.')}", knowledge.drills)
                } else {
                    null
                }
            }
            is Topic.Speed -> speed(text, topic, followUp = true)
            is Topic.Tools -> when {
                !wantsPart -> null
                topic.horn.isNotEmpty() -> partsOfHorn(topic.horn.take(3), knowledge.horn, topic)
                topic.drills.isNotEmpty() -> describe(topic.drills, knowledge.drills)
                else -> null
            }
        }
    }

    private fun partsOfHorn(tools: List<HornTool>, horn: Horn, topic: Topic): Reply? {
        if (tools.isEmpty()) return null
        val lines = tools.map { tool ->
            val matching = horn.matching(tool)
            val title = if (tool.isHolder) "płytki" else "oprawki"
            "${tool.code} → $title: " + matching.take(LIMIT).joinToString(", ") { it.code }.ifEmpty { "brak w danych" } +
                if (matching.size > LIMIT) " i ${matching.size - LIMIT} innych" else ""
        }
        val links = tools.flatMap { horn.matching(it).take(3) }.distinct().map { Link.ToHorn(it) }
        return Reply(lines.joinToString("\n"), links, topic)
    }

    /** Czy tekst jest poleceniem zapisu lub usunięcia pamięci. */
    fun changesMemory(message: String): Boolean {
        val text = plain(message)
        return REMEMBER.containsMatchIn(text) || FORGET.containsMatchIn(text)
    }

    /** Małe litery bez polskich znaków, przecinek dziesiętny jako kropka. */
    fun plain(text: String): String = text.lowercase()
        .map { "acelnoszz".getOrElse("ąćęłńóśźż".indexOf(it)) { _ -> it } }.joinToString("")
        .replace(Regex("""(\d),(\d)"""), "$1.$2")
        // Autokorekta klawiatury zamienia warsztatowe „fi” na „ci” albo „co”.
        .replace(Regex("""\b(ci|co) (?=\d)"""), "fi ")

    private fun speed(text: String, topic: Topic?, followUp: Boolean = false): Reply? {
        if (!followUp && "obrot" !in text) return null
        val newVc = Regex("""vc\s*=?\s*(\d+(?:\.\d+)?)""").find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        val newD = diameter(text)
        if (followUp && newVc == null && newD == null) return null
        val old = topic as? Topic.Speed
        val vc = newVc ?: old?.vc
        val d = newD ?: old?.diameter
        if (vc == null || d == null || vc <= 0 || d <= 0) {
            return Reply(
                "Do obrotów potrzebuję prędkości i średnicy, np. „obroty vc 180 fi 50”.", topic = Topic.Speed(vc, d), incomplete = true,
            )
        }
        return Reply(
            "Dla vc ${vc.pl()} m/min i ⌀ ${d.pl()} mm: n = ${Calc.rpm(vc, d).pl(0)} obr/min.", topic = Topic.Speed(vc, d),
        )
    }

    /** Numer Horna ma kropki, np. R105.2108.003.0.2 albo B105.0016.01. */
    private fun hornCode(message: String, horn: Horn): Reply? {
        val code = Regex("""[A-Za-z]{0,4}\d{2,3}\.[A-Za-z0-9.]{3,}""").find(message)?.value ?: return null
        val found = horn.search(code.trimEnd('.'))
        if (found.isEmpty()) return null
        val lines = found.take(3).map { tool ->
            val matching = horn.matching(tool)
            val title = if (tool.isHolder) "płytki" else "oprawki"
            "${tool.code} → $title: " + matching.take(LIMIT).joinToString(", ") { it.code }.ifEmpty { "brak w danych" } +
                if (matching.size > LIMIT) " i ${matching.size - LIMIT} innych" else ""
        }
        val links = found.take(3).flatMap { listOf(it) + horn.matching(it).take(3) }.distinct()
        return Reply(lines.joinToString("\n"), links.map { Link.ToHorn(it) }, Topic.Tools(horn = found.take(3)))
    }

    /** Rowek, podcięcie albo gwint w otworze, np. „kanałek w otworze 12 szerokość 2”. */
    private fun hornTask(text: String, horn: Horn, topic: Topic?, followUp: Boolean = false): Reply? {
        val groove = Regex("""rowek|rowk|kanalek|kanalk""").containsMatchIn(text)
        val undercut = Regex("""podci""").containsMatchIn(text)
        if (!followUp && !groove && !undercut && "horn" !in text) return null
        if (horn.isEmpty) return Reply("Nie ma wczytanych danych Horn.")
        val old = topic as? Topic.Grooving
        val named = when {
            undercut -> HornTask.UNDERCUT
            "czol" in text -> HornTask.FACE
            "promien" in text -> HornTask.RADIUS_GROOVE
            "gwint" in text -> HornTask.THREAD
            groove -> HornTask.GROOVE
            else -> null
        }
        fun value(pattern: String) = Regex(pattern).find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        val newBore = value("""(?:otwor\w*|srednic\w*|fi|ø|⌀)\s*(?:fi|ø|⌀)?\s*(\d+(?:\.\d+)?)""")
        val newWidth = value("""(?:szer\w*\.?|\bw\s*=?)\s*(\d+(?:\.\d+)?)""")
        val newDepth = value("""(?:glebok\w*|gleb\.?)\s*(\d+(?:\.\d+)?)""")
        // Dopytanie musi coś zmieniać, inaczej to inny temat.
        if (followUp && named == null && newBore == null && newWidth == null && newDepth == null) return null
        val task = named ?: old?.task ?: HornTask.GROOVE
        val bore = newBore ?: old?.bore
            ?: return Reply("Podaj średnicę otworu, np. „rowek w otworze 12 szerokość 2”.", incomplete = true)
        val width = newWidth ?: old?.width
        val depth = newDepth ?: old?.depth
        val remembered = Topic.Grooving(task, bore, width, depth)
        val query = HornQuery(task, bore, width.takeIf { task.usesWidth }, depth)
        val found = horn.find(query)
        val conditions = "${task.title.lowercase()}, otwór ⌀ ${bore.pl()}" +
            (query.width?.let { ", szerokość ${it.pl()}" } ?: "") + (depth?.let { ", głębokość ${it.pl()}" } ?: "")
        if (found.isEmpty()) {
            val widths = horn.widths(query)
            return Reply(
                "Brak płytki Horn Supermini/Mini: $conditions." +
                    if (widths.isEmpty()) "" else " Dostępne szerokości: ${widths.joinToString("; ") { it.pl() }}.",
                topic = remembered,
            )
        }
        val list = found.take(LIMIT).joinToString("\n") { tool ->
            tool.code + " – otwór od ${tool.minBore?.pl()}" + (tool.width?.let { ", w ${it.pl()}" } ?: "") +
                (tool.maxDepth?.let { ", do ${it.pl()} głęb." } ?: "")
        }
        val missing = if (task.usesWidth && width == null) "\nPodaj szerokość, żeby zawęzić wybór." else ""
        return Reply(
            "Horn: ${found.size} płytek ($conditions):\n$list$missing",
            found.take(LIMIT).map { Link.ToHorn(it) }, remembered,
        )
    }

    private fun diameter(text: String): Double? =
        Regex("""(?:fi|ø|⌀|srednic\w*)\s*(\d+(?:\.\d+)?)""").find(text)?.groupValues?.get(1)?.toDoubleOrNull()

    /** Litery na początku oznaczenia, np. TCAP, SCD, SOMT. */
    private fun prefix(code: String) = code.takeWhile { it.isLetter() }.lowercase()

    /** Pytanie o konkretną rodzinę, np. „tcap 25 albo 22” lub „płytki somt 09”. */
    private fun family(text: String, drills: Drills): Reply? {
        val families = drills.items.map { prefix(it.code) }.filter { it.length >= 2 }.toSet()
        // Wiertła składane Akko noszą nazwę ATUM, a w warsztacie mówi się po prostu „akko”.
        val joined = text.replace("t-cap", "tcap").replace("t cap", "tcap")
            .let { if ("atum" in families) it.replace(Regex("""\bakko(\s+atum)?\b"""), "atum") else it }
        val words = Regex("""[a-z]+""").findAll(joined).map { it.value }.toList()
        val name = words.firstOrNull { it in families && it !in setOf("do", "na", "fi") }
            ?: if ("tcap" in words) "tcap" else return null
        // Pełna cecha (np. „DCN 080-012”) trafia wprost do wyszukiwania.
        val exact = Regex("""$name\s*\d[0-9a-z]*[-.][0-9a-z\-.]+""").find(joined)?.value
        if (exact != null) {
            val found = drills.search(exact)
            if (found.isNotEmpty()) return describe(found, drills)
        }
        val members = drills.items.filter { prefix(it.code) == name }
        if (members.isEmpty()) return Reply("Nie mam w danych rodziny ${name.uppercase()}. Wczytaj dane o wiertłach w Katalogu.")
        val after = joined.substringAfter(name)
        // Płytki i głowice szukamy po początku rozmiaru, np. „somt 09”.
        if (members.all { it.kind == DrillKind.INSERT || it.kind == DrillKind.HEAD }) {
            val size = Regex("""^\s*(\d[0-9t]*)""").find(after)?.groupValues?.get(1)
            val found = members.filter { size == null || Catalog.normalize(it.code).drop(name.length).startsWith(size.uppercase()) }
            return if (found.isEmpty()) {
                Reply("Nie znalazłem ${name.uppercase()} $size w danych.", topic = Topic.Family(name, null))
            } else {
                describe(found, drills)
            }
        }
        // „3xd” to krotność głębokości, nie średnica.
        val times = Regex("""\b([2-9])\s*x\s*d\b""")
        val ratio = times.find(after)?.groupValues?.get(1)
        val sizes = Regex("""\d+(?:\.\d+)?""").findAll(after.replace(times, " ")).mapNotNull { it.value.toDoubleOrNull() }
            .filter { it in 3.0..200.0 }.distinct().take(3).toList()
        val available = members.mapNotNull { it.diameter }.distinct().sorted()
        if (sizes.isEmpty()) {
            return Reply(
                "Podaj średnicę. W danych dla ${name.uppercase()} mam: ${available.take(40).joinToString("; ") { it.pl() }}.",
                topic = Topic.Family(name, null),
            )
        }
        val parts = mutableListOf<String>()
        val links = mutableListOf<Link>()
        for (size in sizes) {
            val all = members.filter { it.diameter != null && kotlin.math.abs(it.diameter - size) < 0.005 }
            // Krotność porównujemy z głębokością, bo każdy producent zapisuje ją w oznaczeniu inaczej.
            val found = all.filter {
                ratio == null || kotlin.math.abs((it.depth ?: 0.0) - ratio.toDouble() * size) <= DEPTH_TOLERANCE
            }.ifEmpty { all }
            if (found.isEmpty()) {
                val near = available.sortedBy { kotlin.math.abs(it - size) }.take(2).sorted()
                parts += "${name.uppercase()} ${size.pl()}: nie ma takiego rozmiaru w danych. Najbliższe: " +
                    "${near.joinToString(" i ") { it.pl() }}. Sprawdź cechę na narzędziu."
                continue
            }
            val reply = describe(found, drills)
            parts += reply.text
            links += reply.links
        }
        return Reply(parts.joinToString("\n\n"), links.distinct(), Topic.Family(name, sizes.last()))
    }

    /** Opis znalezionych narzędzi wraz z pasującymi częściami albo korpusami. */
    private fun describe(found: List<Drill>, drills: Drills): Reply {
        val links = mutableListOf<Link>()
        val lines = mutableListOf<String>()
        for (drill in found.take(LIMIT)) {
            links += Link.ToDrill(drill)
            val matching = drills.matching(drill)
            val title = when (drill.kind) {
                DrillKind.SOLID -> null
                DrillKind.HEAD_BODY -> "głowice"
                DrillKind.INSERT_BODY -> "płytki"
                else -> "korpusy"
            }
            lines += when {
                title == null -> "${drill.code}: wiertło z pełnego węglika" + (drill.depth?.let { ", głębokość ${it.pl(1)} mm" } ?: "")
                matching.isEmpty() -> "${drill.code}: nie mam w danych informacji, jakie $title pasują."
                else -> "${drill.code} → $title: " + matching.take(LIMIT).joinToString(", ") { it.code } +
                    if (matching.size > LIMIT) " i ${matching.size - LIMIT} innych" else ""
            }
            links += matching.take(LIMIT).map { Link.ToDrill(it) }
        }
        if (found.size > LIMIT) lines += "Pasujących narzędzi jest ${found.size}; pokazuję $LIMIT."
        val cautions = (found.take(LIMIT) + links.filterIsInstance<Link.ToDrill>().map { it.drill })
            .map { it.caution }.filter { it.isNotEmpty() }.distinct()
        return Reply((lines + cautions.map { "⚠ $it" }).joinToString("\n"), links.distinct(), Topic.Tools(drills = found.take(LIMIT)))
    }

    private fun drillByDiameter(text: String, drills: Drills, topic: Topic?, followUp: Boolean = false): Reply? {
        if (!followUp && "wiert" !in text) return null
        val old = (topic as? Topic.Drilling)?.query
        val named = diameter(text) ?: Regex("""wiert\w*\D{0,15}?(\d+(?:\.\d+)?)""").find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        val newKind = when {
            "glowic" in text -> DrillKind.HEAD_BODY
            "plytk" in text || "skladan" in text -> DrillKind.INSERT_BODY
            "wegli" in text || "vhm" in text || "peln" in text -> DrillKind.SOLID
            else -> null
        }
        val newCoolant = when {
            Regex("""bez\s+(chlodz|kanal)""").containsMatchIn(text) -> false
            Regex("""chlodz|kanal|drazon""").containsMatchIn(text) -> true
            else -> null
        }
        val length = Regex("""(?:glebok\w*|dlugosc\w*|dl\.?|l\s*=)\s*(\d+(?:\.\d+)?)""").find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        val ratio = Regex("""(\d+(?:\.\d+)?)\s*x\s*d\b""").find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        if (followUp && named == null && newKind == null && newCoolant == null && length == null && ratio == null) return null
        val diameter = named ?: old?.diameter
            ?: return Reply("Podaj średnicę wiertła, np. „wiertło fi 8 z chłodzeniem”.", incomplete = true)
        if (drills.isEmpty) return Reply("Nie ma wczytanych danych o wiertłach.")
        val query = DrillQuery(
            kind = newKind ?: old?.kind ?: DrillKind.SOLID,
            diameter = diameter,
            minDepth = length ?: ratio?.let { it * diameter } ?: old?.minDepth,
            coolant = newCoolant ?: old?.coolant,
        )
        val found = drills.find(query)
        val conditions = "⌀ ${diameter.pl()}, ${query.kind.title.lowercase()}" +
            (query.coolant?.let { if (it) ", z kanałami" else ", bez kanałów" } ?: "") +
            (query.minDepth?.let { ", głębokość od ${it.pl(1)} mm" } ?: "")
        if (found.isEmpty()) {
            val near = drills.nearbyDiameters(query)
            return Reply(
                "Brak wiertła: $conditions." + if (near.isEmpty()) "" else " Średnice w pobliżu: ${near.joinToString("; ") { it.pl() }}.",
                topic = Topic.Drilling(query),
            )
        }
        val list = found.take(LIMIT).joinToString("\n") { d ->
            d.code + (d.depth?.let { " – głęb. ${it.pl(1)} mm" } ?: "")
        }
        return Reply(
            "Znalazłem ${found.size} ($conditions):\n$list", found.take(LIMIT).map { Link.ToDrill(it) }, Topic.Drilling(query),
        )
    }

    private fun material(message: String, text: String, materials: Materials): Reply? {
        val number = Regex("""\b\d\.\d{4}\b""").find(text)?.value
        val asked = Regex("""(?:material\w*|stal\w*|gatunek stali)\s+([a-z0-9.\-]{2,}(?:\s\d+)?)""").find(text)?.groupValues?.get(1)
        // Nazwy handlowe stopów wystarczą same, np. „Inconel 625”.
        val trade = Regex("""\b(inconel|hastelloy|haynes|monel|nimonic|waspaloy)\s*(?:alloy\s*)?([a-z]?-?\d{1,4}[a-z]?)\b""")
            .find(text)?.let { "${it.groupValues[1]} ${it.groupValues[2]}" }
        val query = number ?: trade ?: asked ?: return null
        if (materials.isEmpty) return Reply("Nie ma wczytanej listy materiałów.")
        val found = materials.search(query)
        if (found.isEmpty()) return Reply("Nie ma „$query” na liście materiałów. To nie znaczy, że taki materiał nie istnieje.")
        val groups = found.take(LIMIT).distinctBy { it.group }.joinToString("\n") {
            "${it.title} → grupa ${it.group} (${kennametalGroupName(it.group) ?: it.material.title})"
        }
        val note = if (found.map { it.group }.distinct().size > 1) "\nKilka grup – wybierz według twardości." else ""
        return Reply(groups + note, listOf(Link.ToMaterial(query)))
    }

    /** Gatunki pokazywane w odpowiedzi asystenta: te, po które tu najczęściej sięgamy. */
    private val CARD_GRADES = mapOf("TaeguTec" to listOf("TT8125B", "TT9225", "TT9080"))

    private fun card(message: String, knowledge: Knowledge): Reply? {
        val card = knowledge.cards.findIn(message) ?: return null
        val states = card.states.joinToString("\n") { state ->
            val head = "• ${state.title}: ${state.hardness}"
            val speeds = CARD_GRADES.mapNotNull { (maker, grades) ->
                val group = state.groups[maker] ?: return@mapNotNull null
                val turning = grades.firstNotNullOfOrNull { grade ->
                    knowledge.speeds.rows.firstOrNull { it.maker == maker && it.group == group && it.grade == grade }
                }?.let { "toczenie ${it.grade} vc ${it.text}" }
                val parting = knowledge.grooving.speeds
                    .firstOrNull { it.maker == maker && it.operation == GrooveOperation.PARTING }
                    ?.materials?.firstOrNull { it.number.toString() == group }?.speeds?.get("TT9080")
                    ?.let { "odcinanie TT9080 vc ${it.text(0)} m/min" }
                listOfNotNull(turning, parting).takeIf { it.isNotEmpty() }?.joinToString("; ", "\n  $maker: ")
            }.joinToString("")
            "$head$speeds\n  ${state.note}"
        }
        val assigned = if (card.assigned.isEmpty()) "" else "\n${card.assigned}"
        return Reply(
            "${card.name}\n$states$assigned\nSkład, uwagi i źródła są w karcie.",
            listOf(Link.ToMaterial(card.aliases.first())),
        )
    }

    private fun thread(text: String, data: ThreadData): Reply? {
        val m = Regex("""\bm\s?(\d+(?:\.\d+)?)(?:\s*x\s*(\d+(?:\.\d+)?))?\b""").find(text) ?: return null
        val major = m.groupValues[1].toDouble()
        val pitch = m.groupValues[2].toDoubleOrNull()
        val spec = if (pitch == null) Threads.coarse.firstOrNull { it.major == major }
        else if (major > 2 * pitch) Threads.fine(major, pitch) else null
        spec ?: return null
        val internal = "wewn" in text || "otwor" in text
        val insert = Threads.insertFor(spec, internal, "lew" in text).insert
        val passes = data.infeedFor(spec, internal)?.takeIf { it.caution.isEmpty() }?.let {
            "\nPrzejścia wg katalogu (${if (internal) "wewnętrzny" else "zewnętrzny"}): ${it.passes.size}, " +
                "głębokość ${it.total.pl(3)} mm, dosuwy: ${it.passes.joinToString("; ") { step -> step.pl(3) }}"
        }.orEmpty()
        return Reply(
            "${spec.name}: skok ${spec.pitch.pl(3)} mm, wiertło pod gwintownik ok. ${spec.tapDrill.pl()} mm.\n" +
                "Płytka do gwintu ${if (internal) "wewnętrznego" else "zewnętrznego"}: ${insert?.code ?: "brak standardowej"}" +
                passes,
            listOfNotNull(insert?.let { Link.ToDecoder(it.code) }),
        )
    }

    /** Cecha narzędzia: katalog, wiertła, a na końcu sam dekoder ISO. */
    private fun code(message: String, knowledge: Knowledge): Reply? {
        val candidates = listOf(message.trim()) +
            Regex("""[A-Za-z]{2,}[ \-]?\d[A-Za-z0-9 .\-]*""").findAll(message).map { it.value.trim() }
        for (candidate in candidates) {
            if (Catalog.normalize(candidate).length < 4 || candidate.none { it.isDigit() }) continue
            val drills = knowledge.drills.search(candidate)
            if (drills.isNotEmpty()) return describe(drills, knowledge.drills)
            val items: List<CatalogItem> =
                knowledge.catalog.searchHolders(candidate) + knowledge.catalog.searchInserts(candidate)
            val decoded = Decoder.decode(candidate)
            if (items.isNotEmpty() || decoded != null) {
                val links = listOfNotNull(decoded?.let { Link.ToDecoder(it.code) }) + items.take(LIMIT).map { Link.ToItem(it) }
                val summary = decoded?.details?.take(5)?.joinToString("\n") { "${it.first}: ${it.second}" }
                    ?: "W katalogu pasuje ${items.size} pozycji."
                return Reply(summary, links)
            }
        }
        return null
    }
}
