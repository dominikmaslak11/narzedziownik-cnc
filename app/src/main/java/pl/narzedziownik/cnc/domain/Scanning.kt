package pl.narzedziownik.cnc.domain

/** Wyszukuje cechy narzędzi w tekście odczytanym z etykiety albo kodu. */
object LabelReader {
    // Aparat myli zero z literą O, więc w polach liczbowych przyjmujemy obie.
    private const val N = "[0-9O]"

    private val PATTERNS = listOf(
        // Płytka ISO: wymagamy promienia, żeby nie łapać przypadkowych napisów.
        Regex("""(?<![A-Z0-9])([A-Z]{4})[ -]?($N{2}) ?(T$N|$N{2}) ?($N{2})(?!$N)((?:-[A-Z0-9]{1,6})?)"""),
        // Nóż zewnętrzny
        Regex("""(?<![A-Z0-9])([CDMPSW][A-Z]{3}[RLN])[ -]?($N{4}) ?([A-Y]) ?($N{2})(?!$N)"""),
        // Wytaczak
        Regex("""(?<![A-Z0-9])([ACES])($N{2}[A-Y])[ -]{0,3}([CDMPSW][A-Z]{3}[RLN]) ?($N{2})(?!$N)"""),
        // Płytka do gwintów
        Regex(
            """(?<![A-Z0-9])((?:11|16|22|27) ?[EI] ?[RL]) ?((?:AG|A|G|N) ?(?:55|60)|[0-9]{1,2}(?:[.,][0-9]{1,2})? ?(?:ISO|UN|W))(?![A-Z0-9])""",
        ),
    )

    /** Zwraca rozpoznane cechy (kod z dopiskiem producenta), bez powtórzeń. */
    fun find(text: String): List<String> = text.uppercase().lines().flatMap { line ->
        PATTERNS.flatMapIndexed { index, pattern ->
            pattern.findAll(line).mapNotNull { match ->
                val g = match.groupValues
                fun digits(s: String) = s.replace('O', '0')
                val candidate = when (index) {
                    0 -> "${g[1]} ${digits(g[2])}${g[3].take(1)}${digits(g[3].drop(1))}${digits(g[4])}${g[5]}"
                    1 -> "${g[1]} ${digits(g[2])}${g[3]}${digits(g[4])}"
                    2 -> "${g[1]}${digits(g[2].dropLast(1))}${g[2].last()}-${g[3]}${digits(g[4])}"
                    else -> "${g[1].replace(" ", "")} ${g[2].replace(',', '.')}"
                }
                candidate.takeIf { Decoder.decode(it) != null }
            }.toList()
        }
    }.distinct()
}

object ProductCode {
    private val GS1 = Regex("^(?:\\]d2|\\]C1|\u001D)?01([0-9]{14})")

    /**
     * Klucz, pod którym zapamiętujemy kod. Kody GS1 zawierają też numer partii,
     * więc kluczem jest sam numer towaru (GTIN); EAN i UPC wyrównujemy do 14 cyfr.
     */
    fun key(raw: String, gs1Possible: Boolean): String {
        val text = raw.trim()
        if (gs1Possible && text.length > 16) GS1.find(text)?.let { return it.groupValues[1] }
        if (text.length in setOf(8, 12, 13, 14) && text.all { it in '0'..'9' }) return text.padStart(14, '0')
        return text
    }

    /** Adres z kodu wolno otworzyć tylko jako zwykłą stronę WWW. */
    fun webLink(raw: String): String? = raw.trim().takeIf {
        (it.startsWith("https://", true) || it.startsWith("http://", true)) && it.none(Char::isWhitespace)
    }
}

enum class Maker(val title: String, val site: String?) {
    SANDVIK("Sandvik", "sandvik.coromant.com"),
    ISCAR("Iscar", "iscar.com"),
    KENNAMETAL("Kennametal", "kennametal.com"),
    OTHER("Inny", null),
}

data class KnownCode(
    val key: String,
    val designation: String,
    val maker: Maker,
    val note: String = "",
)
