package com.yrlwa.spacelingo

import com.yrlwa.spacelingo.ai.GrokApi
import com.yrlwa.spacelingo.model.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GrokApiTest {
    @Test
    fun derivesRealtimeWebSocketUrlWithModelAndReasoning() {
        val settings = AppSettings(
            baseUrl = "https://api.x.ai/v1/",
            realtimeModel = "grok-voice-think-fast-2.0",
        )
        assertEquals(
            "wss://api.x.ai/v1/realtime?model=grok-voice-think-fast-2.0&reasoning.effort=none",
            GrokApi.realtimeUrl(settings),
        )
    }

    @Test
    fun derivesRealtimeUrlForGrokDomainAndCustomPort() {
        val settings = AppSettings(baseUrl = "http://127.0.0.1:8080/v1", realtimeModel = "test-model")
        assertEquals(
            "ws://127.0.0.1:8080/v1/realtime?model=test-model&reasoning.effort=none",
            GrokApi.realtimeUrl(settings),
        )
    }

    @Test
    fun mapsCommonHttpFailuresToActionableChineseMessages() {
        assertTrue(GrokApi.httpError(401, "").message!!.contains("401"))
        assertTrue(GrokApi.httpError(404, """{"error":{"message":"not found"}}""").message!!.contains("Base URL"))
        assertTrue(GrokApi.httpError(429, "").message!!.contains("429"))
    }
}
