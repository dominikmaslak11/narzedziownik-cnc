package pl.narzedziownik.cnc.domain

import org.json.JSONObject

/**
 * Model językowy dostaje tylko pytanie i ma je przepisać na polecenie zrozumiałe dla asystenta.
 * Nie odpowiada sam: cechy, wymiary i parametry zawsze pochodzą z danych w aplikacji.
 */
object AiCommand {
    val PROMPT = """
        Jesteś tłumaczem pytań tokarza i frezera CNC na polecenia wyszukiwarki narzędzi. Nie odpowiadasz na pytanie
        i nie podajesz cech, wymiarów ani parametrów od siebie. Zwracasz wyłącznie json w postaci
        {"command": "polecenie"} albo {"command": null, "reason": "krótko po polsku dlaczego"}.
        Dozwolone polecenia (liczby i oznaczenia wyłącznie z pytania, kropka lub przecinek dziesiętny):
        - "wiertło fi 8 węglik z chłodzeniem głębokość 40" (także: "bez chłodzenia", "składane na płytki", "na głowicę")
        - "tcap 25 płytki" (nazwa rodziny wiertła i średnica), "płytki SOMT 09" (jakie wiertło do płytki)
        - "rowek w otworze 12 szerokość 2 głębokość 1" (także: "podcięcie w otworze 12", "rowek czołowy w otworze 20 szerokość 3",
          "gwint w otworze 16 horn")
        - "materiał 1.4301" albo "materiał C45"
        - "gwint M20" albo "gwint M20x1.5 wewnętrzny"
        - "wiertło HSS fi 10 mosiądz" (parametry wiertła ze stali szybkotnącej; "powlekane" gdy złote z TiN)
        - "TDC 2 TT9080 nierdzewna odcinanie" (płytka T-Clamp TaeguTec; oznaczenie płytki z pytania)
        - "śrubka do MCLNR 2525M12" (części mocujące do noża lub wiertła), "do czego pasuje SR 34-533"
        - "obroty vc 180 fi 50"
        - sama cecha narzędzia, np. "CNMG 120408" albo "R105.2108.003.0.2"
        Jeżeli pytanie dotyczy czegoś innego (np. frezy, ceny, awarie maszyny), zwróć command null.
        Jeżeli brakuje danych, nie wymyślaj ich: pomiń je w poleceniu.
        Przykład: "mam otwór dwunastkę i muszę w nim zrobić kanałek na dwa milimetry" ->
        {"command": "rowek w otworze 12 szerokość 2"}
    """.trimIndent()

    data class Result(val command: String?, val reason: String = "")

    /** Treść żądania do API czatu DeepSeek. */
    fun request(question: String, previous: String?): String {
        val user = (previous?.let { "Poprzednie pytanie: $it\n" } ?: "") + "Pytanie: $question"
        fun message(role: String, content: String) = JSONObject().put("role", role).put("content", content)
        return JSONObject()
            .put("model", "deepseek-flash")
            .put("messages", org.json.JSONArray().put(message("system", PROMPT)).put(message("user", user)))
            .put("response_format", JSONObject().put("type", "json_object"))
            // Bez trybu rozumowania: szybciej, taniej i temperatura działa.
            .put("thinking", JSONObject().put("type", "disabled"))
            .put("temperature", 0)
            .put("max_tokens", 200)
            .toString()
    }

    /** Odczytuje odpowiedź API. Rzuca wyjątek, gdy nie ma w niej oczekiwanego jsona. */
    fun parse(response: String): Result {
        val content = JSONObject(response).getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").optString("content").trim()
        if (content.isEmpty()) throw org.json.JSONException("Pusta odpowiedź modelu")
        val json = JSONObject(content)
        if (!json.has("command")) throw org.json.JSONException("Brak pola command")
        val command = if (json.isNull("command")) null else json.getString("command").trim()
        return Result(
            // Model nie może zapisywać ani kasować pamięci użytkownika.
            command?.takeIf { it.isNotEmpty() && it.length <= 200 && !Assistant.changesMemory(it) },
            json.optString("reason").take(200),
        )
    }

    /** Liczby z polecenia, których nie było w pytaniach: mogły zostać zapisane słownie albo zmyślone. */
    fun addedNumbers(command: String, vararg questions: String?): List<String> {
        fun numbers(text: String) = Regex("""\d+(?:\.\d+)?""").findAll(Assistant.plain(text)).map { it.value }.toList()
        val asked = questions.filterNotNull().flatMap(::numbers)
        return numbers(command).filter { number -> asked.none { it == number } }.distinct()
    }
}
