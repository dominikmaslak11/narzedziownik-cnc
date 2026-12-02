package pl.narzedziownik.cnc.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** „Mam nóż X, potrzebuję płytek do aluminium”: oprawka z katalogu plus materiał. Dane wymyślone. */
class HolderMaterialTest {
    private val catalog = Catalog.parse(
        """{"maker":"Test","source":"t.pdf","holders":[
          {"code":"S25S SVQCR-16","family":"A/S-SVQCR","page":1,"SSC":"VC.. 1604","MIID":"VCMT 160404","DMIN":"32.00"},
          {"code":"S25S SVQCL-16","family":"A/S-SVQCR","page":1,"SSC":"VC.. 1604","MIID":"VCMT 160404"},
          {"code":"S32T SDUCR-11","family":"A/S-SDUCR","page":2,"SSC":"DC.. 11T3","MIID":"DCMT 11T304"}],
         "inserts":[
          {"code":"VCGT 160404-AS","family":"VCGT-AS: Inserts for Machining Aluminum","page":3,
           "grades":[{"iso":"N","grade":"ICX1"},{"iso":"N","grade":"ICX2"}],"AP":"0.5–3.0","FN":"0.05–0.25"},
          {"code":"VCMT 160404-SM","family":"VCMT-SM: Semi-Finishing","page":4,
           "grades":[{"iso":"P","grade":"ICX3"},{"iso":"N","grade":"ICX2"}],"AP":"0.5–2.5","FN":"0.05–0.25"},
          {"code":"VCMT 160408-M3","family":"VCMT-M3: Steel","page":4,"grades":[{"iso":"P","grade":"ICX3"}]},
          {"code":"VCMT 110304-M3","family":"VCMT-M3: Steel","page":4,"grades":[{"iso":"N","grade":"ICX2"}]},
          {"code":"DCMT 11T304-M3","family":"DCMT: Steel","page":5,"grades":[{"iso":"N","grade":"ICX2"}]}]}""",
    )
    private val knowledge = Knowledge(Drills.EMPTY, catalog, Materials.EMPTY)

    @Test fun listsInsertsForTheHolderAndMaterial() {
        val reply = Assistant.answer("Mam nóż s25s svqcr-16 iscar, potrzebuję pasujące płytki do aluminium", knowledge)
        assertTrue(reply.text, "S25S SVQCR-16" in reply.text)
        assertTrue("Zrobione do aluminium" in reply.text)
        val aluminium = reply.text.indexOf("VCGT 160404-AS")
        val other = reply.text.indexOf("VCMT 160404-SM")
        assertTrue(aluminium in 0 until other)
        assertTrue("ICX1, ICX2; ap 0,5–3,0; f 0,05–0,25" in reply.text)
        // Płytka innego rozmiaru ani innego kształtu nie pasuje.
        assertFalse("VCMT 110304-M3" in reply.text)
        assertFalse("DCMT 11T304" in reply.text)
        // Płytka bez gatunku do tej grupy nie wchodzi.
        assertFalse("VCMT 160408-M3" in reply.text)
    }

    @Test fun saysWhenNoInsertHasTheGroup() {
        val reply = Assistant.answer("S25S SVQCR-16 płytki do nierdzewki", knowledge)
        assertTrue(reply.text, "nie ma płytek tej oprawki dla grupy M" in reply.text)
    }

    @Test fun staysQuietWithoutMaterialOrHolder() {
        assertFalse("Zrobione do aluminium" in Assistant.answer("S25S SVQCR-16", knowledge).text)
        assertFalse("Zrobione do aluminium" in Assistant.answer("płytki do aluminium", knowledge).text)
    }
}
