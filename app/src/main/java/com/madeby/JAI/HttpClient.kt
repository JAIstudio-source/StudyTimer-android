package com.madeby.JAI

import java.net.HttpURLConnection
import java.net.URL

data class HttpResponse(
    val code: Int,
    val body: String
) {
    val isSuccessful: Boolean get() = code in 200..299
}

/**
 * Shared HTTP client enforcing consistent timeouts, UTF-8 encoding, and connection cleanup.
 */
object HttpClient {
    private const val DEFAULT_TIMEOUT_MS = 10_000

    fun request(
        urlString: String,
        method: String = "GET",
        headers: Map<String, String> = emptyMap(),
        body: String? = null,
        timeoutMs: Int = DEFAULT_TIMEOUT_MS
    ): HttpResponse {
        val conn = URL(urlString).openConnection() as HttpURLConnection
        return try {
            conn.requestMethod = method
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            for ((k, v) in headers) {
                conn.setRequestProperty(k, v)
            }
            if (body != null) {
                conn.doOutput = true
                conn.outputStream.use { os ->
                    os.write(body.toByteArray(Charsets.UTF_8))
                }
            }
            val code = conn.responseCode
            val text = try {
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                stream?.bufferedReader()?.use { it.readText() } ?: ""
            } catch (_: Exception) {
                ""
            }
            HttpResponse(code, text)
        } finally {
            conn.disconnect()
        }
    }

    fun supabaseHeaders(anonKey: String, bearerToken: String = anonKey, extra: Map<String, String> = emptyMap()): Map<String, String> {
        val map = LinkedHashMap<String, String>(4 + extra.size)
        map["apikey"] = anonKey
        map["Authorization"] = "Bearer $bearerToken"
        map["Content-Type"] = "application/json"
        map.putAll(extra)
        return map
    }
}
