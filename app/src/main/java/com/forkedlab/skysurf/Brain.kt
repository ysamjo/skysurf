package com.forkedlab.skysurf

import com.forkedlab.skysurf.core.LineBuffer
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

class BrainError(message: String) : Exception(message)

/**
 * Talks to the official Gemini API with streaming. Plain HTTP on purpose: no extra libraries to load at start,
 * and a line can be acted on the moment it arrives.
 */
class Brain(private val config: Config) {
    @Volatile private var live: HttpURLConnection? = null
    @Volatile var cancelled = false; private set

    class Reply(val text: String, val stop: String, val cached: Long, val input: Long, val output: Long, val written: Long = 0)

    fun begin() { cancelled = false }
    fun cancel() {
        cancelled = true
        val c = live
        Thread { runCatching { c?.disconnect() } }.start()
    }

    /** Opens the connection while the person is still talking, so the first request doesn't pay for the handshake. */
    fun warmUp() = Thread {
        runCatching {
            (URL(ENDPOINT).openConnection() as HttpURLConnection).run {
                requestMethod = "HEAD"; connectTimeout = 3000; readTimeout = 3000
                responseCode
                (errorStream ?: inputStream)?.use { it.readBytes() }
            }
        }
    }.start()

    private class Silent(e: Exception) : Exception(e)

    /** An answer normally starts within about a second. If nothing at all comes back, ask once more on a new one. */
    fun ask(system: String, messages: JSONArray, onFirstText: () -> Unit, onLine: (String) -> Unit): Reply =
        try { once(system, messages, onFirstText, onLine, 6000) } catch (_: Silent) {
            try { once(system, messages, onFirstText, onLine, 12000) } catch (e: Silent) {
                throw BrainError("No connection to Gemini (${e.cause?.javaClass?.simpleName}).")
            }
        }

    private fun once(system: String, messages: JSONArray, onFirstText: () -> Unit, onLine: (String) -> Unit, patience: Int): Reply {
        val key = config.apiKey
        if (key.isEmpty()) throw BrainError("Add your Gemini API key in the app first.")
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", system))))
            .put("contents", contents(messages))
            .put("generationConfig", JSONObject().put("maxOutputTokens", 4096))
        val c = URL("$ENDPOINT/models/${config.model}:streamGenerateContent?alt=sse").openConnection() as HttpURLConnection
        live = c
        var answered = false
        try {
            if (cancelled) throw BrainError("cancelled")
            c.requestMethod = "POST"; c.doOutput = true
            c.connectTimeout = 4000; c.readTimeout = patience
            c.setRequestProperty("content-type", "application/json")
            c.setRequestProperty("x-goog-api-key", key)
            val bytes = body.toString().toByteArray()
            c.setFixedLengthStreamingMode(bytes.size)
            c.outputStream.use { it.write(bytes) }
            val code = c.responseCode; answered = true
            if (code != 200) {
                val e = c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw BrainError(message(e).take(200))
            }
            return stream(c, onFirstText, onLine)
        } catch (e: IOException) {
            if (cancelled) return Reply("", "cancelled", 0, 0, 0)
            if (!answered) throw Silent(e)
            throw BrainError("No connection to Gemini (${e.javaClass.simpleName}).")
        } finally { live = null }
    }

    private fun stream(c: HttpURLConnection, onFirstText: () -> Unit, onLine: (String) -> Unit): Reply {
        val all = StringBuilder()
        val lines = LineBuffer { if (!cancelled) onLine(it) }
        var stop = ""; var first = true; var cached = 0L; var input = 0L; var output = 0L
        c.inputStream.bufferedReader().use { r ->
            while (!cancelled) {
                val s = r.readLine() ?: break
                if (!s.startsWith("data:")) continue
                val raw = s.substring(5).trim()
                if (raw.isEmpty() || raw == "[DONE]") break
                val events = runCatching { JSONArray(raw) }.getOrNull() ?: JSONArray().put(JSONObject(raw))
                for (i in 0 until events.length()) {
                    val d = events.getJSONObject(i)
                    d.optJSONObject("error")?.let { throw BrainError(it.optString("message", "Gemini error").take(200)) }
                    d.optJSONObject("usageMetadata")?.let { u ->
                        cached = u.optLong("cachedContentTokenCount")
                        input = u.optLong("promptTokenCount") + cached
                        output = u.optLong("candidatesTokenCount")
                    }
                    val candidates = d.optJSONArray("candidates") ?: continue
                    for (j in 0 until candidates.length()) {
                        val candidate = candidates.getJSONObject(j)
                        val parts = candidate.optJSONArray("content") ?: continue
                        for (k in 0 until parts.length()) {
                            parts.optJSONObject(k)?.optString("text")?.takeIf { it.isNotEmpty() }?.let { t ->
                                if (first) { first = false; onFirstText() }
                                all.append(t); lines.add(t)
                            }
                        }
                        candidate.optString("finishReason").takeIf { it.isNotBlank() }?.let { stop = reason(it) }
                    }
                    if (stop.isNotBlank()) break
                }
            }
        }
        // A half-written last line after the length limit could be a wrong action, so it is dropped.
        if (stop != "max_tokens" && stop != "refusal") lines.end()
        return Reply(all.toString(), if (cancelled) "cancelled" else stop, cached, input, output)
    }

    /** Claude's messages become Gemini contents; images stay base64 JPEGs. */
    private fun contents(messages: JSONArray): JSONArray {
        val out = JSONArray()
        for (i in 0 until messages.length()) {
            val m = messages.getJSONObject(i)
            val parts = JSONArray()
            val blocks = m.optJSONArray("content") ?: continue
            for (j in 0 until blocks.length()) {
                val b = blocks.getJSONObject(j)
                if (b.optString("type") == "image") {
                    val data = b.optJSONObject("source")?.optString("data").orEmpty()
                    if (data.isNotBlank()) parts.put(JSONObject().put("inlineData",
                        JSONObject().put("mimeType", "image/jpeg").put("data", data)))
                } else {
                    b.optString("text").takeIf { it.isNotBlank() }?.let { parts.put(JSONObject().put("text", it)) }
                }
            }
            if (parts.length() > 0) out.put(JSONObject()
                .put("role", if (m.optString("role") == "assistant") "model" else "user")
                .put("parts", parts))
        }
        return out
    }

    private fun reason(r: String) = when (r) {
        "STOP" -> "stop"
        "MAX_TOKENS" -> "max_tokens"
        "SAFETY", "RECITATION", "BLOCKLIST", "PROHIBITED_CONTENT", "SPII" -> "refusal"
        else -> r.lowercase()
    }

    private fun message(text: String): String = runCatching {
        val j = JSONObject(text)
        j.optJSONObject("error")?.optString("message")?.takeIf { it.isNotBlank() } ?: text
    }.getOrDefault(text)

    private companion object { const val ENDPOINT = "https://generativelanguage.googleapis.com/v1beta" }
}
