package pl.narzedziownik.cnc.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class EndmillsTest {
    private val json = """
        {"kind":"endmills","maker":"Iscar","source":"MILLING_CATALOG.pdf",
         "tools":[
          {"code":"ECY-S5 10-22C10CFR.2-72","family":"ECY-S5","description":"stainless","page":140,"DC":10.0,"APMX":22.0,"OAL":72.0,"DCONMS":10.0,"RE":0.2,"NOF":5.0,"grades":["IC608"],"fz":"0.04–0.10"},
          {"code":"EC-A2 10-22C10E72","family":"EC-A2","description":"two flute","page":163,"DC":10.0,"APMX":22.0,"OAL":72.0,"DCONMS":10.0,"NOF":2.0,"grades":["IC900"]}],
         "materials":[{"no":14,"iso":"M","name":"stal nierdzewna austenityczna","vc":[60,110],"fz":[0.002,0.007],"fz_start":0.003}],
         "guide":[{"iso":"M","stage":"rough","group":"14","page":120,"vc":[60.0,80.0],"fz":{"fz6":[0.02,0.035],"fz10":[0.03,0.04],"fz16":[0.035,0.045]}}],
         "priorities":[{"iso":"M","tool":"ECY-S5-CFR","page":118,"rough":1,"semi":1,"finish":null}]}
    """

    @Test fun answersStainlessEndmillQuestion() {
        val data = DataFile.parse(json).endmills
        val reply = Assistant.answer("Potrzebuję frez do nierdzewki fi 10, jakie parametry?", Knowledge(Drills.EMPTY, Catalog.EMPTY, Materials.EMPTY, endmills = data))
        println(reply.text)
        assertTrue(reply.text, "vc 60–80 m/min, fz 0,03–0,04 mm/ząb → 1910–2546 obr/min" in reply.text)
        assertTrue(reply.text, "ECY-S5 10-22C10CFR.2-72" in reply.text)
        assertTrue(reply.text, "EC-A2" !in reply.text)
    }

    @Test fun warnsWhenWantedFlutesAreNotRecommended() {
        val data = DataFile.parse(json).endmills
        val reply = Assistant.answer("frez dwupiórowy do nierdzewki fi 10", Knowledge(Drills.EMPTY, Catalog.EMPTY, Materials.EMPTY, endmills = data))
        println(reply.text)
        assertTrue(reply.text, "nie ma frezów z 2 piórami" in reply.text)
        assertTrue(reply.text, "EC-A2" in reply.text)
    }

    @Test fun privateIscarEndmills() {
        val base = System.getenv("BAZA_KATALOG")?.let(::File)
        assumeTrue(base != null && File(base, "iscar_frezy.json").isFile)
        val data = DataFile.parse(File(base, "iscar_frezy.json").readText()).endmills
        assertTrue(data.tools.size > 2000)
        val reply = Assistant.answer("Potrzebuję frez dwupiórowy do nierdzewki jakie parametry?", Knowledge(Drills.EMPTY, Catalog.EMPTY, Materials.EMPTY, endmills = data))
        println(reply.text)
        assertTrue(reply.text, "ECY-S5" in reply.text)
        val withDiameter = Assistant.answer("frez do nierdzewki fi 10 4 pióra zgrubnie", Knowledge(Drills.EMPTY, Catalog.EMPTY, Materials.EMPTY, endmills = data))
        println(withDiameter.text)
        assertEquals(true, "obr/min" in withDiameter.text)
    }

    private val morse = """
        {"kind":"endmills","maker":"Morse","source":"MORSE_METRIC_2022.pdf",
         "tools":[{"code":"3402477","family":"MVM5021 - MVM5101","description":"Roughing","page":13,"DC":10.0,"APMX":22.0,"OAL":72.0,"DCONMS":10.0,"RE":0.5,"NOF":5.0,"table_group":0},
                  {"code":"3401827","family":"FAL2003","description":"","page":58,"DC":10.0,"APMX":22.0,"OAL":72.0,"DCONMS":10.0,"NOF":2.0,"table_group":1}],
         "materials":[],"guide":[],"priorities":[],
         "tables":[{"series":["MVM5021 - MVM5101"],"tables":[
            {"op":"Side milling","material":"Stainless Steels","iso":"M","vc":[70,110],"page":13,"fz":{"6-8":[0.025,0.045],"10-12":[0.04,0.05],"16-20":[0.05,0.065]}},
            {"op":"Slotting","material":"Stainless Steels","iso":"M","vc":[70,110],"page":13,"fz":{"6-8":[0.025,0.035],"10-12":[0.035,0.045],"16-20":[0.045,0.05]}}]},
           {"series":["FAL2003"],"tables":[{"op":"General","material":"Stainless Steel","iso":"M","vc":[40,100],"page":61,"fz":{"8-10":[0.03,0.05],"12-16":[0.03,0.06]}}]}]}
    """

    @Test fun answersFromMakerTablesForTwoFlutes() {
        val data = DataFile.parse(morse).endmills
        val reply = Assistant.answer("frez dwupiórowy do nierdzewki fi 10", Knowledge(Drills.EMPTY, Catalog.EMPTY, Materials.EMPTY, endmills = data))
        println(reply.text)
        assertTrue(reply.text, "Morse, FAL2003 (2 pióra)" in reply.text)
        assertTrue(reply.text, "vc 40–100 m/min, fz 0,03–0,05 mm/ząb" in reply.text)
        assertTrue(reply.text, "3401827" in reply.text)
        assertTrue(reply.text, "3402477" !in reply.text)
    }

    @Test fun fiveFlutesUseTheirOwnSeriesTable() {
        val data = DataFile.parse(morse).endmills
        val reply = Assistant.answer("frez 5 piór do nierdzewki fi 10", Knowledge(Drills.EMPTY, Catalog.EMPTY, Materials.EMPTY, endmills = data))
        assertTrue(reply.text, "MVM5021 - MVM5101 (5 piór)" in reply.text)
        assertTrue(reply.text, "rowek na pełną szerokość" in reply.text)
    }

    @Test fun privateMorseTwoFluteStainless() {
        val base = System.getenv("BAZA_KATALOG")?.let(::File)
        assumeTrue(base != null && File(base, "morse_frezy.json").isFile)
        val data = DataFile.parse(File(base, "iscar_frezy.json").readText()).endmills + DataFile.parse(File(base, "morse_frezy.json").readText()).endmills
        val reply = Assistant.answer("frez dwupiórowy do nierdzewki fi 10", Knowledge(Drills.EMPTY, Catalog.EMPTY, Materials.EMPTY, endmills = data))
        println(reply.text)
        assertTrue(reply.text, "Morse" in reply.text)
        assertTrue(reply.text, "(2 pióra)" in reply.text)
    }
}
