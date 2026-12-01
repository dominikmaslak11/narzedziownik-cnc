package pl.narzedziownik.cnc.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class MaterialCardsTest {
    private val json = """
        {"kind":"material-cards","cards":[
          {"name":"Stal próbna","iso":"P","aliases":["35NCD16","1.6773"],"summary":"s","names":[["AFNOR","35NCD16"]],
           "composition":[["C","0,35"]],"compositionNote":"n","assigned":"Przypisane.","tips":[],"sources":[["z","https://example.org"]],
           "states":[{"title":"Wyżarzona","hardness":"269 HB","strength":"","note":"u","groups":{"TaeguTec":"10"}}]},
          {"name":"Brąz próbny","iso":"N","aliases":["C51000"],"summary":"s","names":[],"composition":[],"compositionNote":"",
           "assigned":"","tips":[],"sources":[["z","https://example.org"]],
           "states":[{"title":"H02","hardness":"80 HRB","strength":"","note":"Brak parametrów.","groups":{}}]}]}
    """.trimIndent()
    private val speeds = """
        {"kind":"speeds","sources":{"TaeguTec":"k"},"rows":[
          {"maker":"TaeguTec","iso":"P","group":"10","material":"Stal","grade":"TT8125B","min":140,"max":280,"page":1}]}
    """.trimIndent()
    private val grooving = """
        {"kind":"grooving","maker":"TaeguTec","source":"k.pdf","holders":[],
         "inserts":[{"code":"TDC 2","family":"TDC","page":1,"seat":"2","width":2.0,"grades":["TT9080"],
                     "operations":["parting"],"dims":{},"feed":[0.05,0.18]}],
         "speeds":[{"operation":"parting","pages":[9],"materials":[
            {"no":2,"iso":"P","name":"Stal C","vc":{"TT9080":[130,220]}},
            {"no":10,"iso":"P","name":"Stal wysokostopowa","vc":{"TT9080":[60,140]}}]}]}
    """.trimIndent()

    private val cards = DataFile.parse(json).cards
    private val knowledge = Knowledge(
        Drills.EMPTY, Catalog.EMPTY, Materials.EMPTY, grooving = DataFile.parse(grooving).grooving,
        cards = cards, speeds = DataFile.parse(speeds).speeds,
    )

    @Test fun findsDesignationInSentence() {
        assertEquals("karty-materialow.json", DataFile.parse(json).fileName)
        assertEquals("Stal próbna", cards.findIn("Dziś obrabiam materiał 35ncd16")!!.name)
        assertEquals("Stal próbna", cards.findIn("toczę 35 NCD 16.")!!.name)
        assertEquals("Stal próbna", cards.findIn("1,6773?")!!.name)
        assertNull(cards.findIn("materiał 35NCD6"))
        assertNull(cards.findIn("11.67730"))
        assertEquals(1, cards.search("ncd").size)
    }

    @Test fun assistantGivesParametersForCard() {
        val reply = Assistant.answer("Dziś obrabiam materiał 35ncd16", knowledge)
        assertTrue(reply.text, "269 HB" in reply.text && "140–280" in reply.text && "60–140" in reply.text)
        assertTrue(reply.links.single() is Link.ToMaterial)
    }

    @Test fun partingUsesCardGroupsAndNeverGuesses() {
        val steel = Assistant.answer("TDC 2 35NCD16", knowledge).text
        assertTrue(steel, "60–140" in steel && "130–220" !in steel)
        val bronze = Assistant.answer("TDC 2 C51000", knowledge).text
        assertTrue(bronze, "nie podaję prędkości" in bronze && "vc" !in bronze)
    }

    @Test fun rejectsCardWithoutSource() {
        assertThrows(Exception::class.java) { DataFile.parse(json.replace("""[["z","https://example.org"]]""", "[]")) }
    }

    @Test fun privateCards() {
        val dir = System.getenv("BAZA_KATALOG")?.let { File(it) }
        assumeTrue(dir != null && File(dir, "karty_materialow.json").isFile)
        fun load(name: String) = DataFile.parse(File(dir, name).readText())
        val real = load("karty_materialow.json").cards
        val all = Knowledge(
            Drills.EMPTY, Catalog.EMPTY, load("materialy.json").materials, grooving = load("taegutec_rowki.json").grooving,
            cards = real, speeds = load("predkosci.json").speeds,
        )
        // Każda przypisana grupa musi mieć prędkości w danych.
        real.cards.flatMap { it.states }.flatMap { it.groups.entries }.forEach { (maker, group) ->
            assertTrue("$maker $group", all.speeds.rows.any { it.maker == maker && it.group == group })
        }
        assertTrue(real.cards.single { it.aliases.first() == "C51000" }.states.all { it.groups.isEmpty() })
        listOf("35ncd16", "AMS 5666", "inconel 625", "C51000").forEach { println("--- $it\n" + Assistant.answer(it, all).text) }
        println("--- tdc\n" + Assistant.answer("TDC 2 tt9080 35ncd16", all).text)
    }
}
