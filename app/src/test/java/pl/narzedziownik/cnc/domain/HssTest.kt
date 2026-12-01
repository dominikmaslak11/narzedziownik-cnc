package pl.narzedziownik.cnc.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class HssTest {
    private val data = DataFile.parse(
        """{"kind":"hss","maker":"T","source":"t.pdf","feeds":[{"d":8,"f":[0.1,0.2]},{"d":10,"f":[0.15,0.25]}],
        "variants":[{"name":"Zwykłe","rows":[{"iso":"N","name":"Mosiądz długowiórowy","vc":40,"column":2}]}]}""",
    ).hss
    private val knowledge = Knowledge(Drills.EMPTY, Catalog.EMPTY, Materials.EMPTY, hss = data)

    @Test fun takesLowerRowBetweenDiameters() {
        assertEquals(HssFeed(8.0, 0.2), data.feed(9.5, 2))
        assertEquals(HssFeed(10.0, 0.25), data.feed(10.0, 2))
        assertNull(data.feed(7.0, 2))
        assertNull(data.feed(12.0, 2))
    }

    @Test fun assistantCountsRpmAndAdmitsMissingMaterial() {
        val reply = Assistant.answer("wiertło hss fi 10 mosiądz", knowledge)
        assertTrue(reply.text, "1273 obr/min" in reply.text && "0,25" in reply.text)
        val none = Assistant.answer("wiertło HSS 10 do nierdzewki", knowledge)
        assertTrue(none.text, "nie podaje" in none.text)
        assertTrue(Assistant.answer("wiertło hss mosiądz", knowledge).incomplete)
    }

    @Test fun privateCardMatchesCatalog() {
        val base = System.getenv("BAZA_KATALOG")?.let(::File)
        assumeTrue(base != null && File(base, "hss_hartner.json").isFile)
        val card = DataFile.parse(File(base, "hss_hartner.json").readText()).hss
        val plain = card.variants.first()
        val c45 = plain.materials.first { it.name.startsWith("Stal C45") }
        assertEquals(25.0, c45.vc, 0.0)
        assertEquals(0.2, card.feed(10.0, c45.column)!!.feed, 1e-9)
        assertTrue(plain.materials.none { it.iso == "M" })
        assertEquals(26, card.variants[1].materials.size)
    }
}
