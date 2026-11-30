package pl.narzedziownik.cnc.domain

import kotlin.math.sqrt

enum class ThreadStandard(val title: String, val angle: Int, val insertName: String) {
    M("M metryczny zwykły", 60, "ISO"),
    MF("MF metryczny drobny", 60, "ISO"),
    UNC("UNC calowy gruby", 60, "UN"),
    UNF("UNF calowy drobny", 60, "UN"),
    G("G rurowy (Whitworth)", 55, "W"),
}

data class ThreadSpec(
    val standard: ThreadStandard,
    val name: String,
    val major: Double,
    val pitch: Double,
    /** Zwoje na cal dla gwintów calowych. */
    val tpi: Int? = null,
    private val listedTapDrill: Double? = null,
) {
    private val whitworth get() = standard.angle == 55

    /** Wysokość zarysu śruby (gwint zewnętrzny), promieniowo. */
    val depthExternal get() = pitch * if (whitworth) 0.640327 else 0.613435
    /** Wysokość zarysu w nakrętce (gwint wewnętrzny). */
    val depthInternal get() = pitch * if (whitworth) 0.640327 else 0.541266
    val minorExternal get() = major - 2 * depthExternal
    val minorInternal get() = major - 2 * depthInternal
    val pitchDiameter get() = major - pitch * if (whitworth) 0.640327 else 0.649519
    /** Wiertło pod gwintownik skrawający. */
    val tapDrill get() = listedTapDrill ?: (major - pitch)
}

object Threads {
    private fun metric(name: Double, pitch: Double) =
        ThreadSpec(ThreadStandard.M, "M${name.pl()}", name, pitch)

    val coarse: List<ThreadSpec> = listOf(
        1.6 to .35, 2.0 to .4, 2.5 to .45, 3.0 to .5, 3.5 to .6, 4.0 to .7, 5.0 to .8, 6.0 to 1.0, 8.0 to 1.25,
        10.0 to 1.5, 12.0 to 1.75, 14.0 to 2.0, 16.0 to 2.0, 18.0 to 2.5, 20.0 to 2.5, 22.0 to 2.5, 24.0 to 3.0,
        27.0 to 3.0, 30.0 to 3.5, 33.0 to 3.5, 36.0 to 4.0, 39.0 to 4.0, 42.0 to 4.5, 45.0 to 4.5, 48.0 to 5.0,
        52.0 to 5.0, 56.0 to 5.5, 60.0 to 5.5, 64.0 to 6.0,
    ).map { metric(it.first, it.second) }

    val finePitches = listOf(0.35, 0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 3.0, 4.0)

    fun fine(major: Double, pitch: Double) =
        ThreadSpec(ThreadStandard.MF, "M${major.pl()}×${pitch.pl()}", major, pitch)

    private fun inches(size: String): Double {
        if (size.startsWith("#")) return 0.060 + 0.013 * size.drop(1).toInt()
        return size.split(" ").sumOf { part ->
            val f = part.split("/")
            if (f.size == 2) f[0].toDouble() / f[1].toDouble() else part.toDouble()
        }
    }

    private fun unified(standard: ThreadStandard, table: String) = table.split(";").map {
        val (size, tpi) = it.trim().split(":")
        ThreadSpec(standard, "$size-$tpi ${standard.name}", inches(size) * 25.4, 25.4 / tpi.toInt(), tpi.toInt())
    }

    val unc = unified(
        ThreadStandard.UNC,
        "#1:64;#2:56;#3:48;#4:40;#5:40;#6:32;#8:32;#10:24;#12:24;1/4:20;5/16:18;3/8:16;7/16:14;1/2:13;" +
            "9/16:12;5/8:11;3/4:10;7/8:9;1:8;1 1/8:7;1 1/4:7;1 3/8:6;1 1/2:6",
    )
    val unf = unified(
        ThreadStandard.UNF,
        "#0:80;#1:72;#2:64;#3:56;#4:48;#5:44;#6:40;#8:36;#10:32;#12:28;1/4:28;5/16:24;3/8:24;7/16:20;1/2:20;" +
            "9/16:18;5/8:18;3/4:16;7/8:14;1:12;1 1/8:12;1 1/4:12;1 3/8:12;1 1/2:12",
    )

    private fun pipe(size: String, tpi: Int, major: Double, drill: Double) =
        ThreadSpec(ThreadStandard.G, "G $size", major, 25.4 / tpi, tpi, drill)

    val g = listOf(
        pipe("1/16", 28, 7.723, 6.8), pipe("1/8", 28, 9.728, 8.8), pipe("1/4", 19, 13.157, 11.8),
        pipe("3/8", 19, 16.662, 15.25), pipe("1/2", 14, 20.955, 19.0), pipe("5/8", 14, 22.911, 21.0),
        pipe("3/4", 14, 26.441, 24.5), pipe("7/8", 14, 30.201, 28.25), pipe("1", 11, 33.249, 30.75),
        pipe("1 1/4", 11, 41.910, 39.5), pipe("1 1/2", 11, 47.803, 45.5), pipe("2", 11, 59.614, 57.0),
    )

    fun list(standard: ThreadStandard) = when (standard) {
        ThreadStandard.M -> coarse
        ThreadStandard.UNC -> unc
        ThreadStandard.UNF -> unf
        ThreadStandard.G -> g
        ThreadStandard.MF -> emptyList()
    }

    /** Orientacyjna liczba przejść noża. */
    fun suggestedPasses(pitch: Double) = when {
        pitch <= 0.75 -> 5
        pitch <= 1.0 -> 6
        pitch <= 1.5 -> 7
        pitch <= 2.0 -> 8
        pitch <= 2.5 -> 10
        pitch <= 3.0 -> 12
        else -> 14
    }

    /** Głębokość łączna po każdym przejściu przy stałym przekroju wióra (promieniowo, mm). */
    fun passDepths(depth: Double, passes: Int): List<Double> =
        (1..passes).map { depth * sqrt(it.toDouble() / passes) }

    data class InsertAdvice(val insert: ThreadInsert?, val notes: List<String>)

    fun insertFor(thread: ThreadSpec, internal: Boolean, leftHand: Boolean): InsertAdvice {
        val notes = mutableListOf<String>()
        val bore = thread.minorInternal
        // Rozmiar wynika ze skoku, a dla gwintu wewnętrznego także z miejsca w otworze.
        val byPitch = when {
            thread.pitch <= 3.2 -> 16
            thread.pitch <= 5.0 -> 22
            thread.pitch <= 6.0 -> 27
            else -> null
        }
        val size = when {
            byPitch == null -> null
            !internal -> byPitch
            bore < 12 -> null
            bore < 19 && thread.pitch <= 2.0 -> 11
            // Płytka 16 mieści się od ok. 16 mm tylko na wytaczakach o małej minimalnej średnicy.
            bore < 19 -> 16.takeIf { byPitch == 16 && bore >= 16 }
            byPitch == 16 -> 16
            byPitch == 22 && bore >= 25 -> 22
            byPitch == 27 && bore >= 32 -> 27
            else -> null
        }
        if (size == null) {
            notes += if (internal) {
                "Otwór ok. ${bore.pl()} mm jest za mały dla standardowej płytki przy tym skoku. Rozważ gwintownik, frez do gwintów albo miniaturowy nóż."
            } else {
                "Skok poza zakresem standardowych płytek 16/22/27."
            }
            return InsertAdvice(null, notes)
        }
        if (internal) notes += "Sprawdź w katalogu minimalną średnicę otworu dla wytaczaka (otwór przed gwintem: ${bore.pl()} mm)."
        val pitchText = thread.tpi?.toString() ?: thread.pitch.pl().replace(',', '.')
        notes += "Płytka z pełnym profilem kształtuje też wierzchołek gwintu. Zamiennik: profil niepełny (np. ${partialProfile(thread)})."
        notes += "Pod płytką może być potrzebna podkładka o kącie dobranym do skoku i średnicy."
        return InsertAdvice(ThreadInsert(size, internal, leftHand, "$pitchText ${thread.standard.insertName}"), notes)
    }

    private fun partialProfile(thread: ThreadSpec): String {
        val range = when {
            thread.pitch <= 1.6 -> "A"
            thread.pitch <= 3.2 -> "G"
            else -> "N"
        }
        return "$range${thread.standard.angle}"
    }
}
