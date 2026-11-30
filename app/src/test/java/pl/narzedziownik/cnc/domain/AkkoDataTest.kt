package pl.narzedziownik.cnc.domain

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Sprawdza prywatne dane Akko, gdy są na komputerze (zmienna AKKO). */
class AkkoDataTest {
    @Test fun everyBodyHasInsert() {
        val file = System.getenv("AKKO")?.let(::File)
        assumeTrue(file != null && file.isFile)
        val drills = Drills.parse(JSONObject(file!!.readText()))
        val bodies = drills.items.filter { it.kind == DrillKind.INSERT_BODY }
        assertEquals(417, bodies.size)
        for (body in bodies) {
            val inserts = drills.matching(body)
            assertEquals(body.code, 1, inserts.size)
            val wanted = body.referenceTool.replace(" ", "")
            assertTrue(body.code, inserts.single().code.startsWith(wanted))
        }
    }
}
