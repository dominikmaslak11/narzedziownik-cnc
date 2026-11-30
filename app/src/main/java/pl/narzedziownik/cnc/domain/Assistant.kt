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

    data class ToDecoder(val code: String) : Link {
        override val label get() = "Dekoduj $code"
    }

    data class ToMaterial(val query: String) : Link {
        override val label get() = "Materiał $query – szczegóły"
    }
}

data class Reply(val text: String, val links: List<Link> = emptyList())

data class Knowledge(
    val drills: Drills,
    val catalog: Catalog,
    val materials: Materials,
    val horn: Horn = Horn.EMPTY,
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
        "• materiał 1.4301\n" +
        "• gwint M20\n" +
        "• obroty vc 180 fi 50\n" +
        "• CNMG 120408"

    private const val LIMIT = 6

    fun answer(message: String, knowledge: Knowledge): Reply {
        val text = plain(message)
        if (text.isBlank()) return Reply(HELP)
        return speed(text)
            ?: hornCode(message, knowledge.horn)
            ?: hornTask(text, knowledge.horn)
            ?: family(text, knowledge.drills)
            ?: drillByDiameter(text, knowledge.drills)
            ?: material(message, text, knowledge.materials)
            ?: thread(text)
            ?: code(message, knowledge)
            ?: Reply("Nie rozumiem tego pytania albo nie mam takich danych.\n\n$HELP")
    }

    /** Małe litery bez polskich znaków, przecinek dziesiętny jako kropka. */
    fun plain(text: String): String = text.lowercase()
        .map { "acelnoszz".getOrElse("ąćęłńóśźż".indexOf(it)) { _ -> it } }.joinToString("")
        .replace(Regex("""(\d),(\d)"""), "$1.$2")

    private fun speed(text: String): Reply? {
        if ("obrot" !in text) return null
        val vc = Regex("""vc\s*=?\s*(\d+(?:\.\d+)?)""").find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        val d = diameter(text)
        if (vc == null || d == null || vc <= 0 || d <= 0) {
            return Reply("Do obrotów potrzebuję prędkości i średnicy, np. „obroty vc 180 fi 50”.")
        }
        return Reply("Dla vc ${vc.pl()} m/min i ⌀ ${d.pl()} mm: n = ${Calc.rpm(vc, d).pl(0)} obr/min.")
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
        return Reply(lines.joinToString("\n"), links.map { Link.ToHorn(it) })
    }

    /** Rowek, podcięcie albo gwint w otworze, np. „kanałek w otworze 12 szerokość 2”. */
    private fun hornTask(text: String, horn: Horn): Reply? {
        val groove = Regex("""rowek|rowk|kanalek|kanalk""").containsMatchIn(text)
        val undercut = Regex("""podci""").containsMatchIn(text)
        if (!groove && !undercut && "horn" !in text) return null
        if (horn.isEmpty) return Reply("Nie ma wczytanych danych Horn.")
        val task = when {
            undercut -> HornTask.UNDERCUT
            "czol" in text -> HornTask.FACE
            "promien" in text -> HornTask.RADIUS_GROOVE
            "gwint" in text -> HornTask.THREAD
            else -> HornTask.GROOVE
        }
        fun value(pattern: String) = Regex(pattern).find(text)?.groupValues?.get(1)?.toDoubleOrNull()
        val bore = value("""(?:otwor\w*|srednic\w*|fi|ø|⌀)\s*(?:fi|ø|⌀)?\s*(\d+(?:\.\d+)?)""")
            ?: return Reply("Podaj średnicę otworu, np. „rowek w otworze 12 szerokość 2”.")
        val width = value("""(?:szer\w*\.?|\bw\s*=?)\s*(\d+(?:\.\d+)?)""")
        val depth = value("""(?:glebok\w*|gleb\.?)\s*(\d+(?:\.\d+)?)""")
        val query = HornQuery(task, bore, width.takeIf { task.usesWidth }, depth)
        val found = horn.find(query)
        val conditions = "${task.title.lowercase()}, otwór ⌀ ${bore.pl()}" +
            (query.width?.let { ", szerokość ${it.pl()}" } ?: "") + (depth?.let { ", głębokość ${it.pl()}" } ?: "")
        if (found.isEmpty()) {
            val widths = horn.widths(query)
            return Reply(
                "Brak płytki Horn Supermini/Mini: $conditions." +
                    if (widths.isEmpty()) "" else " Dostępne szerokości: ${widths.joinToString("; ") { it.pl() }}.",
            )
        }
        val list = found.take(LIMIT).joinToString("\n") { tool ->
            tool.code + " – otwór od ${tool.minBore?.pl()}" + (tool.width?.let { ", w ${it.pl()}" } ?: "") +
                (tool.maxDepth?.let { ", do ${it.pl()} głęb." } ?: "")
        }
        val missing = if (task.usesWidth && width == null) "\nPodaj szerokość, żeby zawęzić wybór." else ""
        return Reply("Horn: ${found.size} płytek ($conditions):\n$list$missing", found.take(LIMIT).map { Link.ToHorn(it) })
    }

    private fun diameter(text: String): Double? =
        Regex("""(?:fi|ø|⌀|srednic\w*)\s*(\d+(?:\.\d+)?)""").find(text)?.groupValues?.get(1)?.toDoubleOrNull()

    /** Litery na początku oznaczenia, np. TCAP, SCD, SOMT. */
    private fun prefix(code: String) = code.takeWhile { it.isLetter() }.lowercase()

    /** Pytanie o konkretną rodzinę, np. „tcap 25 albo 22” lub „płytki somt 09”. */
    private fun family(text: String, drills: Drills): Reply? {
        val families = drills.items.map { prefix(it.code) }.filter { it.length >= 2 }.toSet()
        val joined = text.replace("t-cap", "tcap").replace("t cap", "tcap")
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
            return if (found.isEmpty()) Reply("Nie znalazłem ${name.uppercase()} $size w danych.") else describe(found, drills)
        }
        val sizes = Regex("""\d+(?:\.\d+)?""").findAll(after).mapNotNull { it.value.toDoubleOrNull() }
            .filter { it in 3.0..200.0 }.distinct().take(3).toList()
        val available = members.mapNotNull { it.diameter }.distinct().sorted()
        if (sizes.isEmpty()) {
            return Reply(
                "Podaj średnicę. W danych dla ${name.uppercase()} mam: ${available.take(40).joinToString("; ") { it.pl() }}.",
            )
        }
        val parts = mutableListOf<String>()
        val links = mutableListOf<Link>()
        for (size in sizes) {
            val found = members.filter { it.diameter != null && kotlin.math.abs(it.diameter - size) < 0.005 }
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
        return Reply(parts.joinToString("\n\n"), links.distinct())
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
        return Reply((lines + cautions.map { "⚠ $it" }).joinToString("\n"), links.distinct())
    }

    private fun drillByDiameter(text: String, drills: Drills): Reply? {
        if ("wiert" !in text) return null
        val diameter = diameter(text) ?: Regex("""wiert\w*\D{0,15}?(\d+(?:\.\d+)?)""").find(text)?.groupValues?.get(1)?.toDoubleOrNull()
            ?: return Reply("Podaj średnicę wiertła, np. „wiertło fi 8 z chłodzeniem”.")
        if (drills.isEmpty) return Reply("Nie ma wczytanych danych o wiertłach.")
        val kind = when {
            "glowic" in text -> DrillKind.HEAD_BODY
            "plytk" in text || "skladan" in text -> DrillKind.INSERT_BODY
            else -> DrillKind.SOLID
        }
        val coolant = when {
            Regex("""bez\s+(chlodz|kanal)""").containsMatchIn(text) -> false
            Regex("""chlodz|kanal|drazon""").containsMatchIn(text) -> true
            else -> null
        }
        val depth = Regex("""(?:glebok\w*|dlugosc\w*|dl\.?|l\s*=)\s*(\d+(?:\.\d+)?)""").find(text)?.groupValues?.get(1)?.toDoubleOrNull()
            ?: Regex("""(\d+(?:\.\d+)?)\s*x\s*d\b""").find(text)?.groupValues?.get(1)?.toDoubleOrNull()?.let { it * diameter }
        val query = DrillQuery(kind, diameter, depth, coolant)
        val found = drills.find(query)
        val conditions = "⌀ ${diameter.pl()}, ${kind.title.lowercase()}" +
            (coolant?.let { if (it) ", z kanałami" else ", bez kanałów" } ?: "") + (depth?.let { ", głębokość od ${it.pl(1)} mm" } ?: "")
        if (found.isEmpty()) {
            val near = drills.nearbyDiameters(query)
            return Reply(
                "Brak wiertła: $conditions." + if (near.isEmpty()) "" else " Średnice w pobliżu: ${near.joinToString("; ") { it.pl() }}.",
            )
        }
        val list = found.take(LIMIT).joinToString("\n") { d ->
            "${d.code}" + (d.depth?.let { " – głęb. ${it.pl(1)} mm" } ?: "")
        }
        return Reply("Znalazłem ${found.size} ($conditions):\n$list", found.take(LIMIT).map { Link.ToDrill(it) })
    }

    private fun material(message: String, text: String, materials: Materials): Reply? {
        val number = Regex("""\b\d\.\d{4}\b""").find(text)?.value
        val asked = Regex("""(?:material\w*|stal\w*|gatunek stali)\s+([a-z0-9.\-]{2,}(?:\s\d+)?)""").find(text)?.groupValues?.get(1)
        val query = number ?: asked ?: return null
        if (materials.isEmpty) return Reply("Nie ma wczytanej listy materiałów.")
        val found = materials.search(query)
        if (found.isEmpty()) return Reply("Nie ma „$query” na liście materiałów. To nie znaczy, że taki materiał nie istnieje.")
        val groups = found.take(LIMIT).distinctBy { it.group }.joinToString("\n") {
            "${it.title} → grupa ${it.group} (${kennametalGroupName(it.group) ?: it.material.title})"
        }
        val note = if (found.map { it.group }.distinct().size > 1) "\nKilka grup – wybierz według twardości." else ""
        return Reply(groups + note, listOf(Link.ToMaterial(query)))
    }

    private fun thread(text: String): Reply? {
        val m = Regex("""\bm\s?(\d+(?:\.\d+)?)(?:\s*x\s*(\d+(?:\.\d+)?))?\b""").find(text) ?: return null
        val major = m.groupValues[1].toDouble()
        val pitch = m.groupValues[2].toDoubleOrNull()
        val spec = if (pitch == null) Threads.coarse.firstOrNull { it.major == major }
        else if (major > 2 * pitch) Threads.fine(major, pitch) else null
        spec ?: return null
        val internal = "wewn" in text || "otwor" in text
        val insert = Threads.insertFor(spec, internal, "lew" in text).insert
        return Reply(
            "${spec.name}: skok ${spec.pitch.pl(3)} mm, wiertło pod gwintownik ok. ${spec.tapDrill.pl()} mm.\n" +
                "Płytka do gwintu ${if (internal) "wewnętrznego" else "zewnętrznego"}: ${insert?.code ?: "brak standardowej"}",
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
