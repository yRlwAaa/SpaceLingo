package com.yrlwa.spacelingo.ai

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

data class SttResult(
    val text: String,
    val language: String?,
    val durationSeconds: Double?,
)

/**
 * Batch speech-to-text via xAI's POST /v1/stt. The file part is appended last because
 * xAI's API may ignore fields placed after the audio.
 */
class GrokSttClient(
    private val apiKey: String,
    private val baseUrl: String,
    private val model: String,
) {
    fun transcribe(wav: ByteArray): SttResult {
        GrokApi.requireApiKey(apiKey)
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("model", model)
            .addFormDataPart(
                "file",
                "audio.wav",
                wav.toRequestBody("audio/wav".toMediaType()),
            )
            .build()
        val request = GrokApi.authorizedRequest(GrokApi.url(baseUrl, "/stt"), apiKey)
            .header("Accept", "application/json")
            .post(multipart)
            .build()
        GrokApi.httpClient.newCall(request).execute().use { response ->
            val body = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw GrokApi.httpError(response.code, body)
            val json = JSONObject(body)
            val text = json.optString("text").trim()
            val language = json.optString("language").trim().takeIf { it.isNotBlank() }
            val duration = if (json.has("duration")) json.optDouble("duration") else null
            return SttResult(text = text, language = language, durationSeconds = duration)
        }
    }
}
