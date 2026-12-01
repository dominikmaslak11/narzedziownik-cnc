package pl.narzedziownik.cnc.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class TaegutecTurningTest {
    @Test fun privateTurningDataMatchesHoldersAndSpeeds() {
        val base = System.getenv("BAZA_KATALOG")?.let(::File)
        assumeTrue(base != null && File(base, "taegutec_toczenie.json").isFile)
        fun read(name: String) = DataFile.parse(File(base, name).readText())
        val catalog = read("taegutec_toczenie.json").catalog
        val holder = catalog.searchHolders("MWLNR 2525").first()
        val inserts = catalog.insertsFor(holder)
        assertTrue(holder.referenceInsert, inserts.any { it.code == "WNMG 080408 EM" })
        assertTrue(inserts.all { it.code.startsWith("WN") })
        val insert = inserts.first { it.code == "WNMG 080408 EM" }
        assertTrue(insert.dimensions.any { it.first.startsWith("Posuw") && it.second == "0.12–0.45" })
        assertTrue(catalog.holdersFor(insert).isNotEmpty())
        val without = catalog.holders.count { catalog.insertsFor(it).isEmpty() }
        println("Toczenie TaeguTec: płytki ${catalog.inserts.size}, oprawki ${catalog.holders.size}, bez płytki $without")
        println(catalog.holders.filter { catalog.insertsFor(it).isEmpty() }.groupBy { it.referenceInsert }
            .map { "${it.key}:${it.value.size}:${it.value.first().code}" })
        val speeds = read("predkosci.json").speeds
        val groups = speeds.groups(Material.P, "TaeguTec")
        // Każdy materiał raz, choć gatunki leżą na różnych stronach.
        assertEquals(groups.size, groups.map { it.group }.distinct().size)
        val grades = speeds.grades(groups.first { it.group == "1" })
        assertEquals(grades.size, grades.map { it.grade }.distinct().size)
        assertEquals(310 to 580, grades.first { it.grade == "TT8105B" }.let { it.min!! to it.max!! })
    }
}
