package pl.narzedziownik.cnc.domain

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AssistantMemoryTest {
    // Dane wymyślone na potrzeby testu.
    private val drills = Drills.parse(
        JSONObject(
            """{"kind":"drills","maker":"T","source":"t","items":[
          {"type":"body","code":"TCAP 22","DC":"22","page":0,"printed":22},
          {"type":"body","code":"TCAP 25R","DC":"25","MIID":"XCMT 1304","page":0,"printed":2},
          {"type":"insert","code":"XCMT 130404 TT","page":2,"tool_pages":[2]},
          {"type":"solid","code":"SCD 080-A","DC":"8.00","LU":"29","coolant":true,"page":1},
          {"type":"solid","code":"SCD 080-B","DC":"8.00","LU":"60","coolant":true,"page":1},
          {"type":"solid","code":"SCD 100-C","DC":"10.00","LU":"61","coolant":true,"page":1}]}""",
        ),
    )
    private val horn = Horn.parse(
        JSONObject(
            """{"kind":"horn","maker":"Horn","source":"t","items":[
          {"type":"insert","code":"R999.0200.A","operations":["rowek wewnętrzny"],"seats":["999001"],"w":"2","tmax":"2","Dmin":"8","page":1},
          {"type":"insert","code":"R999.0300.B","operations":["rowek wewnętrzny"],"seats":["999002"],"w":"3","tmax":"3","Dmin":"14","page":1},
          {"type":"holder","code":"B999.0012","operations":[],"seats":["999002"],"page":2}]}""",
        ),
    )

    private class Chat(var knowledge: Knowledge) {
        var topic: Topic? = null
        fun ask(text: String): Reply {
            val reply = Assistant.answer(text, knowledge, topic)
            if (reply.understood) topic = reply.topic
            return reply
        }
    }

    private fun chat(notes: List<MyTool> = emptyList()) = Chat(Knowledge(drills, Catalog.EMPTY, Materials.EMPTY, horn, notes))
    private fun Reply.saved() = links.filterIsInstance<Link.SaveNote>().single().entry

    @Test fun proposesNoteAndWaitsForConfirmation() {
        assertEquals(MyTool("TCAP 22", "płytka", "XCMT 11T304"), chat().ask("zapamiętaj: TCAP 22 płytka XCMT 11T304").saved())
        assertEquals(MyTool("TCAP 22", "płytka", "XCMT 11T304"), chat().ask("Zapamiętaj, że do TCAP 22 pasuje XCMT 11T304").saved().copy(kind = "płytka"))
        assertEquals(MyTool("B105.0016", "", "klucz T15"), chat().ask("zapisz B105.0016 = klucz T15").saved())
        assertTrue(chat().ask("zapamiętaj coś tam").links.isEmpty())
    }

    @Test fun takesToolFromPreviousQuestion() {
        val c = chat()
        c.ask("tcap 22")
        assertEquals(MyTool("TCAP 22", "płytka", "XCMT 99"), c.ask("zapamiętaj płytkę XCMT 99").saved())
    }

    @Test fun showsOwnNotesFirstAndOnlyForThatTool() {
        val note = MyTool("TCAP 22", "płytka", "XCMT 11T304")
        val c = chat(listOf(note))
        val reply = c.ask("jakie płytki do tcap22?")
        assertTrue(reply.text.startsWith("✔ Twój zapis: TCAP 22 → płytka XCMT 11T304"))
        assertTrue("✔ Twój zapis" !in c.ask("tcap 25").text)
        assertTrue(!note.mentionedIn("tcap 220"))
        assertTrue("XCMT 11T304" in c.ask("co pamiętasz?").text)
        assertEquals(listOf(Link.DeleteNote(note)), c.ask("zapomnij tcap 22").links)
    }

    @Test fun noteBookReplacesSameKind() {
        var stored: String? = null
        val book = NoteBook({ stored }, { stored = it })
        book.save(MyTool("TCAP 22", "płytka", "A"))
        book.save(MyTool("tcap22", "płytka", "B"))
        book.save(MyTool("TCAP 22", "gatunek", "G"))
        assertEquals(listOf("G", "B"), book.all().map { it.part })
        book.delete(book.all()[0])
        assertEquals(listOf("B"), book.all().map { it.part })
        stored = "zepsute"
        assertTrue(book.all().isEmpty())
    }

    @Test fun grooveFollowUps() {
        val c = chat()
        c.ask("rowek w otworze 16 szerokość 2")
        val wider = c.ask("szerokość 3")
        assertEquals(listOf("R999.0300.B"), wider.links.filterIsInstance<Link.ToHorn>().map { it.tool.code })
        assertTrue("B999.0012" in c.ask("a oprawka?").text)
        assertTrue("otwór ⌀ 10, szerokość 3" in c.ask("a otwór 10?").text)
    }

    @Test fun drillFollowUps() {
        val c = chat()
        c.ask("wiertło fi 8 z chłodzeniem")
        assertTrue("SCD 080-A" !in c.ask("głębokość 40").text)
        val other = c.ask("a fi 10?")
        assertTrue("SCD 100-C" in other.text && "od 40 mm" in other.text)
    }

    @Test fun familyAndSpeedFollowUps() {
        val c = chat()
        c.ask("tcap 22 płytki")
        assertTrue("XCMT 130404 TT" in c.ask("a 25?").text)
        // Tak klawiatura telefonu potrafi poprawić „fi”.
        assertTrue("1273 obr/min" in c.ask("obroty VC 200 ci 50").text)
        assertTrue("637 obr/min" in c.ask("a co 100").text)
        c.ask("obroty vc 200 fi 50")
        assertTrue("637 obr/min" in c.ask("a fi 100?").text)
    }

    @Test fun marksQuestionsThatLackNumbers() {
        assertTrue(chat().ask("kanałek w dwunastce na dwa").incomplete)
        assertTrue(chat().ask("obroty na pięćdziesiątce").incomplete)
        assertTrue(!chat().ask("rowek w otworze 16 szerokość 2").incomplete)
    }

    @Test fun findsMaterialByTradeName() {
        val materials = Materials.parse(
            JSONObject(
                """{"kind":"materials","maker":"T","source":"t","rows":[
                {"group":"S3","number":"9.9999","reference":"INCONEL alloy 625","page":1}]}""",
            ),
        )
        val reply = Assistant.answer("jakie parametry na Inconel 625?", Knowledge(drills, Catalog.EMPTY, materials, horn))
        assertTrue("grupa S3" in reply.text)
    }

    @Test fun findsAkkoDrillByMakerNameAndRatio() {
        val akko = Drills.parse(
            JSONObject(
                """{"kind":"drills","maker":"Akko","source":"t","items":[
                {"type":"body","code":"ATUM 25XD2 SP. 07T308","page":2,"printed":2,"DC":"25","LU":"50","MIID":"SPMX 07T308","XMAX":"0.5"},
                {"type":"body","code":"ATUM 25XD3 SP. 07T308","page":3,"printed":3,"DC":"25","LU":"75","MIID":"SPMX 07T308"},
                {"type":"insert","code":"SPMX07T308-VG3002","page":9,"printed":9,"tool_pages":[2,3],"FEED":"0.08–0.16"}]}""",
            ),
        )
        val reply = Assistant.answer("wiertło akko 25 3xd", Knowledge(akko, Catalog.EMPTY, Materials.EMPTY, Horn.EMPTY))
        assertTrue(reply.text, "ATUM 25XD3" in reply.text && "ATUM 25XD2" !in reply.text)
        assertTrue(reply.text, "SPMX07T308-VG3002" in reply.text)
        assertTrue(akko.items.last().facts.any { it.first.startsWith("Posuw") })
    }

    @Test fun unknownQuestionKeepsTopicAndWithoutTopicNothingIsGuessed() {
        val c = chat()
        c.ask("rowek w otworze 16 szerokość 2")
        assertTrue(!c.ask("dzień dobry").understood)
        assertTrue("Horn:" in c.ask("szerokość 3").text)
        assertNull(chat().ask("szerokość 3").topic)
        assertTrue(!chat().ask("a oprawka?").understood)
    }
}
