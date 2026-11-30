package pl.narzedziownik.cnc.domain

import kotlin.math.min

enum class Contour(val title: String, val description: String) {
    SIMPLE("Wałek i czoło", "Proste przejścia, stopnie pod 90°"),
    COPY("Profil, kopiowanie", "Stożki, promienie, płytkie podcięcia"),
    DEEP("Głębokie podcięcia", "Strome zejścia w profil"),
}

data class TurningTask(
    val internal: Boolean,
    val material: Material,
    val contour: Contour,
    val stage: Stage,
    val unstable: Boolean,
    /** Średnica obrabiana (dla wytaczania: średnica otworu) w mm. */
    val diameter: Double,
    /** Wysięg wytaczaka w mm. */
    val overhang: Double? = null,
    val maxRpm: Double? = null,
)

data class TurningAdvice(
    val insert: Insert?,
    val alternative: Insert?,
    val holder: String?,
    val grade: String,
    val speed: Range,
    val feed: Range,
    val depth: Range,
    val startSpeed: Double,
    val startFeed: Double,
    val rpm: Double,
    val actualSpeed: Double,
    val ra: Double?,
    val warnings: List<String>,
)

object TurningAdvisor {
    private val BARS = listOf(8, 10, 12, 16, 20, 25, 32, 40, 50)

    fun advise(task: TurningTask): TurningAdvice {
        val warnings = mutableListOf<String>()
        val soft = task.material == Material.N || task.material == Material.PLASTIC
        val bar = if (task.internal) BARS.lastOrNull { it <= task.diameter * 0.8 } else null
        if (task.internal && bar == null) {
            warnings += "Otwór poniżej 10 mm: potrzebny miniaturowy wytaczak z katalogu, nie standardowy ISO."
        }
        // Płytki pozytywowe dają mniejsze siły: otwory, miękkie materiały, wiotkie i małe części.
        val positive = task.internal || soft || task.diameter < 30 ||
            (task.stage == Stage.FINISH && (task.unstable || task.material == Material.S))

        val shapes = when (task.contour) {
            Contour.SIMPLE -> if (positive) listOf(Shape.C, Shape.D) else listOf(Shape.C, Shape.W)
            Contour.COPY -> listOf(Shape.D, Shape.V)
            Contour.DEEP -> listOf(Shape.V, Shape.D)
        }

        fun build(shape: Shape): Insert? {
            if (task.internal && bar == null) return null
            val usePositive = positive || (shape == Shape.V && task.stage == Stage.FINISH)
            val big = task.stage == Stage.ROUGH
            val size = if (!usePositive) {
                when (shape) { Shape.C -> "12"; Shape.D -> "15"; Shape.W -> "08"; else -> "16" }
            } else if (bar != null) {
                when (shape) {
                    Shape.C -> if (bar <= 12) "06" else "09"
                    Shape.D -> if (bar <= 16) "07" else "11"
                    else -> if (bar <= 20) "11" else "16"
                }
            } else {
                when (shape) {
                    Shape.C -> if (big) "12" else "09"
                    Shape.D -> if (task.diameter < 16) "07" else "11"
                    else -> if (task.diameter < 16) "11" else "16"
                }
            }
            val clearance = when {
                !usePositive -> 'N'
                shape == Shape.V && !soft -> 'B'
                else -> 'C'
            }
            val thickness = when ("${shape.code}$size") {
                "C06", "D07" -> "02"
                "C09", "D11" -> if (usePositive) "T3" else "04"
                "V11" -> "03"
                "D15" -> "06"
                else -> "04"
            }
            var radius = when (task.stage) {
                Stage.FINISH -> if (task.internal || task.unstable || soft) 2 else 4
                Stage.MEDIUM -> if (task.internal || task.unstable) 4 else 8
                Stage.ROUGH -> if (task.internal || task.unstable) 8 else if (size in listOf("12", "15")) 12 else 8
            }
            if (size in listOf("06", "07") && radius > 4) radius = 4
            if (shape == Shape.V && radius > 8) radius = 8
            val tolerance = if (soft) 'G' else 'M'
            val fixing = if (usePositive) 'T' else 'G'
            return Insert(shape, clearance, tolerance, fixing, size, thickness, "%02d".format(radius), "")
        }

        val insert = build(shapes[0])
        val alternative = build(shapes[1])
        val radius = insert?.radiusMm

        val speed = Parameters.speed(task.material, task.stage)
        var feed = when (task.stage) {
            Stage.FINISH -> Range(0.05, 0.2)
            Stage.MEDIUM -> Range(0.15, 0.35)
            Stage.ROUGH -> Range(0.25, 0.5)
        }
        // Posuw nie powinien przekraczać około połowy promienia naroża.
        if (radius != null) {
            val limit = radius * 0.5
            feed = Range(min(feed.min, limit * 0.6), min(feed.max, limit))
        }
        var depth = when (task.stage) {
            Stage.FINISH -> Range(0.2, 1.0)
            Stage.MEDIUM -> Range(0.8, 2.5)
            Stage.ROUGH -> Range(2.0, 5.0)
        }
        insert?.edgeLength?.let {
            val limit = it * if (insert.shape == Shape.V || insert.shape == Shape.D) 0.25 else 0.35
            depth = Range(min(depth.min, limit * 0.6), min(depth.max, limit))
        }
        if (task.internal && bar != null) depth = Range(min(depth.min, bar * 0.05), min(depth.max, bar * 0.15))

        val startSpeed = speed.at(if (task.unstable) 0.1 else 0.3)
        val startFeed = feed.at(0.5)
        val wanted = Calc.rpm(startSpeed, task.diameter)
        val rpm = task.maxRpm?.let { min(it, wanted) } ?: wanted
        if (rpm < wanted) {
            warnings += "Obroty ograniczone przez maszynę (potrzeba ${wanted.pl(0)} obr/min), więc vc jest niższe od zalecanego."
        }

        var holder: String? = null
        if (insert != null) {
            val style = when (insert.shape) {
                Shape.C, Shape.W -> 'L'
                Shape.D -> if (task.internal) 'U' else 'J'
                else -> if (task.internal) 'U' else 'J'
            }
            val clamp = if (!insert.negative) 'S' else if (insert.shape == Shape.C) 'P' else 'M'
            val family = "$clamp${insert.shape.code}$style${insert.clearance}R"
            holder = if (bar == null) {
                val shank = if (insert.size in listOf("06", "07", "09", "11")) "1616H" else "2525M"
                "$family $shank${insert.size}"
            } else {
                var material = 'S'
                val ratio = task.overhang?.let { it / bar }
                if (ratio != null) {
                    if (ratio > 4) material = 'E'
                    if (ratio > 6) {
                        warnings += "Wysięg ${ratio.pl(1)}×D: potrzebny wytaczak antywibracyjny (z tłumikiem)."
                    } else if (ratio > 4) {
                        warnings += "Wysięg ${ratio.pl(1)}×D: weź trzonek węglikowy."
                    }
                }
                val length = when (bar) { 8 -> 'K'; 10 -> 'K'; 12 -> 'M'; 16 -> 'Q'; 20 -> 'R'; 25 -> 'S'; else -> 'T' }
                "$material${"%02d".format(bar)}$length-$family${insert.size}"
            }
        }
        if (task.material == Material.H) warnings += "Stal hartowana: do wykańczania zwykle lepsze są płytki CBN."
        if (task.material == Material.S) warnings += "Tytan i superstopy: obfite chłodzenie i ostra krawędź; nie przekraczaj vc."
        if (task.unstable) warnings += "Niestabilnie lub przerywany skraw: wybierz gatunek bardziej ciągliwy i niższe vc."

        return TurningAdvice(
            insert, alternative.takeIf { it?.code != insert?.code }, holder,
            Parameters.grade(task.material, task.stage, task.unstable),
            speed, feed, depth, startSpeed, startFeed, rpm, Calc.cuttingSpeed(rpm, task.diameter),
            radius?.takeIf { it > 0 }?.let { Calc.roughnessRa(startFeed, it) }, warnings,
        )
    }
}
