package pl.narzedziownik.cnc.domain

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

data class Point(val x: Double, val y: Double)

object Geometry {
    /**
     * Wierzchołki wielokąta opisanego na okręgu o promieniu 1, o podanych kątach wewnętrznych.
     * Pierwszy wierzchołek leży na dole (oś y w dół, jak na ekranie).
     */
    fun outline(angles: List<Double>): List<Point> {
        if (angles.isEmpty()) return emptyList()
        var direction = 90.0
        return angles.mapIndexed { i, angle ->
            if (i > 0) direction += (180 - angles[i - 1]) / 2 + (180 - angle) / 2
            val distance = 1 / sin(angle / 2 * PI / 180)
            Point(distance * cos(direction * PI / 180), distance * sin(direction * PI / 180))
        }
    }
}
