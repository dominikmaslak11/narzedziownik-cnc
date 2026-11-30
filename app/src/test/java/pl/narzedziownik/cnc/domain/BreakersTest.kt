package pl.narzedziownik.cnc.domain

import org.json.JSONException
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class BreakersTest {
    // Liczby wymyślone na potrzeby testu.
    private fun row(style: String, operation: String, extra: String = "") =
        """{"style":"$style","operation":"$operation","family":"Kenloc Inserts","materials":["P"],
           "f_min":0.2,"f_max":0.6,"ap_min":1.0,"ap_max":8.0,"page":3$extra}"""

    private fun file(vararg rows: String) =
        JSONObject("""{"kind":"chipbreakers","maker":"T","source":"t.pdf","rows":[${rows.joinToString(",")}]}""")

    @Test fun suggestsByMaterialStageAndInsertType() {
        val b = Breakers.parse(
            file(row("MG-AA", "wiper medium machining"), row("MG-BB", "medium machining"), row("MG-CC", "heavy roughing")),
        )
        assertEquals(listOf("MG-BB", "MG-AA"), b.suggest(Material.P, Stage.MEDIUM, false).map { it.style })
        assertEquals(listOf("MG-CC"), b.suggest(Material.P, Stage.ROUGH, false).map { it.style })
        assertTrue(b.suggest(Material.P, Stage.MEDIUM, true).isEmpty())
        assertTrue(b.suggest(Material.K, Stage.MEDIUM, false).isEmpty())
        val insert = Decoder.decode("CNMG120408BB") as Insert
        assertEquals("MG-BB", b.forInsert(insert).single().style)
        assertTrue(b.forInsert(Decoder.decode("CNMG120408") as Insert).isEmpty())
    }

    @Test fun warnsAboutSmallInsertAndSmallRadius() {
        val breaker = Breakers.parse(file(row("MG-BB", "medium", ""","chart_mismatch":["x"]"""))).rows.single()
        assertEquals(0.4, breaker.startFeed, 1e-9)
        // Krawędź 9,7 mm i promień 0,4 mm: rysunek, głębokość i posuw.
        assertEquals(3, breaker.cautions(Decoder.decode("CNMG090404") as Insert).size)
        assertEquals(1, breaker.cautions(Decoder.decode("CNMG190616") as Insert).size)
    }

    @Test fun rejectsImpossibleRanges() {
        assertThrows(JSONException::class.java) {
            Breakers.parse(file(row("MG-BB", "x").replace("\"f_max\":0.6", "\"f_max\":0.1")))
        }
    }

    /** Tylko lokalnie: LAMACZE=plik.json. */
    @Test fun localDataCoversCommonTasks() {
        val path = System.getenv("LAMACZE")
        assumeTrue(path != null)
        val b = DataFile.parse(File(path!!).readText()).breakers
        assertEquals(37, b.rows.size)
        Stage.entries.forEach { stage ->
            listOf(Material.P, Material.M, Material.K).forEach {
                assertTrue("$it $stage", b.suggest(it, stage, false).isNotEmpty())
            }
        }
        assertEquals("MG-MN", b.forInsert(Decoder.decode("CNMG120408MN") as Insert).single().style)
    }
}
