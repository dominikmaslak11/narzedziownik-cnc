package pl.narzedziownik.cnc.domain

import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class SpeedsTest {
    // Liczby wymyślone na potrzeby testu.
    private fun file(rows: String) = JSONObject(
        """{"kind":"speeds","sources":{"Iscar":"i.pdf","Kennametal":"k.pdf"},"rows":[$rows]}""",
    )
    private val range = """{"maker":"Iscar","iso":"P","group":"6","material":"Stal","grade":"G1","min":100,"max":200,"page":9}"""
    private val start =
        """{"maker":"Kennametal","iso":"N","group":"N5","material":"Plastics","section":"x","grade":"G2","start":150,"page":4}"""

    @Test fun parsesAndGroups() {
        val s = Speeds.parse(file("$range,$start"))
        assertEquals(listOf("Iscar"), s.makers(Material.P))
        val group = s.groups(Material.P, "Iscar").single()
        assertEquals("6 – Stal", group.title)
        val speed = s.grades(group).single()
        assertEquals(130.0, speed.startSpeed(false), 1e-9)
        assertEquals(110.0, speed.startSpeed(true), 1e-9)
        // Tworzywa korzystają z grupy N.
        val plastic = s.groups(Material.PLASTIC, "Kennametal").single()
        assertEquals("N5 – tworzywa, guma, włókno szklane (str. 4)", plastic.title)
        assertEquals(150.0, s.grades(plastic).single().startSpeed(true), 1e-9)
        assertTrue(s.makers(Material.H).isEmpty())
        assertTrue(group.covers("6") && !group.covers("P6"))
        assertTrue(SpeedGroup("Kennametal", "P0/P1", "", "", 1).covers("P1"))
    }

    @Test fun rejectsImpossibleSpeeds() {
        listOf(
            range.replace("\"max\":200", "\"max\":100"),
            range.replace("\"min\":100,", ""),
            start.replace("150", "0"),
        ).forEach { assertThrows(JSONException::class.java) { Speeds.parse(file(it)) } }
    }

    @Test fun listGroupsMapToSpeedTablesOnlyWhenSafe() {
        assertEquals("P4", speedGroupFor("P4"))
        assertEquals("N1", speedGroupFor("N2"))
        listOf("N1", "H1", "H4").forEach { assertEquals(it, null, speedGroupFor(it)) }
    }

    /** Tylko lokalnie: PREDKOSCI=plik.json. */
    @Test fun localDataLoads() {
        val path = System.getenv("PREDKOSCI")
        assumeTrue(path != null)
        val s = Speeds.parse(JSONObject(File(path!!).readText()))
        Material.entries.forEach { m ->
            val groups = s.makers(m).flatMap { s.groups(m, it) }
            println("PREDKOSCI $m grup ${groups.size}")
            assertTrue(m.name, groups.isNotEmpty() && groups.all { s.grades(it).isNotEmpty() })
            assertEquals("powtórzone tytuły", groups.size, groups.map { it.maker + it.title }.distinct().size)
        }
    }
}
