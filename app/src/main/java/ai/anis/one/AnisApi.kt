package ai.anis.one

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

data class AnisResult(val text: String, val sources: List<Pair<String, String>> = emptyList())

object AnisApi {
    private const val WORKER_URL = "https://anis-one-api.avk0899.workers.dev"

    suspend fun sendMessage(message: String): String = request("chat", message).text
    suspend fun webSearch(query: String): AnisResult = request("search", query)
    suspend fun deepResearch(query: String): AnisResult = request("research", query)
    suspend fun news(query: String): AnisResult = request("news", query)
    suspend fun generateImage(prompt: String): String = withContext(Dispatchers.IO) {
        val connection = URL(WORKER_URL).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20000
            connection.readTimeout = 120000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            val payload = JSONObject().put("action", "image").put("message", prompt)
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val raw = (if (code in 200..299) connection.inputStream else connection.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = JSONObject(raw.ifBlank { "{}" })
            if (code !in 200..299) throw IllegalStateException(json.optString("error").ifBlank { "Image service error ($code)" })
            json.optString("imageBase64").takeIf { it.isNotBlank() } ?: throw IllegalStateException("No image returned")
        } finally { connection.disconnect() }
    }

    suspend fun search(query: String): String = format(webSearch(query))
    suspend fun research(query: String): String = format(deepResearch(query))
    suspend fun latestNews(query: String): String = format(news(query))

    private fun format(result: AnisResult): String = buildString {
        append(result.text)
        if (result.sources.isNotEmpty()) {
            append("\n\nSources:")
            result.sources.forEachIndexed { index, source ->
                append("\n").append(index + 1).append(". ").append(source.first).append("\n").append(source.second)
            }
        }
    }

    private suspend fun request(action: String, message: String): AnisResult = withContext(Dispatchers.IO) {
        val connection = URL(WORKER_URL).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20000
            connection.readTimeout = 90000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            val payload = JSONObject().put("action", action).put("message", message)
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = JSONObject(raw.ifBlank { "{}" })
            if (code !in 200..299) throw IllegalStateException(json.optString("error").ifBlank { "Server error ($code)" })
            val text = json.optString("reply").ifBlank { json.optString("answer") }
            val sourcesJson = json.optJSONArray("sources") ?: json.optJSONArray("results") ?: json.optJSONArray("articles")
            val sources = buildList {
                if (sourcesJson != null) for (i in 0 until sourcesJson.length()) {
                    val item = sourcesJson.optJSONObject(i) ?: continue
                    val title = item.optString("title").ifBlank { item.optString("source") }
                    val url = item.optString("url")
                    if (url.startsWith("https://") || url.startsWith("http://")) add(title to url)
                }
            }
            AnisResult(text.ifBlank { "No response was returned." }, sources)
        } finally {
            connection.disconnect()
        }
    }
}