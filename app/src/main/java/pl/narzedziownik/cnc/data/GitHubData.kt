package pl.narzedziownik.cnc.data

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Pliki z prywatnego repozytorium, odczytywane tokenem tylko do odczytu. */
class GitHubData(private val repo: String, private val token: String) : RemoteData {

    override fun list() = RemoteFile.parseList(get("contents", "application/vnd.github+json", LIST_LIMIT).decodeToString())

    override fun download(file: RemoteFile) =
        get("contents/${file.name}", "application/vnd.github.raw+json", DataSync.MAX_SIZE)

    private fun get(path: String, accept: String, limit: Long): ByteArray {
        val connection = URL("https://api.github.com/repos/$repo/$path").openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 8_000
            connection.readTimeout = 30_000
            connection.useCaches = false
            // Token nie może pójść pod inny adres.
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Authorization", "Bearer $token")
            connection.setRequestProperty("Accept", accept)
            connection.setRequestProperty("User-Agent", "NarzedziownikCNC")
            when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_OK -> Unit
                401 -> throw IOException("GitHub odrzucił token (błędny albo wygasł)")
                403, 404 -> throw IOException("Token nie ma dostępu do repozytorium z danymi (kod $code)")
                else -> throw IOException("GitHub odpowiedział kodem $code")
            }
            return connection.inputStream.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    out.write(buffer, 0, n)
                    if (out.size() > limit) throw IOException("Odpowiedź jest za duża")
                }
                out.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
    }

    private companion object {
        const val LIST_LIMIT = 1024L * 1024
    }
}
