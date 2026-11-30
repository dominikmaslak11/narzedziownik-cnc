package pl.narzedziownik.cnc.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class CatalogTest {
    // Dane wymyślone na potrzeby testu, nie z katalogu.
    private val sample = """{"maker":"Test","source":"t.pdf",
      "holders":[{"code":"PCLNR 2525M 12","SSC":"12","MIID":"CNMG 12 04 08","page":1,"H":"25"},
                 {"code":"X-TR 1","SSC":"13","MIID":"TR-DC1308","page":2}],
      "inserts":[{"code":"CNMG 12 04 04-AA","SSC":"12","page":3,"RE":"0.4","grades":[{"iso":"P","grade":"G1","first":true}]},
                 {"code":"CNMM 12 04 12-BB","SSC":"12","page":3},
                 {"code":"CNMG 12 06 08","SSC":"12","page":3},
                 {"code":"CCMT 12 04 08","SSC":"12","page":3},
                 {"code":"TR-DC1308-F","SSC":"13","page":4}]}"""

    @Test fun parsesAndSearches() {
        val c = Catalog.parse(sample)
        assertEquals(2, c.holders.size)
        assertEquals(listOf("Wysokość trzonka [mm]" to "25"), c.holders[0].dimensions)
        assertEquals("G1", c.inserts[0].grades.single().name)
        assertEquals(1, c.searchHolders("pclnr2525").size)
        assertEquals(3, c.searchInserts("cnm g12").size + c.searchInserts("CNMM").size)
        assertTrue(c.searchInserts("c").isEmpty())
    }

    @Test fun matchesByReferenceInsert() {
        val c = Catalog.parse(sample)
        // Inna grubość i inny kąt przyłożenia odpadają.
        assertEquals(listOf("CNMG 12 04 04-AA", "CNMM 12 04 12-BB"), c.insertsFor(c.holders[0]).map { it.code })
        assertEquals(listOf("TR-DC1308-F"), c.insertsFor(c.holders[1]).map { it.code })
        assertEquals(listOf("PCLNR 2525M 12"), c.holdersFor(c.inserts[1]).map { it.code })
        assertTrue(c.holdersFor(c.inserts[3]).isEmpty())
    }

    @Test fun rejectsForeignFiles() {
        listOf("", "[]", "{}", """{"maker":"x","source":"y","holders":[{}],"inserts":[]}""").forEach {
            assertThrows(org.json.JSONException::class.java) { Catalog.parse(it) }
        }
    }

    /** Uruchamiany tylko lokalnie: BAZA=plik.json. Sprawdza prawdziwe dane. */
    @Test fun localDataIsUsable() {
        val path = System.getenv("BAZA")
        assumeTrue(path != null)
        val c = Catalog.parse(File(path!!).readText())
        val matched = c.holders.count { c.insertsFor(it).isNotEmpty() }
        val unmatched = c.holders.filter { c.insertsFor(it).isEmpty() }.groupingBy { it.referenceInsert }.eachCount()
        val orphan = c.inserts.count { c.holdersFor(it).isEmpty() }
        println("BAZA oprawki ${c.holders.size}, z płytkami $matched; płytki ${c.inserts.size}, bez oprawki $orphan")
        println("BAZA wzorce bez płytek: $unmatched")
        assertTrue(matched > c.holders.size * 0.8)
    }
}
