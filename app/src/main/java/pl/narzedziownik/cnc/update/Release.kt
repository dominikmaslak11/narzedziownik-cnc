package pl.narzedziownik.cnc.update

import org.json.JSONObject

/** Wydanie z GitHub Releases, które zawiera plik APK. */
data class Release(
    val version: Version,
    val apkUrl: String,
    val apkSize: Long,
    /** Suma SHA-256 podana przez GitHub (hex, małe litery); null, gdy jej brak. */
    val sha256: String?,
) {
    companion object {
        fun parse(json: String): Release {
            val root = JSONObject(json)
            val tag = root.getString("tag_name")
            val version = requireNotNull(Version.parse(tag)) { "Nieznany format wersji: $tag" }
            val assets = root.getJSONArray("assets")
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                if (!asset.getString("name").endsWith(".apk")) continue
                val url = asset.getString("browser_download_url")
                require(url.startsWith("https://")) { "Adres APK nie jest HTTPS" }
                val digest = asset.optString("digest")
                return Release(
                    version = version,
                    apkUrl = url,
                    apkSize = asset.getLong("size"),
                    sha256 = digest.takeIf { it.startsWith("sha256:") }
                        ?.removePrefix("sha256:")?.lowercase(),
                )
            }
            error("Wydanie $tag nie zawiera pliku APK")
        }
    }
}

data class Version(val major: Int, val minor: Int, val patch: Int) : Comparable<Version> {
    override fun compareTo(other: Version): Int =
        compareValuesBy(this, other, Version::major, Version::minor, Version::patch)

    override fun toString() = "$major.$minor.$patch"

    companion object {
        private val PATTERN = Regex("""v?(\d+)\.(\d+)\.(\d+)""")

        fun parse(text: String): Version? {
            val m = PATTERN.matchEntire(text.trim()) ?: return null
            val (a, b, c) = m.destructured
            return Version(
                a.toIntOrNull() ?: return null,
                b.toIntOrNull() ?: return null,
                c.toIntOrNull() ?: return null,
            )
        }
    }
}
