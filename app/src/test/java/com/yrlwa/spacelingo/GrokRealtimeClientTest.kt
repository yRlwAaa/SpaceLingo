package com.yrlwa.spacelingo

import com.yrlwa.spacelingo.ai.GrokRealtimeClient
import com.yrlwa.spacelingo.model.AppSettings
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

class GrokRealtimeClientTest {
    private lateinit var server: MockWebServer
    private val received = LinkedBlockingQueue<String>()
    private val serverSocket = AtomicReference<WebSocket?>()
    private val ready = CountDownLatch(1)
    private val textDone = CountDownLatch(1)
    private val committed = CountDownLatch(1)
    private val transcribed = CountDownLatch(1)
    private val deltas = CopyOnWriteArrayList<String>()
    private val transcript = CopyOnWriteArrayList<String>()
    private val errors = CopyOnWriteArrayList<String>()
    private var client: GrokRealtimeClient? = null

    private val listener = object : GrokRealtimeClient.Listener {
        override fun onReady() {
            ready.countDown()
        }

        override fun onError(message: String, fatal: Boolean) {
            errors += message
        }

        override fun onClosed(reason: String) = Unit

        override fun onCommitted(itemId: String?) {
            committed.countDown()
        }

        override fun onInputTranscript(itemId: String?, text: String, final: Boolean) {
            transcript += text
            transcribed.countDown()
        }

        override fun onResponseCreated() = Unit

        override fun onTextDelta(delta: String) {
            deltas += delta
        }

        override fun onResponseDone() {
            textDone.countDown()
        }
    }

    @Before
    fun setUp() {
        server = MockWebServer()
        server.enqueue(
            MockResponse().withWebSocketUpgrade(
                object : WebSocketListener() {
                    override fun onOpen(webSocket: WebSocket, response: Response) {
                        serverSocket.set(webSocket)
                    }

                    override fun onMessage(webSocket: WebSocket, text: String) {
                        received += text
                        val json = JSONObject(text)
                        if (json.optString("type") == "session.update") {
                            val instructions = json.optJSONObject("session")?.optString("instructions").orEmpty()
                            webSocket.send(
                                JSONObject()
                                    .put("type", "session.created")
                                    .put("session", JSONObject().put("id", "sess_test"))
                                    .toString(),
                            )
                            webSocket.send(
                                JSONObject()
                                    .put("type", "session.updated")
                                    .put(
                                        "session",
                                        JSONObject().put("instructions", instructions),
                                    )
                                    .toString(),
                            )
                        }
                    }
                },
            ),
        )
        server.start()
    }

    @After
    fun tearDown() {
        runCatching { client?.close() }
        runCatching { server.shutdown() }
    }

    @Test
    fun handshakeManualTurnsTextOutputAndEvents() {
        val settings = AppSettings(
            apiKey = "test-key",
            baseUrl = server.url("/v1").toString().trimEnd('/'),
            realtimeModel = "grok-voice-think-fast-2.0",
        )
        val realtime = GrokRealtimeClient(settings, listener)
        client = realtime
        realtime.connect()

        assertTrue("session should become ready", ready.await(5, TimeUnit.SECONDS))
        val handshake = server.takeRequest(5, TimeUnit.SECONDS)
        assertNotNull(handshake)
        assertEquals("Bearer test-key", handshake!!.getHeader("Authorization"))
        assertTrue(handshake.path!!.startsWith("/v1/realtime"))
        assertTrue(handshake.path!!.contains("model=grok-voice-think-fast-2.0"))
        assertTrue(handshake.path!!.contains("reasoning.effort=none"))

        val sessionEvent = JSONObject(received.poll(3, TimeUnit.SECONDS)!!)
        assertEquals("session.update", sessionEvent.getString("type"))
        val session = sessionEvent.getJSONObject("session")
        assertTrue(session.isNull("turn_detection"))
        assertEquals("eve", session.getString("voice"))
        assertTrue(session.getString("instructions").contains("简体中文"))
        val input = session.getJSONObject("audio").getJSONObject("input")
        assertEquals("audio/pcm", input.getJSONObject("format").getString("type"))
        assertEquals(24000, input.getJSONObject("format").getInt("rate"))
        assertEquals("grok-transcribe", input.getJSONObject("transcription").getString("model"))

        realtime.appendAudio(byteArrayOf(1, 2, 3, 4, 5))
        realtime.commitAndRequestText()

        val appendEvent = JSONObject(received.poll(3, TimeUnit.SECONDS)!!)
        assertEquals("input_audio_buffer.append", appendEvent.getString("type"))
        assertArrayEquals(
            byteArrayOf(1, 2, 3, 4, 5),
            Base64.getDecoder().decode(appendEvent.getString("audio")),
        )
        val commitEvent = JSONObject(received.poll(3, TimeUnit.SECONDS)!!)
        assertEquals("input_audio_buffer.commit", commitEvent.getString("type"))
        val createEvent = JSONObject(received.poll(3, TimeUnit.SECONDS)!!)
        assertEquals("response.create", createEvent.getString("type"))
        val modalities = createEvent.getJSONObject("response").getJSONArray("modalities")
        assertEquals(1, modalities.length())
        assertEquals("text", modalities.getString(0))

        val socket = serverSocket.get()!!
        socket.send(
            JSONObject()
                .put("type", "response.created")
                .put("response", JSONObject().put("id", "resp_test"))
                .toString(),
        )
        socket.send(
            JSONObject()
                .put("type", "response.text.delta")
                .put("delta", "你好")
                .toString(),
        )
        socket.send(
            JSONObject()
                .put("type", "response.output_text.delta")
                .put("delta", "！")
                .toString(),
        )
        socket.send(
            JSONObject()
                .put("type", "response.done")
                .put("response", JSONObject().put("id", "resp_test"))
                .toString(),
        )
        assertTrue("response.done should arrive", textDone.await(5, TimeUnit.SECONDS))
        assertEquals("你好！", deltas.joinToString(""))

        socket.send(
            JSONObject()
                .put("type", "input_audio_buffer.committed")
                .put("item_id", "item_test")
                .toString(),
        )
        socket.send(
            JSONObject()
                .put("type", "conversation.item.input_audio_transcription.completed")
                .put("item_id", "item_test")
                .put("transcript", "hello")
                .toString(),
        )
        assertTrue(committed.await(5, TimeUnit.SECONDS))
        assertTrue(transcribed.await(5, TimeUnit.SECONDS))
        assertEquals(listOf("hello"), transcript)

        socket.send(JSONObject().put("type", "ping").put("timestamp", 12345).toString())
        val pong = JSONObject(received.poll(3, TimeUnit.SECONDS)!!)
        assertEquals("pong", pong.getString("type"))
        assertEquals(12345L, pong.getLong("ping_timestamp"))

        assertTrue(errors.isEmpty())
        assertFalse(ready.count > 0)
    }
}
