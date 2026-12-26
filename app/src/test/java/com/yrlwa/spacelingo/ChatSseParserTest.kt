package com.yrlwa.spacelingo

import com.yrlwa.spacelingo.ai.ChatSseParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChatSseParserTest {
    @Test
    fun readsContentDeltas() {
        val line = """data: {"id":"x","object":"chat.completion.chunk","choices":[{"index":0,"delta":{"content":"你好"},"finish_reason":null}]}"""
        assertEquals("你好", ChatSseParser.extractDelta(line))
    }

    @Test
    fun ignoresDoneKeepAliveAndRoleOnlyChunks() {
        assertNull(ChatSseParser.extractDelta("data: [DONE]"))
        assertNull(ChatSseParser.extractDelta(""))
        assertNull(ChatSseParser.extractDelta(": keep-alive"))
        assertNull(ChatSseParser.extractDelta("""data: {"choices":[{"delta":{"role":"assistant"}}]}"""))
        assertNull(ChatSseParser.extractDelta("data: not-json"))
    }

    @Test
    fun ignoresEmptyContentAndErrorPayloads() {
        assertNull(ChatSseParser.extractDelta("""data: {"choices":[{"delta":{"content":""}}]}"""))
        assertNull(ChatSseParser.extractDelta("""data: {"error":{"message":"nope"}}"""))
    }

    @Test
    fun ignoresNullContentInRoleOnlyDeltas() {
        assertNull(ChatSseParser.extractDelta("""data: {"choices":[{"delta":{"role":"assistant","content":null}}]}"""))
        assertNull(ChatSseParser.extractDelta("""data: {"choices":[{"delta":{"content":null}}]}"""))
    }
}
