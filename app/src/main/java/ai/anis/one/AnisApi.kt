package ai.anis.one

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object AnisApi {
    private const val WORKER_URL = "https://anis-one-api.avk0899.workers.dev"

    suspend fun sendMessage(message: String): String =
        request("chat", message).optString("reply").ifBlank { "AI se jawab nahi mila." }

    suspend fun search(message: String): String =
        request("search", message).let { data ->
            val out = StringBuilder()
            val answer = data.optString("answer")
            if (answer.isNotBlank()) out.append(answer).append("\n\n")
            val results = data.optJSONArray("results")
            if (results != null) {
                for (i in 0 until results.length()) {
                    val item = results.optJSONObject(i) ?: continue
                    out.append(i + 1).append(". ").append(item.optString("title")).append("\n")
                    out.append(item.optString("content")).append("\n")
                    out.append(item.optString("url")).append("\n\n")
                }
            }
            out.toString().ifBlank { "Koi search result nahi mila." }
        }

    suspend fun research(message: String): String =
        request("research", message).optString("report").ifBlank { "Research report nahi mil saki." }

    private suspend fun request(action: String, message: String): JSONObject = withContext(Dispatchers.IO) {
        val connection = URL(WORKER_URL).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20000
            connection.readTimeout = 90000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            val payload = JSONObject().put("action", action).put("message", message).toString()
            connection.outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = JSONObject(response.ifBlank { "{}" })
            if (code !in 200..299) throw IllegalStateException(json.optString("error").ifBlank { "Server error ($code)" })
            json
        } finally { connection.disconnect() }
    }
}