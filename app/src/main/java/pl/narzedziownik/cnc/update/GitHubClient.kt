package pl.narzedziownik.cnc.update

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class GitHubClient(private val repo: String) {

    suspend fun latestRelease(): Release = withContext(Dispatchers.IO) {
        val connection = open("https://api.github.com/repos/$repo/releases/latest")
        try {
            connection.setRequestProperty("Accept", "application/vnd.github+json")
            checkOk(connection)
            Release.parse(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }

    /** Pobiera APK i sprawdza rozmiar oraz sumę SHA-256. */
    suspend fun download(release: Release, target: File, onProgress: (Float) -> Unit) =
        withContext(Dispatchers.IO) {
            val connection = open(release.apkUrl)
            try {
                checkOk(connection)
                val digest = MessageDigest.getInstance("SHA-256")
                var done = 0L
                connection.inputStream.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            ensureActive()
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            done += n
                            onProgress((done.toFloat() / release.apkSize).coerceIn(0f, 1f))
                        }
                    }
                }
                if (done != release.apkSize) throw IOException("Niepełny plik: $done z ${release.apkSize} B")
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (release.sha256 != null && release.sha256 != actual) {
                    target.delete()
                    throw IOException("Błędna suma kontrolna pobranego pliku")
                }
            } finally {
                connection.disconnect()
            }
        }

    private fun open(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
        connectTimeout = 8_000
        readTimeout = 20_000
        useCaches = false
        setRequestProperty("User-Agent", "NarzedziownikCNC")
    }

    private fun checkOk(connection: HttpURLConnection) {
        val code = connection.responseCode
        if (code != HttpURLConnection.HTTP_OK) throw IOException("GitHub odpowiedział kodem $code")
    }
}
