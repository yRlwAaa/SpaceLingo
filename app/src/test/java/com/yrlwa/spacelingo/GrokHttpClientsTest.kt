package com.yrlwa.spacelingo

import com.yrlwa.spacelingo.ai.ApiException
import com.yrlwa.spacelingo.ai.GrokChatTranslator
import com.yrlwa.spacelingo.ai.GrokSttClient
import com.yrlwa.spacelingo.model.Languages
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GrokHttpClientsTest {
    private lateinit var server: MockWebServer
    private lateinit var baseUrl: String

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        baseUrl = server.url("/v1").toString().trimEnd('/')
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun sttClientPostsModelBeforeWavFile() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "application/json")
                .setBody("""{"text":"hello world","language":"en","duration":1.25}"""),
        )
        val client = GrokSttClient("test-key", baseUrl, "grok-voice-transcribe-2.0")
        val result = client.transcribe(byteArrayOf(1, 2, 3, 4))

        assertEquals("hello world", result.text)
        assertEquals("en", result.language)
        assertEquals(1.25, result.durationSeconds ?: 0.0, 0.001)

        val request = server.takeRequest()
        assertNotNull(request)
        assertEquals("/v1/stt", request.requestUrl?.encodedPath)
        assertEquals("Bearer test-key", request.getHeader("Authorization"))
        val body = request.body.readUtf8()
        assertTrue(body.contains("name=\"model\""))
        assertTrue(body.contains("grok-voice-transcribe-2.0"))
        assertTrue(body.contains("filename=\"audio.wav\""))
        assertTrue(body.indexOf("name=\"model\"") < body.indexOf("name=\"file\""))
    }

    @Test
    fun chatTranslatorStreamsSseDeltasAndRequestShape() {
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setHeader("Content-Type", "text/event-stream")
                .setBody(
                    "data: {\"choices\":[{\"delta\":{\"role\":\"assistant\"}}]}\n\n" +
                        "data: {\"choices\":[{\"delta\":{\"content\":\"你\"}}]}\n\n" +
                        "data: {\"choices\":[{\"delta\":{\"content\":\"好\"}}]}\n\n" +
                        "data: [DONE]\n\n",
                ),
        )
        val deltas = ArrayList<String>()
        val result = GrokChatTranslator("test-key", baseUrl, "grok-4.7")
            .streamTranslation(
                source = "hello",
                target = Languages.byId("zh-Hans"),
                context = emptyList(),
            ) { deltas += it }

        assertEquals(listOf("你", "好"), deltas)
        assertEquals("你好", result)

        val request = server.takeRequest()
        assertNotNull(request)
        assertEquals("/v1/chat/completions", request.requestUrl?.encodedPath)
        assertEquals("Bearer test-key", request.getHeader("Authorization"))
        val body = JSONObject(request.body.readUtf8())
        assertEquals("grok-4.7", body.getString("model"))
        assertTrue(body.getBoolean("stream"))
        val messages = body.getJSONArray("messages")
        assertEquals("system", messages.getJSONObject(0).getString("role"))
        assertTrue(messages.getJSONObject(0).getString("content").contains("简体中文"))
        assertEquals("user", messages.getJSONObject(1).getString("role"))
        assertTrue(messages.getJSONObject(1).getString("content").contains("hello"))
    }

    @Test
    fun httpErrorsBecomeApiExceptionsWithStatus() {
        server.enqueue(
            MockResponse()
                .setResponseCode(401)
                .setBody("""{"error":{"message":"invalid api key"}}"""),
        )
        val error = assertThrows(ApiException::class.java) {
            GrokSttClient("bad-key", baseUrl, "grok-voice-transcribe-2.0").transcribe(byteArrayOf(1))
        }
        assertEquals(401, error.httpCode)
        assertTrue(error.message!!.contains("401"))
    }
}
