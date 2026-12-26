package com.yrlwa.spacelingo.ai

import com.yrlwa.spacelingo.model.AppSettings
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.util.Base64
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Direct Android client for xAI's Realtime voice WebSocket, used as a low-latency
 * interpreter:
 *
 *  - audio is streamed continuously (24 kHz PCM16 -> 100 ms append events)
 *  - turn detection is manual: after our VAD finds a pause we commit the input buffer
 *    and ask for a TEXT-ONLY response, so no TTS audio is generated or played
 *  - `grok-transcribe` supplies the original-language transcript
 *
 * Authentication uses the user's own API key in the Authorization header. The key never
 * leaves the phone except in that header.
 */
class GrokRealtimeClient(
    private val settings: AppSettings,
    private val listener: Listener,
) {
    interface Listener {
        fun onReady()
        fun onError(message: String, fatal: Boolean)
        fun onClosed(reason: String)
        fun onCommitted(itemId: String?)
        fun onInputTranscript(itemId: String?, text: String, final: Boolean)
        fun onResponseCreated()
        fun onTextDelta(delta: String)
        fun onResponseDone()
    }

    private val ready = AtomicBoolean(false)
    private val userClosed = AtomicBoolean(false)

    @Volatile
    private var webSocket: WebSocket? = null

    fun connect() {
        val apiKey = runCatching { GrokApi.requireApiKey(settings.apiKey) }.getOrElse {
            listener.onError(it.message ?: "缺少 API Key", true)
            return
        }
        val url = GrokApi.realtimeUrl(settings)
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $apiKey")
            .header("User-Agent", "SpaceLingo-Android/1.0")
            .build()
        webSocket = GrokApi.webSocketClient.newWebSocket(request, SocketListener())
    }

    fun appendAudio(pcm: ByteArray) {
        val socket = webSocket ?: return
        if (!ready.get()) return
        val encoded = Base64.getEncoder().encodeToString(pcm)
        val event = JSONObject()
            .put("type", "input_audio_buffer.append")
            .put("audio", encoded)
            .toString()
        if (!socket.send(event)) {
            listener.onError("音频发送失败，实时连接可能已断开", false)
        }
    }

    /** Call only when no response is in progress (the service coordinates this). */
    fun commitAndRequestText() {
        val socket = webSocket ?: run {
            listener.onError("实时连接尚未建立", false)
            return
        }
        if (!ready.get()) {
            listener.onError("实时会话尚未就绪", false)
            return
        }
        val commit = JSONObject().put("type", "input_audio_buffer.commit").toString()
        val response = JSONObject()
            .put("type", "response.create")
            .put("response", JSONObject().put("modalities", org.json.JSONArray().put("text")))
            .toString()
        if (!socket.send(commit) || !socket.send(response)) {
            listener.onError("请求翻译失败，实时连接可能已断开", false)
        }
    }

    fun cancelResponse() {
        val socket = webSocket ?: return
        socket.send(JSONObject().put("type", "response.cancel").toString())
    }

    fun close() {
        userClosed.set(true)
        val socket = webSocket
        webSocket = null
        socket?.close(1000, "SpaceLingo finished")
    }

    private fun sendSessionUpdate(socket: WebSocket) {
        val transcription = JSONObject()
            .put("model", "grok-transcribe")
        val input = JSONObject()
            .put("format", JSONObject().put("type", "audio/pcm").put("rate", 24000))
            .put("transcription", transcription)
        val output = JSONObject()
            .put("format", JSONObject().put("type", "audio/pcm").put("rate", 24000))
        val audio = JSONObject().put("input", input).put("output", output)
        val session = JSONObject()
            .put("instructions", InterpreterPrompts.realtimeInstructions(settings.targetLanguage))
            .put("voice", "eve")
            .put("turn_detection", JSONObject.NULL)
            .put("audio", audio)
        val event = JSONObject().put("type", "session.update").put("session", session).toString()
        socket.send(event)
    }

    private fun handleEvent(socket: WebSocket, text: String) {
        val json = runCatching { JSONObject(text) }.getOrNull() ?: return
        when (json.optString("type")) {
            "session.created" -> Unit
            "session.updated" -> {
                val session = json.optJSONObject("session")
                val instructions = session?.optString("instructions").orEmpty()
                if (instructions.isNotBlank() && ready.compareAndSet(false, true)) {
                    listener.onReady()
                }
            }
            "ping" -> {
                val timestamp = json.optLong("timestamp", System.currentTimeMillis())
                socket.send("""{"type":"pong","ping_timestamp":$timestamp}""")
            }
            "input_audio_buffer.committed" -> {
                listener.onCommitted(json.optString("item_id").takeIf { it.isNotBlank() })
            }
            "conversation.item.input_audio_transcription.updated" -> {
                listener.onInputTranscript(
                    itemId = json.optString("item_id").takeIf { it.isNotBlank() },
                    text = json.optString("transcript"),
                    final = false,
                )
            }
            "conversation.item.input_audio_transcription.completed" -> {
                listener.onInputTranscript(
                    itemId = json.optString("item_id").takeIf { it.isNotBlank() },
                    text = json.optString("transcript"),
                    final = true,
                )
            }
            "response.created" -> listener.onResponseCreated()
            "response.text.delta",
            "response.output_text.delta",
            "response.output_audio_transcript.delta",
            "response.audio_transcript.delta",
            -> {
                val delta = json.optString("delta")
                if (delta.isNotEmpty()) listener.onTextDelta(delta)
            }
            "response.done" -> listener.onResponseDone()
            "error" -> {
                val error = json.optJSONObject("error")
                val message = error?.optString("message").orEmpty()
                    .ifBlank { error?.optString("code").orEmpty() }
                    .ifBlank { json.optString("message") }
                    .ifBlank { json.optString("error") }
                    .ifBlank { "xAI 实时接口报错" }
                listener.onError(message, fatal = !ready.get())
            }
        }
    }

    private inner class SocketListener : WebSocketListener() {
        override fun onOpen(webSocket: WebSocket, response: Response) {
            sendSessionUpdate(webSocket)
        }

        override fun onMessage(webSocket: WebSocket, text: String) {
            handleEvent(webSocket, text)
        }

        override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
            webSocket.close(code, reason)
        }

        override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
            if (!userClosed.get()) {
                listener.onClosed(reason.ifBlank { "实时连接已关闭（$code）" })
            }
        }

        override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
            if (!userClosed.get()) {
                val detail = response?.let { "HTTP ${it.code}" } ?: GrokApi.friendlyMessage(t)
                listener.onError("无法连接 xAI 实时接口：$detail", fatal = true)
            }
        }
    }
}
