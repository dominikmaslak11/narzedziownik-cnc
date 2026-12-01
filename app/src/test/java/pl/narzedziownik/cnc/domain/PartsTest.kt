package pl.narzedziownik.cnc.domain

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class PartsTest {
    private val parts = Parts.parse(
        JSONObject(
            """{"kind":"parts","maker":"Kennametal","source":"t","items":[
            {"tool":"MCLNR2525M12","catalog":"k.pdf","page":5,"insert":"CN..120408",
             "parts":[["Podkładka","ICSN433"],["Śruba docisku","STCM20"]]},
            {"tool":"MCLNL2525M12","catalog":"k.pdf","page":5,"parts":[["Podkładka","ICSN433"],["Śruba docisku","STCM20"]]},
            {"tool":"ATUM 25XD2 SP.. 07T308","catalog":"a.pdf","page":9,"parts":[["Śruba","3008-M2.5x6"]]}]}""",
        ),
    )
    private val knowledge = Knowledge(Drills.EMPTY, Catalog.EMPTY, Materials.EMPTY, parts = parts)

    private fun ask(question: String, topic: Topic? = null) = Assistant.answer(question, knowledge, topic)

    @Test fun findsToolIgnoringSpacesAndDots() {
        assertEquals(1, parts.forTool("Kennametal", "ATUM 25XD2 SP. 07T308").size)
        assertTrue(parts.forTool("Iscar", "MCLNR2525M12").isEmpty())
        assertEquals(2, parts.usedBy("icsn433").size)
    }

    @Test fun answersScrewForTool() {
        val reply = ask("jaka śrubka do noża MCLNR 2525M12?")
        assertTrue(reply.text, "STCM20" in reply.text && "ICSN433" in reply.text)
        assertTrue(reply.links.any { it is Link.ToParts })
    }

    @Test fun answersWhatPartFits() {
        val reply = ask("do czego pasuje 3008-M2.5x6")
        assertTrue(reply.text, "ATUM 25XD2" in reply.text)
        val byRole = ask("podkładka ICSN433 do czego")
        assertTrue(byRole.text, "MCLNR2525M12" in byRole.text && "MCLNL2525M12" in byRole.text)
    }

    @Test fun unknownToolIsAdmitted() {
        val reply = ask("śrubka do PWLNR 2020K08")
        assertTrue(reply.text, "Nie mam" in reply.text && reply.incomplete)
    }

    @Test fun roundTripThroughDataFile() {
        val data = DataFile.parse(
            """{"kind":"parts","maker":"Horn","source":"t","items":[{"tool":"B105.0010.01","page":1,"parts":[["Klucz","T15PQ"]]}]}""",
        )
        assertEquals("czesci-Horn.json", data.fileName)
        assertTrue(data.catalog.isEmpty)
        assertNull(data.parts.forTool("Horn", "B105.0012.01").firstOrNull())
    }

    /** Prywatne dane z komputera: ile naszych narzędzi ma przypisane części. */
    @Test fun coversToolsFromPrivateData() {
        val base = System.getenv("BAZA_KATALOG")?.let(::File)
        assumeTrue(base != null && File(base, "czesci_akko.json").isFile)
        fun read(name: String) = DataFile.parse(File(base, name).readText())
        val all = listOf("akko", "horn", "iscar", "kennametal").fold(Parts.EMPTY) { sum, m -> sum + read("czesci_$m.json").parts }
        val akko = read("akko_wiertla.json").drills.items.filter { it.kind == DrillKind.INSERT_BODY }
        assertTrue(akko.all { all.forTool("Akko", it.code).isNotEmpty() })
        val iscar = read("iscar_wiertla.json").drills.items.filter { it.kind == DrillKind.INSERT_BODY }
        val horn = read("horn_mini.json").horn.tools.filter { it.isHolder }
        println("Części: Akko ${akko.size}/${akko.size}, Iscar ${iscar.count { all.forTool("Iscar", it.code).isNotEmpty() }}/${iscar.size}, " +
            "Horn ${horn.count { all.forTool("Horn", it.code).isNotEmpty() }}/${horn.size}, razem wpisów ${all.entries.size}")
        val kennametal = Assistant.answer("śrubka do MSBNR3232P19", Knowledge(Drills.EMPTY, Catalog.EMPTY, Materials.EMPTY, parts = all))
        assertTrue(kennametal.text, "STCM4" in kennametal.text)
    }
}
