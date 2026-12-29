package ai.anis.one

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.json.JSONTokener
import java.net.HttpURLConnection
import java.net.URL
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.tasks.await

data class AnisResult(val text: String, val sources: List<Pair<String, String>> = emptyList())

object AnisApi {
    private const val WORKER_URL = "https://anis-one-api.avk0899.workers.dev"

    suspend fun checkConnection(): String = withContext(Dispatchers.IO) {
        val connection = URL(WORKER_URL).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 12000
            connection.readTimeout = 12000
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IllegalStateException("API server returned HTTP $code")
            val json = parseObject(raw)
            if (json.optString("status") != "online") throw IllegalStateException("API server did not report online status")
            val caps = json.optJSONObject("capabilities")
            val available = listOf("chat", "webSearch", "deepResearch", "openai", "images", "news")
                .filter { caps?.optBoolean(it, false) == true }
            "Server online. Configured services: " + if (available.isEmpty()) "none" else available.joinToString(", ")
        } finally {
            connection.disconnect()
        }
    }

    suspend fun sendMessage(message: String, model: String = "Gemini"): String = request(if (model.equals("OpenAI", ignoreCase = true)) "openai" else "chat", message).text
    suspend fun webSearch(query: String): AnisResult = request("search", query)
    suspend fun deepResearch(query: String): AnisResult = request("research", query)
    suspend fun news(query: String): AnisResult = request("news", query)
    suspend fun generateImage(prompt: String): String = withContext(Dispatchers.IO) {
        val response = post("image", prompt, 120000)
        response.optString("imageBase64").takeIf { it.isNotBlank() }
            ?: throw IllegalStateException(response.optString("error").ifBlank { "Image service returned no image data." })
    }

    suspend fun search(query: String): String = format(webSearch(query))
    suspend fun research(query: String): String = format(deepResearch(query))
    suspend fun latestNews(query: String): String = format(news(query))

    private fun format(result: AnisResult): String = buildString {
        if (result.text.isNotBlank()) append(result.text)
        if (result.sources.isNotEmpty()) {
            if (isNotEmpty()) append("\n\n")
            append("Sources and articles:")
            result.sources.forEachIndexed { index, source ->
                append("\n\n").append(index + 1).append(". ").append(source.first)
                append("\n").append(source.second)
            }
        }
        if (isEmpty()) append("The service returned no readable results. Please try a different query.")
    }

    private suspend fun request(action: String, message: String): AnisResult = withContext(Dispatchers.IO) {
        val json = post(action, message, 90000)
        val text = json.optString("reply")
            .ifBlank { json.optString("answer") }
            .ifBlank { json.optString("message") }
        val sourcesValue = json.opt("sources") ?: json.opt("results") ?: json.opt("articles")
        val sources = mutableListOf<Pair<String, String>>()
        if (sourcesValue is JSONArray) {
            for (i in 0 until sourcesValue.length()) {
                val item = sourcesValue.opt(i)
                val title: String
                val url: String
                val description: String
                when (item) {
                    is JSONObject -> {
                        title = item.optString("title").ifBlank { item.optString("source") }.ifBlank { "Result ${i + 1}" }
                        url = item.optString("url")
                        description = item.optString("description").ifBlank { item.optString("content") }
                    }
                    is String -> {
                        title = "Source ${i + 1}"
                        url = item
                        description = ""
                    }
                    else -> continue
                }
                if (url.startsWith("https://") || url.startsWith("http://")) {
                    sources.add((if (description.isBlank()) title else "$title — $description") to url)
                }
            }
        }
        AnisResult(text, sources)
    }

    private suspend fun post(action: String, message: String, timeout: Int): JSONObject {
        val connection = URL(WORKER_URL).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20000
            connection.readTimeout = timeout
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            val idToken = FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
                ?: throw IllegalStateException("Sign in to your ANIS ONE account before using AI services.")
            connection.setRequestProperty("Authorization", "Bearer $idToken")
            val payload = JSONObject().put("action", action).put("message", message)
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val raw = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = parseObject(raw)
            if (code !in 200..299 || json.has("error")) {
                val detail = json.optString("error").ifBlank { json.optString("message") }
                throw IllegalStateException(detail.ifBlank { "ANIS ONE server error ($code). Please try again." })
            }
            return json
        } catch (e: Exception) {
            if (e is IllegalStateException) throw e
            throw IllegalStateException(
                when (e) {
                    is java.net.SocketTimeoutException -> "The AI service took too long to respond. Please try again."
                    is java.net.UnknownHostException -> "Internet or API server connection is unavailable."
                    else -> e.message ?: "Could not connect to ANIS ONE."
                }, e
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun parseObject(raw: String): JSONObject {
        if (raw.isBlank()) throw IllegalStateException("ANIS ONE server returned an empty response.")
        try {
            return JSONObject(raw)
        } catch (_: JSONException) {
            val value = JSONTokener(raw).nextValue()
            if (value is String) {
                try { return JSONObject(value) } catch (_: JSONException) { }
            }
            throw IllegalStateException("Unexpected response from ANIS ONE server. Please try again.")
        }
    }
}
