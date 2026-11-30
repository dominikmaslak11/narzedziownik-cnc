package pl.narzedziownik.cnc.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanningTest {
    @Test fun readsInsertFromTypicalLabel() {
        val label = "SANDVIK Coromant\nCNMG 12 04 08-PM 4425\n10 pcs  5726172\nMade in Sweden"
        assertEquals(listOf("CNMG 120408-PM"), LabelReader.find(label))
    }

    @Test fun readsSeveralKindsAndFixesLetterO() {
        assertEquals(listOf("CCMT 09T304"), LabelReader.find("ccmt o9T3O4"))
        assertEquals(listOf("PCLNR 2525M12"), LabelReader.find("TOOL PCLNR 2525M 12 K"))
        assertEquals(listOf("S20R-SCLCR09"), LabelReader.find("S20R - SCLCR 09"))
        assertEquals(listOf("16ER 1.5 ISO"), LabelReader.find("16 ER 1,5 ISO IC908"))
        assertEquals(listOf("16IR AG60"), LabelReader.find("16IR AG60"))
    }

    @Test fun ignoresOrdinaryText() {
        listOf("", "MADE IN GERMANY 2024", "LOT 12345678", "ABCD 1234", "ORDER 16 ERA 10", "WNMG")
            .forEach { assertEquals(it, emptyList<String>(), LabelReader.find(it)) }
    }

    @Test fun everyFoundCodeDecodes() {
        LabelReader.find("WNMG080408 DNMG 150608-MF\nVCGT 110302").also { assertEquals(3, it.size) }
            .forEach { assertTrue(Decoder.decode(it) != null) }
    }

    @Test fun productCodeKeys() {
        val gs1 = "010731234567890610AB123"
        assertEquals("07312345678906", ProductCode.key(gs1, true))
        assertEquals("07312345678906", ProductCode.key("\u001D$gs1", true))
        assertEquals("07312345678906", ProductCode.key("7312345678906", false))
        assertEquals(gs1, ProductCode.key(gs1, false))
        assertEquals("ABC-1", ProductCode.key(" ABC-1 ", true))
    }

    @Test fun onlyWebLinksCanBeOpened() {
        assertEquals("https://x.pl/a", ProductCode.webLink(" https://x.pl/a "))
        listOf("intent://x", "file:///etc", "javascript:alert(1)", "https://a b", "tekst")
            .forEach { assertNull(it, ProductCode.webLink(it)) }
    }

    @Test fun codeBookSavesReplacesAndDeletes() {
        var text: String? = null
        val book = CodeBook({ text }, { text = it })
        assertTrue(book.all().isEmpty())
        book.save(KnownCode("1", "CNMG 120408", Maker.SANDVIK))
        book.save(KnownCode("2", "x", Maker.ISCAR, "szuflada 3"))
        book.save(KnownCode("1", "WNMG 080408", Maker.OTHER))
        assertEquals(listOf("1", "2"), book.all().map { it.key })
        assertEquals("WNMG 080408", book.find("1")!!.designation)
        assertEquals("szuflada 3", book.find("2")!!.note)
        book.delete("1")
        assertNull(book.find("1"))
        text = "to nie json"
        assertTrue(book.all().isEmpty())
    }
}
