package pl.narzedziownik.cnc.data

import pl.narzedziownik.cnc.domain.AiCommand
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

interface Interpreter {
    fun interpret(question: String, previous: String?): AiCommand.Result
}

/** Wysyła do DeepSeek wyłącznie treść pytania i poprzedniego pytania. */
class DeepSeekClient(private val key: String) : Interpreter {

    override fun interpret(question: String, previous: String?): AiCommand.Result {
        val connection = URL("https://api.deepseek.com/chat/completions").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 10_000
            connection.readTimeout = 30_000
            connection.instanceFollowRedirects = false
            connection.doOutput = true
            connection.setRequestProperty("Authorization", "Bearer $key")
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.use { it.write(AiCommand.request(question, previous).encodeToByteArray()) }
            when (val code = connection.responseCode) {
                HttpURLConnection.HTTP_OK -> Unit
                401 -> throw IOException("DeepSeek odrzucił klucz API")
                402 -> throw IOException("Brak środków na koncie DeepSeek")
                429 -> throw IOException("Za dużo zapytań, spróbuj za chwilę")
                else -> throw IOException("DeepSeek odpowiedział kodem $code")
            }
            return AiCommand.parse(connection.inputStream.bufferedReader().use { it.readText() })
        } finally {
            connection.disconnect()
        }
    }
}
