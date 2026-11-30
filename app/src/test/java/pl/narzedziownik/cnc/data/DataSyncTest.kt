package pl.narzedziownik.cnc.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DataSyncTest {
    @get:Rule val folder = TemporaryFolder()

    private fun speeds(value: Int) =
        """{"kind":"speeds","sources":{"X":"x.pdf"},"rows":[
           {"maker":"X","iso":"P","group":"1","material":"m","grade":"g","start":$value,"page":1}]}"""

    private class FakeRemote(var files: Map<String, Pair<String, String>>) : RemoteData {
        var downloads = 0
        override fun list() = files.map { (name, f) -> RemoteFile(name, f.first, f.second.length.toLong()) }
        override fun download(file: RemoteFile): ByteArray {
            downloads++
            return files.getValue(file.name).second.encodeToByteArray()
        }
    }

    private class Memory : SyncMemory {
        override var entries: Map<String, Pair<String, String>> = emptyMap()
    }

    @Test fun downloadsOnlyChangesAndKeepsGoodDataOnError() {
        val dir = folder.newFolder()
        val remote = FakeRemote(mapOf("a.json" to ("1" to speeds(100))))
        val sync = DataSync(remote, dir, Memory())
        assertEquals(SyncResult(1, 0, emptyList()), sync.run())
        val local = File(dir, "predkosci.json")
        assertTrue("100" in local.readText())

        assertEquals(0, sync.run().downloaded)
        assertEquals(1, remote.downloads)

        remote.files = mapOf("a.json" to ("2" to "zepsuty plik"))
        assertEquals(1, sync.run().failed.size)
        assertTrue("100" in local.readText())

        remote.files = mapOf("a.json" to ("3" to speeds(222)))
        assertEquals(1, sync.run().downloaded)
        assertTrue("222" in local.readText())
        assertEquals(listOf("predkosci.json"), dir.list()!!.toList())
    }

    @Test fun redownloadsDeletedFileAndRemovesWithdrawnOnes() {
        val dir = folder.newFolder()
        val manual = File(dir, "reczny.json").apply { writeText("x") }
        val remote = FakeRemote(mapOf("a.json" to ("1" to speeds(100))))
        val sync = DataSync(remote, dir, Memory())
        sync.run()
        File(dir, "predkosci.json").delete()
        assertEquals(1, sync.run().downloaded)
        // Pusta lista niczego nie kasuje.
        remote.files = emptyMap()
        assertEquals(0, sync.run().removed)
        remote.files = mapOf("b.json" to ("9" to "zepsuty"))
        assertEquals(1, sync.run().removed)
        assertEquals(listOf(manual.name), dir.list()!!.toList())
    }

    @Test fun listTakesOnlySimpleJsonFiles() {
        fun entry(name: String, type: String = "file") = """{"name":"$name","type":"$type","sha":"s","size":1}"""
        val json = listOf(entry("a.json"), entry("README.md"), entry("kat.json", "dir"), entry("../x.json"), entry(".ukryty.json"))
        assertEquals(listOf("a.json"), RemoteFile.parseList(json.joinToString(",", "[", "]")).map { it.name })
    }
}
