package com.yrlwa.spacelingo.ai

import com.yrlwa.spacelingo.model.Language
import com.yrlwa.spacelingo.model.SubtitleEntry
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

object ChatSseParser {
    /** Returns the text delta carried by one SSE line, or null for keep-alive/non-delta lines. */
    fun extractDelta(line: String): String? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("data:")) return null
        val payload = trimmed.removePrefix("data:").trim()
        if (payload.isEmpty() || payload == "[DONE]") return null
        val json = runCatching { JSONObject(payload) }.getOrNull() ?: return null
        if (json.has("error")) return null
        val deltaObject = json.optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("delta")
            ?: return null
        // Local Qwen/HY-MT servers send an initial role-only delta with "content": null.
        // JSONObject.optString turns JSON null into the literal "null"; never append that.
        if (deltaObject.isNull("content")) return null
        val delta = (deltaObject.opt("content") as? String).orEmpty()
        return delta.takeIf { it.isNotEmpty() }
    }
}

/**
 * Streams a translation with POST /v1/chat/completions (stream=true), invoking [onDelta]
 * as soon as each text fragment arrives.
 */
class GrokChatTranslator(
    private val apiKey: String,
    private val baseUrl: String,
    private val model: String,
) {
    fun streamTranslation(
        source: String,
        target: Language,
        context: List<SubtitleEntry>,
        onDelta: (String) -> Unit,
    ): String {
        GrokApi.requireApiKey(apiKey)
        val messages = JSONArray()
            .put(JSONObject().put("role", "system").put("content", InterpreterPrompts.system(target)))
            .put(JSONObject().put("role", "user").put("content", InterpreterPrompts.user(source, target, context)))
        val body = JSONObject()
            .put("model", model)
            .put("stream", true)
            .put("messages", messages)
            .toString()
        val request = GrokApi.authorizedRequest(GrokApi.url(baseUrl, "/chat/completions"), apiKey)
            .header("Accept", "text/event-stream")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()

        val result = StringBuilder()
        GrokApi.httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw GrokApi.httpError(response.code, response.body?.string())
            }
            val streamBody = response.body ?: throw ApiException(response.code, "翻译响应为空")
            val source = streamBody.source()
            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                val delta = ChatSseParser.extractDelta(line)
                if (delta != null) {
                    result.append(delta)
                    onDelta(delta)
                }
            }
        }
        return result.toString().trim()
    }
}
