package ai.anis.one
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
object AnisApi {
    // Update after deploying the ANIS ONE Worker.
    private const val WORKER_URL = "https://anis-gpt-api.avk0899.workers.dev"
    suspend fun sendMessage(message: String): String = withContext(Dispatchers.IO) {
        val connection = URL(WORKER_URL).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20000
            connection.readTimeout = 60000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.use { it.write(JSONObject().put("message", message).toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            val json = JSONObject(response.ifBlank { "{}" })
            if (code !in 200..299) throw IllegalStateException(json.optString("error").ifBlank { "Server error ($code)" })
            json.optString("reply").ifBlank { json.optString("error").ifBlank { "AI se jawab nahi mila. Dobara koshish karein." } }
        } finally { connection.disconnect() }
    }
}