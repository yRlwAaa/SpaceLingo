package com.yrlwa.spacelingo

import com.yrlwa.spacelingo.ai.InterpreterPrompts
import com.yrlwa.spacelingo.model.EngineMode
import com.yrlwa.spacelingo.model.EntryPhase
import com.yrlwa.spacelingo.model.Languages
import com.yrlwa.spacelingo.model.SubtitleEntry
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InterpreterPromptsTest {
    private val japanese = Languages.byId("ja")

    @Test
    fun systemPromptNamesTheTargetAndForbidsAnswering() {
        val prompt = InterpreterPrompts.system(japanese)
        assertTrue(prompt.contains("日本語"))
        assertTrue(prompt.contains("Japanese"))
        assertTrue(prompt.contains("Output ONLY"))
        assertTrue(prompt.contains("Never answer"))
    }

    @Test
    fun realtimePromptIsTextOnlyAndKeepsNames() {
        val prompt = InterpreterPrompts.realtimeInstructions(japanese)
        assertTrue(prompt.contains("plain text"))
        assertTrue(prompt.contains("Preserve names"))
        assertTrue(prompt.contains("日本語"))
    }

    @Test
    fun userPromptCarriesOnlyRecentFinalContext() {
        val context = listOf(
            SubtitleEntry(
                source = "old source",
                translation = "old translation",
                targetLanguageId = "ja",
                mode = EngineMode.REST,
                streaming = false,
                phase = EntryPhase.FINAL,
            ),
            SubtitleEntry(
                source = "unfinished",
                translation = "",
                targetLanguageId = "ja",
                mode = EngineMode.REST,
                streaming = true,
                phase = EntryPhase.TRANSLATING,
            ),
        )
        val prompt = InterpreterPrompts.user("new utterance", japanese, context)
        assertTrue(prompt.contains("old source"))
        assertTrue(prompt.contains("old translation"))
        assertTrue(prompt.contains("new utterance"))
        assertFalse(prompt.contains("unfinished"))
    }

    @Test
    fun userPromptWithoutContextStillRequestsTranslation() {
        val prompt = InterpreterPrompts.user("hello", japanese, emptyList())
        assertFalse(prompt.contains("Recent Space context"))
        assertTrue(prompt.contains("hello"))
        assertTrue(prompt.contains("日本語"))
    }
}
