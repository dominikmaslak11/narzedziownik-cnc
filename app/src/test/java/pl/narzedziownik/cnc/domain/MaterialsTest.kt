package pl.narzedziownik.cnc.domain

import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class MaterialsTest {
    // Oznaczenia wymyślone na potrzeby testu.
    private val sample = """{"kind":"materials","maker":"T","source":"t.pdf","groups":{"P3":"opis"},"rows":[
        {"group":"P3","DIN":"99 XyZ 5","number":"9.9991","page":1},
        {"group":"P4","DIN":"99 XyZ 5","number":"9.9991","page":2},
        {"group":"N5","DIN":"PLAST 1","page":3},
        {"group":"M2","AISI":"99 X","number":"9.9992","page":4}]}"""

    @Test fun searchesAllDesignationsAndKeepsEveryGroup() {
        val m = Materials.parse(JSONObject(sample))
        assertEquals(listOf("P3", "P4"), m.search("99xyz5").map { it.group })
        assertEquals(listOf("P3", "P4"), m.search("9,9991").map { it.group })
        // Dokładne trafienie przed częściowym.
        assertEquals("M2", m.search("99 X").first().group)
        assertTrue(m.search("9").isEmpty())
        assertEquals("9.9991  ·  99 XyZ 5", m.entries[0].title)
        assertEquals(Material.PLASTIC, m.search("plast1").single().material)
        assertEquals("opis", m.description("P3"))
    }

    @Test fun rejectsUnknownGroup() {
        assertThrows(JSONException::class.java) { Materials.parse(JSONObject(sample.replace("\"M2\"", "\"X9\""))) }
    }

    /** Tylko lokalnie: MATERIALY=plik.json. */
    @Test fun localDataIsSearchable() {
        val path = System.getenv("MATERIALY")
        assumeTrue(path != null)
        val m = DataFile.parse(File(path!!).readText()).materials
        assertTrue(m.entries.size > 1500)
        assertEquals("M2", m.search("1.4301").first().group)
        assertEquals(setOf("P3", "P4"), m.search("1.7131").map { it.group }.toSet())
        assertEquals("H4", m.search("1.2379").first().group)
        assertTrue(m.search("1.7225").isEmpty())
    }
}
