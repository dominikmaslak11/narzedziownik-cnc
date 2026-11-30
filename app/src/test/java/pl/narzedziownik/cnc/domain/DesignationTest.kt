package pl.narzedziownik.cnc.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignationTest {
    private fun insert(s: String) = Decoder.decode(s) as Insert
    private fun holder(s: String) = Decoder.decode(s) as Holder

    @Test fun decodesNegativeInsertWithSuffix() {
        val i = insert("wnmg 08 04 08-PM 4325")
        assertEquals(Shape.W, i.shape)
        assertEquals("WNMG 080408", i.code)
        assertEquals("PM 4325", i.suffix)
        assertEquals(8.7, i.edgeLength!!, 1e-9)
        assertEquals(4.76, THICKNESS[i.thickness]!!, 1e-9)
        assertEquals(0.8, i.radiusMm!!, 1e-9)
        assertEquals(6, i.cuttingEdges)
    }

    @Test fun decodesPositiveInsertsWithLetterThickness() {
        val i = insert("CCMT09T304")
        assertEquals("T3", i.thickness)
        assertEquals(2, i.cuttingEdges)
        assertEquals("VCGT 110302", insert("VCGT 110302-AL").code)
    }

    @Test fun decodesExternalHolderAndBoringBar() {
        val h = holder("PCLNR 2525M12")
        assertEquals(Clamp.P, h.clamp)
        assertEquals(25 to 25, h.shank)
        assertEquals("12", h.size)
        val b = holder("S20R-SCLCR09")
        assertEquals('S' to 20, b.bar)
        assertEquals(Shape.C, b.shape)
        assertEquals('A' to 25, holder("a25s pclnr 12").bar)
    }

    @Test fun decodesThreadInserts() {
        val t = Decoder.decode("16ER 1,5 ISO") as ThreadInsert
        assertEquals("16ER 1.5 ISO", t.code)
        assertTrue((Decoder.decode("11 IR A60") as ThreadInsert).internal)
    }

    @Test fun rejectsUnknownText() {
        listOf("", "abc", "XNMG120408", "WNMG", "12345").forEach { assertNull(it, Decoder.decode(it)) }
    }

    @Test fun matchesHolderWithInsert() {
        val h = holder("PCLNR2525M12")
        assertTrue(Matching.problems(h, insert("CNMG120408")).isEmpty())
        assertEquals(1, Matching.problems(h, insert("CNMG160608")).size)
        // CCMT: inny kąt przyłożenia i otwór pod śrubę.
        assertEquals(2, Matching.problems(h, insert("CCMT120408")).size)
        assertTrue(Matching.problems(holder("SCLCR1212F09"), insert("CCMT09T304")).isEmpty())
    }

    @Test fun suggestedCodesAreDecodableAndFit() {
        listOf("PCLNR2525M12", "SDJCR1616H11", "MWLNR2525M08", "SVJBR2020K16", "S12M-SCLCR06").forEach {
            val h = holder(it)
            Matching.insertsFor(h).forEach { code ->
                assertEquals("$it $code", emptyList<String>(), Matching.problems(h, insert(code)))
            }
        }
    }

    @Test fun detailsShowTheSizeFromTheCode() {
        val insert = insert("CNMG120408").details.toMap()
        assertEquals("12,9 mm", insert["Krawędź skrawająca (kod 12)"])
        assertEquals("12 – krawędź 12,9 mm", holder("PCLNR2525M12").details.toMap()["Rozmiar płytki (kod)"])
        val thread = Decoder.decode("16ER AG60")!!.details.toMap()
        assertEquals("okrąg wpisany 9,525 mm", thread["Rozmiar 16"])
    }
}
