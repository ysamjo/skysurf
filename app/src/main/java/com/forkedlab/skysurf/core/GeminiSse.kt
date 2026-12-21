package com.forkedlab.skysurf.core

import org.json.JSONArray
import org.json.JSONObject

/** One piece of a Gemini streaming answer, already pulled out of the transport shape. */
class GeminiChunk(
    val text: String = "",
    val finish: String = "",
    val cached: Long? = null,
    val input: Long? = null,
    val output: Long? = null,
    val error: String? = null,
)

/** Parses one `data:` line from `:streamGenerateContent?alt=sse`. Pure so it can be tested without a phone. */
object GeminiSse {
    fun parse(line: String): List<GeminiChunk> {
        if (!line.startsWith("data:")) return emptyList()
        val raw = line.substring(5).trim()
        if (raw.isEmpty() || raw == "[DONE]") return emptyList()
        val events = runCatching { JSONArray(raw) }.getOrNull() ?: JSONArray().put(JSONObject(raw))
        val out = ArrayList<GeminiChunk>()
        for (i in 0 until events.length()) {
            val event = events.getJSONObject(i)
            val topError = event.optJSONObject("error")
            if (topError != null) {
                out += GeminiChunk(error = topError.optString("message", "Gemini error"))
                continue
            }
            val d = event.optJSONObject("response") ?: event
            val innerError = d.optJSONObject("error")
            if (innerError != null) {
                out += GeminiChunk(error = innerError.optString("message", "Gemini error"))
                continue
            }
            val u = d.optJSONObject("usageMetadata")
            val cached = u?.optLong("cachedContentTokenCount")
            // promptTokenCount already includes cached tokens; adding them would double-count.
            val input = u?.optLong("promptTokenCount")
            val output = u?.optLong("candidatesTokenCount")
            val text = StringBuilder()
            var finish = ""
            val candidates = d.optJSONArray("candidates")
            if (candidates != null) for (j in 0 until candidates.length()) {
                val candidate = candidates.getJSONObject(j)
                val parts = candidate.optJSONObject("content")?.optJSONArray("parts")
                if (parts != null) for (k in 0 until parts.length()) {
                    val part = parts.optJSONObject(k) ?: continue
                    // Gemini returns reasoning in parts marked thought; that text must never become an action.
                    if (part.optBoolean("thought")) continue
                    part.optString("text").takeIf { it.isNotEmpty() }?.let { text.append(it) }
                }
                candidate.optString("finishReason").takeIf { it.isNotBlank() }?.let { finish = it }
            }
            out += GeminiChunk(text.toString(), finish, cached, input, output)
        }
        return out
    }
}
