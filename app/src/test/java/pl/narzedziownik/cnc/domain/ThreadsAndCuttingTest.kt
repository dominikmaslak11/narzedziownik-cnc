package pl.narzedziownik.cnc.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.abs

class ThreadsAndCuttingTest {
    private fun m(name: String) = Threads.coarse.first { it.name == name }

    @Test fun metricThreadDimensions() {
        val t = m("M20")
        assertEquals(2.5, t.pitch, 1e-9)
        assertEquals(17.5, t.tapDrill, 1e-9)
        assertEquals(16.933, t.minorExternal, 0.001)
        assertEquals(17.294, t.minorInternal, 0.001)
        assertEquals(18.376, t.pitchDiameter, 0.001)
    }

    @Test fun twentyTpiUnfIsAmbiguous() {
        assertEquals(
            listOf("7/16-20 UNF", "1/2-20 UNF"),
            Threads.unf.filter { it.tpi == 20 }.map { it.name },
        )
        assertEquals(12.7, Threads.unf.first { it.name == "1/2-20 UNF" }.major, 1e-9)
        assertEquals(4.826, Threads.unf.first { it.name == "#10-32 UNF" }.major, 1e-9)
    }

    @Test fun threadInsertSelection() {
        assertEquals("16ER 2.5 ISO", Threads.insertFor(m("M20"), false, false).insert!!.code)
        assertEquals("11IL 1 ISO", Threads.insertFor(Threads.fine(16.0, 1.0), true, true).insert!!.code)
        assertEquals("22ER 4 ISO", Threads.insertFor(m("M36"), false, false).insert!!.code)
        assertNull(Threads.insertFor(m("M8"), true, false).insert)
        assertEquals("16IR 2.5 ISO", Threads.insertFor(m("M20"), true, false).insert!!.code)
        assertEquals("11IR 2 ISO", Threads.insertFor(m("M16"), true, false).insert!!.code)
        assertNull(Threads.insertFor(m("M18"), true, false).insert)
        val half = Threads.unf.first { it.name == "1/2-20 UNF" }
        assertEquals("16ER 20 UN", Threads.insertFor(half, false, false).insert!!.code)
        Threads.coarse.mapNotNull { Threads.insertFor(it, false, false).insert }
            .forEach { assertEquals(it, Decoder.decode(it.code)) }
    }

    @Test fun passDepthsGrowAndEndAtFullDepth() {
        val d = Threads.passDepths(1.5, 8)
        assertEquals(1.5, d.last(), 1e-9)
        assertTrue(d.zipWithNext().all { (a, b) -> b > a })
    }

    @Test fun cuttingFormulas() {
        assertEquals(1273.24, Calc.rpm(200.0, 50.0), 0.01)
        assertEquals(200.0, Calc.cuttingSpeed(Calc.rpm(200.0, 50.0), 50.0), 1e-9)
        assertEquals(1.5625, Calc.roughnessRa(0.2, 0.8), 1e-9)
        assertEquals(0.2, Calc.feedForRa(1.5625, 0.8), 1e-9)
        assertEquals(1.5, parsePositive(" 1,5 ")!!, 1e-9)
        listOf("0", "-1", "x", "", "NaN", "Infinity").forEach { assertNull(it, parsePositive(it)) }
        assertEquals("200", 200.0.pl(0))
    }

    @Test fun outlinesTouchUnitCircle() {
        Shape.entries.filter { it.angles.isNotEmpty() }.forEach { shape ->
            val p = Geometry.outline(shape.angles)
            p.indices.forEach { i ->
                val a = p[i]
                val b = p[(i + 1) % p.size]
                val distance = abs(a.x * b.y - a.y * b.x) / hypot(b.x - a.x, b.y - a.y)
                assertEquals("${shape.code} bok $i", 1.0, distance, 1e-6)
            }
        }
    }

    @Test fun advisorProducesCompatibleToolsForEveryCombination() {
        for (internal in listOf(false, true)) for (material in Material.entries) for (contour in Contour.entries)
            for (stage in Stage.entries) for (unstable in listOf(false, true))
                for (diameter in listOf(5.0, 12.0, 25.0, 60.0, 200.0)) {
                    val task = TurningTask(internal, material, contour, stage, unstable, diameter, overhang = 60.0, maxRpm = 3000.0)
                    val a = TurningAdvisor.advise(task)
                    assertTrue(a.rpm <= 3000.0)
                    assertTrue(a.feed.min <= a.feed.max && a.depth.min <= a.depth.max)
                    val insert = a.insert ?: continue
                    assertEquals(insert, Decoder.decode(insert.code))
                    val holder = Decoder.decode(a.holder!!) as Holder
                    assertEquals("$task ${a.holder} ${insert.code}", emptyList<String>(), Matching.problems(holder, insert))
                }
    }

    @Test fun advisorTypicalChoices() {
        val rough = TurningAdvisor.advise(TurningTask(false, Material.P, Contour.SIMPLE, Stage.ROUGH, false, 80.0))
        assertEquals("CNMG 120412", rough.insert!!.code)
        assertEquals("PCLNR 2525M12", rough.holder)
        val bore = TurningAdvisor.advise(TurningTask(true, Material.P, Contour.SIMPLE, Stage.FINISH, false, 25.0, overhang = 100.0))
        assertEquals("CCMT 09T302", bore.insert!!.code)
        assertEquals("E20R-SCLCR09", bore.holder)
        assertTrue(bore.warnings.any { "węglikowy" in it })
    }
}
