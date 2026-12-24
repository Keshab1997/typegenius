package com.keshabstudios.typegenius

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

class AiHubException(val code: String, message: String) : Exception(message) {
    val userMessage: String
        get() = when (code) {
            "AUTH_MISSING", "AUTH_FAILED" ->
                "AI Hub rejected this build's credentials. Rebuild with a valid AI_HUB_APP_TOKEN."
            "APP_DISABLED" -> "This Connected App is paused in AI Key Hub."
            "APP_QUOTA_EXCEEDED" -> "Daily AI quota reached. Try again tomorrow."
            "TIMEOUT" -> "AI Hub did not respond in time. Check your connection."
            "NETWORK_ERROR" -> "No connection to AI Hub. Typing still works offline."
            "EMPTY_RESPONSE" -> "AI Hub returned an empty reply. Please retry."
            "ALL_KEYS_EXHAUSTED" -> "No AI provider is available right now. Please retry."
            else -> message ?: "AI request failed ($code)."
        }

    val isRetryable: Boolean
        get() = code in setOf("TIMEOUT", "NETWORK_ERROR", "ALL_KEYS_EXHAUSTED", "NO_VISION_KEYS")
}

data class AiResult(val text: String, val model: String = "", val provider: String = "")

/**
 * Calls the existing AI Key Hub native endpoint:
 *   POST {hubUrl}/functions/v1/ai-chat  (x-app-id / x-app-token headers)
 * Same contract as `client_dart`'s AiHubClient and TypeGenius'
 * Dart AiKeyHubClient. Runs on a background thread; never on the UI thread.
 * The app token is never logged.
 */
class AiHubClient(private val settings: ImeSettings) {

    fun complete(
        messages: List<Pair<String, String>>,
        feature: String,
        maxTokens: Int = 512,
    ): AiResult {
        if (!settings.hasAiConfig) {
            throw AiHubException("AUTH_MISSING", "Hub URL, App ID and App Token are required.")
        }
        var lastError: AiHubException? = null
        // Two attempts: one retry for transient failures (hub already fails
        // over across provider keys server-side, so one retry is enough).
        for (attempt in 1..2) {
            try {
                return postOnce(messages, feature, maxTokens)
            } catch (e: AiHubException) {
                lastError = e
                if (!e.isRetryable) throw e
                if (attempt == 1) {
                    try {
                        Thread.sleep(300L)
                    } catch (_: InterruptedException) {
                        Thread.currentThread().interrupt()
                        throw e
                    }
                }
            }
        }
        throw lastError ?: AiHubException("NETWORK_ERROR", "AI request failed.")
    }

    private fun postOnce(
        messages: List<Pair<String, String>>,
        feature: String,
        maxTokens: Int,
    ): AiResult {
        val body = JSONObject()
        val array = JSONArray()
        for ((role, content) in messages) {
            array.put(JSONObject().put("role", role).put("content", content))
        }
        body.put("messages", array)
        body.put("feature", feature.take(64))
        body.put("tier", settings.tier.ifBlank { "fast" })
        body.put("temperature", 0.35)
        body.put("max_tokens", maxTokens.coerceIn(1, 16384))
        body.put("eco", true)
        if (settings.model.isNotBlank() && settings.model != "auto") {
            body.put("model", settings.model)
        }
        if (settings.provider.isNotBlank()) {
            body.put("provider", settings.provider)
        }

        val url = try {
            URL(endpoint()).takeIf { it.protocol.equals("https", ignoreCase = true) ||
                it.protocol.equals("http", ignoreCase = true) }
                ?.takeIf { it.host.isNotBlank() }
                ?: throw AiHubException("INVALID_CONFIG", "AI Hub URL must be an HTTP(S) address.")
        } catch (e: AiHubException) {
            throw e
        } catch (_: Exception) {
            throw AiHubException("INVALID_CONFIG", "AI Hub URL must be an HTTP(S) address.")
        }
        val connection = try {
            url.openConnection() as HttpURLConnection
        } catch (_: Exception) {
            throw AiHubException("NETWORK_ERROR", "Could not reach AI Hub.")
        }
        connection.apply {
            requestMethod = "POST"
            connectTimeout = 12_000
            readTimeout = 35_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("x-app-id", settings.appId.trim())
            setRequestProperty("x-app-token", settings.appToken.trim())
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.use { readBounded(it, MAX_RESPONSE_BYTES) } ?: ""
            if (status !in 200..299) throw failureFrom(status, text)
            return parseSuccess(text)
        } catch (e: SocketTimeoutException) {
            throw AiHubException("TIMEOUT", "AI Hub did not respond in time.")
        } catch (e: AiHubException) {
            throw e
        } catch (e: IOException) {
            throw AiHubException("NETWORK_ERROR", "Could not reach AI Hub.")
        } finally {
            connection.disconnect()
        }
    }

    private fun endpoint(): String {
        var url = settings.hubUrl.trim()
        while (url.endsWith("/")) url = url.dropLast(1)
        val suffix = "/functions/v1/ai-chat"
        return if (url.endsWith(suffix)) url else url + suffix
    }

    private fun parseSuccess(body: String): AiResult {
        val json = try {
            JSONObject(body)
        } catch (_: Exception) {
            throw AiHubException("EMPTY_RESPONSE", "AI Hub returned a non-JSON response.")
        }
        val text = json.optString("text", "").trim()
        if (text.isEmpty()) {
            throw AiHubException("EMPTY_RESPONSE", "AI Hub returned an empty reply.")
        }
        return AiResult(
            text = text,
            model = json.optString("model", ""),
            provider = json.optString("provider", ""),
        )
    }

    private fun failureFrom(status: Int, body: String): AiHubException {
        var code = "HTTP_$status"
        var message = "HTTP $status"
        try {
            val json = JSONObject(body)
            val error = json.optJSONObject("error")
            if (error != null) {
                code = error.optString("code", code)
                message = error.optString("message", message)
            } else if (json.has("error")) {
                message = json.optString("error", message)
            }
        } catch (_: Exception) {
            // Keep the HTTP fallback.
        }
        // Treat 408/429/5xx as retryable via NETWORK-ish code mapping: the
        // retry loop keys off isRetryable, and the hub codes for these are
        // already transient at the server. Map bare HTTP failures:
        val mapped = when {
            code.startsWith("HTTP_") && (status == 408 || status == 429 || status >= 500) ->
                "ALL_KEYS_EXHAUSTED"
            else -> code
        }
        // Server-provided text is untrusted and must never echo a credential.
        return AiHubException(mapped, if (message.contains(settings.appToken) && settings.appToken.isNotBlank())
            "AI request failed (HTTP $status)." else message)
    }

    private fun readBounded(stream: java.io.InputStream, maxBytes: Int): String {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        while (total < maxBytes) {
            val read = stream.read(buf, 0, minOf(buf.size, maxBytes - total))
            if (read <= 0) break
            out.write(buf, 0, read)
            total += read
        }
        return out.toString(Charsets.UTF_8.name())
    }

    companion object {
        private const val MAX_RESPONSE_BYTES = 256 * 1024
    }
}
