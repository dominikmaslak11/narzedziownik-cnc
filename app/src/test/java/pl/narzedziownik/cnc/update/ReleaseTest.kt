package pl.narzedziownik.cnc.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseTest {
    private fun json(tag: String, assets: String) = """{"tag_name":"$tag","assets":[$assets]}"""
    private val apk = """{"name":"a.apk","browser_download_url":"https://example.com/a.apk","size":10,"digest":"sha256:ABCD"}"""

    @Test fun versionsCompareNumerically() {
        assertTrue(Version.parse("v0.10.0")!! > Version.parse("0.9.9")!!)
        assertTrue(Version.parse("1.0.0")!! > Version.parse("0.99.99")!!)
        assertEquals(Version(0, 1, 0), Version.parse("v0.1.0"))
    }

    @Test fun rejectsUnknownVersionFormats() {
        listOf("", "1.0", "v1.0.0-beta", "99999999999.0.0").forEach { assertNull(it, Version.parse(it)) }
    }

    @Test fun parsesApkAsset() {
        val notes = """{"name":"notes.txt","browser_download_url":"https://example.com/n","size":1}"""
        val release = Release.parse(json("v0.2.0", "$notes,$apk"))
        assertEquals(Version(0, 2, 0), release.version)
        assertEquals("https://example.com/a.apk", release.apkUrl)
        assertEquals("abcd", release.sha256)
    }

    @Test fun rejectsReleaseWithoutApkOrWithPlainHttp() {
        assertThrows(IllegalStateException::class.java) { Release.parse(json("v0.2.0", "")) }
        assertThrows(IllegalArgumentException::class.java) {
            Release.parse(json("v0.2.0", apk.replace("https://", "http://")))
        }
    }
}
