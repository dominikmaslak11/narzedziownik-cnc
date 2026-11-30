package pl.narzedziownik.cnc.domain

/** Rozpoznana cecha narzędzia. */
sealed interface Designation {
    val code: String
    /** Pary „co to jest” – „wartość” do pokazania na ekranie. */
    val details: List<Pair<String, String>>
}

data class Insert(
    val shape: Shape,
    val clearance: Char,
    val tolerance: Char,
    val fixing: Char,
    val size: String,
    val thickness: String,
    val radius: String?,
    /** Oznaczenia po części ISO (łamacz, gatunek) – zależą od producenta. */
    val suffix: String,
) : Designation {
    override val code = "${shape.code}$clearance$tolerance$fixing $size$thickness${radius.orEmpty()}"
    val negative get() = clearance == 'N'
    val inscribedCircle: Double?
        get() = if (shape == Shape.R) size.toDoubleOrNull() else SIZES[shape]?.get(size)?.first
    val edgeLength: Double? get() = SIZES[shape]?.get(size)?.second
    val radiusMm: Double? get() = radius?.let { RADII[it] }

    /** Zwykle dostępna liczba ostrzy; null dla płytek okrągłych. */
    val cuttingEdges: Int?
        get() = if (shape == Shape.R) null
        else shape.corners * if (negative && fixing in "AGFN") 2 else 1

    override val details: List<Pair<String, String>>
        get() = buildList {
            add("Rodzaj" to "Płytka do toczenia/frezowania (ISO 1832)")
            add("Kształt (${shape.code})" to shape.title)
            add("Kąt przyłożenia ($clearance)" to clearanceText(clearance))
            add("Tolerancja" to TOLERANCE.getValue(tolerance))
            add("Otwór i łamacz ($fixing)" to FIXING.getValue(fixing).text)
            if (shape == Shape.R) {
                add("Średnica (kod ${this@Insert.size})" to (inscribedCircle?.let { "ok. ${it.pl()} mm" } ?: "nieznana"))
            } else {
                add("Krawędź skrawająca (kod ${this@Insert.size})" to (edgeLength?.let { "${it.pl()} mm" } ?: "sprawdź w katalogu"))
                inscribedCircle?.let { add("Okrąg wpisany" to "${it.pl(3)} mm") }
            }
            add("Grubość (kod $thickness)" to (THICKNESS[thickness]?.let { "${it.pl()} mm" } ?: "sprawdź w katalogu"))
            if (radius != null) {
                add("Promień naroża (kod $radius)" to (radiusMm?.let { "${it.pl()} mm" } ?: "kod specjalny"))
            }
            cuttingEdges?.let { add("Liczba ostrzy (zwykle)" to "$it") }
            add("Zastosowanie kształtu" to shape.use)
            if (suffix.isNotEmpty()) add("Oznaczenie producenta" to "$suffix (łamacz/gatunek – sprawdź w katalogu)")
        }
}

enum class Clamp(val code: Char, val text: String, val holes: Set<Hole>) {
    C('C', "docisk od góry", setOf(Hole.NONE)),
    D('D', "docisk od góry i przez otwór", setOf(Hole.CYLINDRICAL)),
    M('M', "docisk od góry i kołek w otworze", setOf(Hole.CYLINDRICAL)),
    P('P', "dźwignia w otworze", setOf(Hole.CYLINDRICAL)),
    S('S', "śruba przez otwór", setOf(Hole.COUNTERSUNK)),
    W('W', "klin", setOf(Hole.CYLINDRICAL));

    companion object {
        fun of(code: Char) = entries.firstOrNull { it.code == code }
    }
}

/** Kąt przystawienia / typ oprawki (3. litera). */
val STYLES: Map<Char, String> = mapOf(
    'A' to "90°", 'B' to "75°", 'C' to "90° (czołowo)", 'D' to "45°", 'E' to "60°", 'F' to "90° (czołowo)",
    'G' to "90°", 'H' to "107,5°", 'J' to "93°", 'K' to "75° (czołowo)", 'L' to "95°", 'M' to "50°",
    'N' to "63°", 'P' to "117,5°", 'Q' to "107,5° (czołowo)", 'R' to "75°", 'S' to "45°", 'T' to "60°",
    'U' to "93° (czołowo)", 'V' to "72,5°", 'W' to "60° (czołowo)", 'Y' to "85° (czołowo)",
)

val TOOL_LENGTHS: Map<Char, Int> = mapOf(
    'A' to 32, 'B' to 40, 'C' to 50, 'D' to 60, 'E' to 70, 'F' to 80, 'G' to 90, 'H' to 100, 'J' to 110,
    'K' to 125, 'L' to 140, 'M' to 150, 'N' to 160, 'P' to 170, 'Q' to 180, 'R' to 200, 'S' to 250,
    'T' to 300, 'U' to 350, 'V' to 400, 'W' to 450, 'Y' to 500,
)

val BAR_MATERIALS: Map<Char, String> = mapOf(
    'S' to "stalowy", 'A' to "stalowy z chłodzeniem wewnętrznym", 'C' to "węglikowy ze stalową głowicą",
    'E' to "węglikowy z chłodzeniem wewnętrznym",
)

private fun handText(hand: Char) = when (hand) {
    'R' -> "prawy"
    'L' -> "lewy"
    else -> "neutralny"
}

/** Nóż tokarski (ISO 5608) albo wytaczak (ISO 6261, gdy [bar] nie jest null). */
data class Holder(
    override val code: String,
    val clamp: Clamp,
    val shape: Shape,
    val style: Char,
    val clearance: Char,
    val hand: Char,
    val size: String,
    val shank: Pair<Int, Int>?,
    val bar: Pair<Char, Int>?,
    val length: Char,
) : Designation {
    override val details: List<Pair<String, String>>
        get() = buildList {
            add("Rodzaj" to if (bar == null) "Nóż tokarski zewnętrzny (ISO 5608)" else "Wytaczak (ISO 6261)")
            bar?.let { (material, diameter) ->
                add("Trzonek ($material)" to BAR_MATERIALS.getValue(material))
                add("Średnica wytaczaka" to "$diameter mm")
            }
            add("Mocowanie (${clamp.code})" to clamp.text)
            add("Kształt płytki (${shape.code})" to shape.title)
            add("Kąt przystawienia ($style)" to STYLES.getValue(style))
            add("Kąt przyłożenia płytki ($clearance)" to clearanceText(clearance))
            add("Kierunek ($hand)" to handText(hand))
            shank?.let { add("Przekrój trzonka" to "${it.first} × ${it.second} mm") }
            add("Długość ($length)" to "${TOOL_LENGTHS.getValue(length)} mm")
            val edge = SIZES[shape]?.get(this@Holder.size)?.let { " – krawędź ${it.second.pl()} mm" }.orEmpty()
            add("Rozmiar płytki (kod)" to "${this@Holder.size}$edge")
        }
}

/** Płytka do gwintów w popularnym zapisie, np. 16ER 1.5 ISO. To nie jest zapis ISO 1832. */
data class ThreadInsert(
    val size: Int,
    val internal: Boolean,
    val leftHand: Boolean,
    val profile: String,
) : Designation {
    override val code = "$size${if (internal) 'I' else 'E'}${if (leftHand) 'L' else 'R'} $profile".trim()
    override val details: List<Pair<String, String>>
        get() = buildList {
            add("Rodzaj" to "Płytka do gwintów (zapis zwyczajowy producentów)")
            add("Rozmiar ${this@ThreadInsert.size}" to "okrąg wpisany ${THREAD_INSERT_IC.getValue(this@ThreadInsert.size).pl(3)} mm")
            add("Gwint" to if (internal) "wewnętrzny (I)" else "zewnętrzny (E)")
            add("Kierunek" to if (leftHand) "lewy (L)" else "prawy (R)")
            if (profile.isNotEmpty()) add("Profil" to describeProfile(profile))
        }
}

val THREAD_INSERT_IC = mapOf(11 to 6.35, 16 to 9.525, 22 to 12.7, 27 to 15.875)

private fun describeProfile(profile: String): String {
    val partial = Regex("""(AG|A|G|N)(55|60)""").matchEntire(profile.replace(" ", ""))
    if (partial != null) {
        val (range, angle) = partial.destructured
        val pitches = when (range) {
            "A" -> "0,5–1,5 mm (48–16 zw./cal)"
            "G" -> "1,75–3,0 mm (14–8 zw./cal)"
            "AG" -> "0,5–3,0 mm (48–8 zw./cal)"
            else -> "3,5–5,0 mm (7–5 zw./cal)"
        }
        return "niepełny, $angle°, typowy zakres skoków $pitches"
    }
    return "$profile (skok i norma; profil pełny)"
}

object Decoder {
    private const val SHAPES = "([A-Z])"
    private val THREAD = Regex("""(11|16|22|27)\s*([EI])\s*([RL])\s*(.*)""")
    private val HOLDER = Regex("""([CDMPSW])$SHAPES([A-Z])([A-Z])([RLN])(\d{2})(\d{2})([A-Y])(\d{2}).*""")
    private val BAR = Regex("""([ACES])(\d{2})([A-Y])([CDMPSW])$SHAPES([A-Z])([A-Z])([RLN])(\d{2}).*""")
    private val INSERT = Regex("""$SHAPES([A-Z])([A-Z])([A-Z])[\s-]*(\d{2})\s*(T\d|\d{2})(?:\s*(005|M0|\d{2}))?(.*)""")

    /** Zwraca rozpoznaną cechę albo null, gdy tekst nie pasuje do obsługiwanych zapisów. */
    fun decode(input: String): Designation? {
        val text = input.trim().uppercase().replace(',', '.')
        val compact = text.replace(Regex("""[\s\-]"""), "")
        return thread(text) ?: holder(compact) ?: bar(compact) ?: insert(text)
    }

    private fun thread(text: String): ThreadInsert? {
        val m = THREAD.matchEntire(text) ?: return null
        val (size, side, hand, profile) = m.destructured
        return ThreadInsert(size.toInt(), side == "I", hand == "L", profile.trim())
    }

    private fun holder(text: String): Holder? {
        val g = HOLDER.matchEntire(text)?.groupValues ?: return null
        val clamp = Clamp.of(g[1][0]) ?: return null
        val shape = Shape.of(g[2][0]) ?: return null
        val style = g[3][0]
        val clearance = g[4][0]
        val length = g[8][0]
        if (style !in STYLES || clearance !in CLEARANCE || length !in TOOL_LENGTHS) return null
        return Holder(
            code = "${g[1]}${g[2]}${g[3]}${g[4]}${g[5]} ${g[6]}${g[7]}${g[8]}${g[9]}",
            clamp = clamp, shape = shape, style = style, clearance = clearance, hand = g[5][0],
            size = g[9], shank = g[6].toInt() to g[7].toInt(), bar = null, length = length,
        )
    }

    private fun bar(text: String): Holder? {
        val g = BAR.matchEntire(text)?.groupValues ?: return null
        val length = g[3][0]
        val clamp = Clamp.of(g[4][0]) ?: return null
        val shape = Shape.of(g[5][0]) ?: return null
        val style = g[6][0]
        val clearance = g[7][0]
        if (style !in STYLES || clearance !in CLEARANCE || length !in TOOL_LENGTHS) return null
        return Holder(
            code = "${g[1]}${g[2]}${g[3]}-${g[4]}${g[5]}${g[6]}${g[7]}${g[8]}${g[9]}",
            clamp = clamp, shape = shape, style = style, clearance = clearance, hand = g[8][0],
            size = g[9], shank = null, bar = g[1][0] to g[2].toInt(), length = length,
        )
    }

    private fun insert(text: String): Insert? {
        val g = INSERT.matchEntire(text)?.groupValues ?: return null
        val shape = Shape.of(g[1][0]) ?: return null
        val clearance = g[2][0]
        val tolerance = g[3][0]
        val fixing = g[4][0]
        if (clearance !in CLEARANCE || tolerance !in TOLERANCE || fixing !in FIXING) return null
        return Insert(
            shape, clearance, tolerance, fixing, size = g[5], thickness = g[6],
            radius = g[7].ifEmpty { null }, suffix = g[8].trim(' ', '-'),
        )
    }
}

object Matching {
    /** Powody, dla których płytka nie pasuje do oprawki; pusta lista = zgodne wg ISO. */
    fun problems(holder: Holder, insert: Insert): List<String> = buildList {
        if (holder.shape != insert.shape) add("Kształt: oprawka ${holder.shape.code}, płytka ${insert.shape.code}")
        if (holder.clearance != insert.clearance) add("Kąt przyłożenia: oprawka ${holder.clearance}, płytka ${insert.clearance}")
        if (holder.size != insert.size) add("Rozmiar: oprawka ${holder.size}, płytka ${insert.size}")
        val hole = FIXING.getValue(insert.fixing).hole
        if (hole != Hole.SPECIAL && hole !in holder.clamp.holes) {
            add("Mocowanie: ${holder.clamp.text} nie pasuje do płytki typu ${insert.fixing} (${FIXING.getValue(insert.fixing).text})")
        }
    }

    /** Najczęstsze grubości płytek dla danego kształtu i rozmiaru. */
    private val USUAL_THICKNESS = mapOf(
        "C06" to "02", "C09" to "T3", "C12" to "04", "C16" to "06", "C19" to "06",
        "D07" to "02", "D11" to "T3", "D15" to "06",
        "V11" to "03", "V16" to "04",
        "W06" to "04", "W08" to "04",
        "T11" to "02", "T16" to "T3", "S09" to "T3", "S12" to "04",
    )

    /** Przykładowe płytki do oprawki. Grubość trzeba potwierdzić w katalogu. */
    fun insertsFor(holder: Holder): List<String> {
        var thickness = USUAL_THICKNESS["${holder.shape.code}${holder.size}"] ?: "??"
        // Negatywowe płytki T16 i S09 mają inną grubość niż pozytywowe.
        if (holder.clearance == 'N') {
            if (holder.shape == Shape.T && holder.size == "16") thickness = "04"
            if (holder.shape == Shape.S && holder.size == "09") thickness = "03"
            if (holder.shape == Shape.D && holder.size == "11") thickness = "04"
        }
        val types = when {
            Hole.COUNTERSUNK in holder.clamp.holes -> listOf("MT", "GT", "MW")
            Hole.CYLINDRICAL in holder.clamp.holes -> listOf("MG", "MM", "MA")
            else -> listOf("GN", "MR")
        }
        return types.map { "${holder.shape.code}${holder.clearance}$it ${holder.size}$thickness" }
    }

    private val EXTERNAL = mapOf(
        Shape.C to listOf("L", "B", "F", "G"), Shape.D to listOf("J", "H", "N", "V"),
        Shape.V to listOf("J", "V", "H"), Shape.W to listOf("L"),
        Shape.T to listOf("J", "G", "F"), Shape.S to listOf("S", "B", "D", "K"),
        Shape.R to listOf("G", "D"),
    )
    private val BORING = mapOf(
        Shape.C to listOf("L", "F"), Shape.D to listOf("U", "Q"), Shape.V to listOf("U", "Q"),
        Shape.W to listOf("L"), Shape.T to listOf("F", "U"), Shape.S to listOf("K"),
    )

    /** Rodziny oprawek wg ISO pasujące do płytki: litery mocowania, kształtu, kąta i przyłożenia. */
    fun holdersFor(insert: Insert, boring: Boolean): List<String> {
        val hole = FIXING.getValue(insert.fixing).hole
        val clamps = Clamp.entries.filter { hole in it.holes && it != Clamp.W }
        val styles = (if (boring) BORING else EXTERNAL)[insert.shape].orEmpty()
        return clamps.flatMap { clamp ->
            styles.map { style ->
                "${clamp.code}${insert.shape.code}$style${insert.clearance} (${STYLES.getValue(style[0])}) rozmiar ${insert.size}"
            }
        }
    }
}
