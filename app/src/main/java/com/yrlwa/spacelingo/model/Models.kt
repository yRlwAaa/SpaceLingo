package com.yrlwa.spacelingo.model

import java.util.UUID

enum class EngineMode(val storageKey: String) {
    LOCAL("local"),
    REALTIME("realtime"),
    REST("rest");

    companion object {
        fun fromKey(value: String?): EngineMode =
            entries.firstOrNull { it.storageKey == value } ?: LOCAL
    }
}

data class Language(
    val id: String,
    val nativeName: String,
    val englishName: String,
)

object Languages {
    val all: List<Language> = listOf(
        Language("zh-Hans", "简体中文", "Simplified Chinese"),
        Language("zh-Hant", "繁體中文", "Traditional Chinese"),
        Language("en", "English", "English"),
        Language("ja", "日本語", "Japanese"),
        Language("ko", "한국어", "Korean"),
        Language("es", "Español", "Spanish"),
        Language("fr", "Français", "French"),
        Language("de", "Deutsch", "German"),
        Language("pt", "Português", "Portuguese"),
        Language("ru", "Русский", "Russian"),
        Language("ar", "العربية", "Arabic"),
        Language("hi", "हिन्दी", "Hindi"),
        Language("th", "ไทย", "Thai"),
        Language("vi", "Tiếng Việt", "Vietnamese"),
        Language("id", "Bahasa Indonesia", "Indonesian"),
        Language("it", "Italiano", "Italian"),
        Language("tr", "Türkçe", "Turkish"),
        Language("nl", "Nederlands", "Dutch"),
    )

    val default: Language = all.first()

    fun byId(id: String?): Language = all.firstOrNull { it.id == id } ?: default
}

data class AppSettings(
    val apiKey: String = "",
    val baseUrl: String = DEFAULT_BASE_URL,
    val sttModel: String = DEFAULT_STT_MODEL,
    val chatModel: String = DEFAULT_CHAT_MODEL,
    val realtimeModel: String = DEFAULT_REALTIME_MODEL,
    val mode: EngineMode = EngineMode.LOCAL,
    val targetLanguageId: String = Languages.default.id,
    val showOriginal: Boolean = true,
    val overlayFontScale: Float = 1f,
    val overlayOpacity: Float = 0.88f,
    val realtimeCostAcknowledged: Boolean = false,
    val fontOption: AppFont = AppFont.SYSTEM,
    val background: AppBackground = AppBackground.MIST,
) {
    val targetLanguage: Language get() = Languages.byId(targetLanguageId)
    val hasApiKey: Boolean get() = apiKey.isNotBlank()
    val normalizedBaseUrl: String get() = normalizeBaseUrl(baseUrl)

    companion object {
        const val DEFAULT_BASE_URL = "https://api.x.ai/v1"
        const val DEFAULT_STT_MODEL = "grok-voice-transcribe-2.0"
        const val DEFAULT_CHAT_MODEL = "grok-4.7"
        const val DEFAULT_REALTIME_MODEL = "grok-voice-think-fast-2.0"

        fun normalizeBaseUrl(value: String): String {
            val trimmed = value.trim().trimEnd('/')
            return trimmed.ifBlank { DEFAULT_BASE_URL }
        }
    }
}

data class SubtitleEntry(
    val id: String = UUID.randomUUID().toString(),
    val timestamp: Long = System.currentTimeMillis(),
    val source: String = "",
    val translation: String = "",
    val targetLanguageId: String = Languages.default.id,
    val mode: EngineMode = EngineMode.LOCAL,
    val latencyMs: Long? = null,
    val streaming: Boolean = true,
    val phase: EntryPhase = EntryPhase.TRANSLATING,
) {
    val hasText: Boolean get() = source.isNotBlank() || translation.isNotBlank()
}

enum class EntryPhase { TRANSLATING, FINAL, FAILED }

data class LiveUiState(
    val running: Boolean = false,
    val connecting: Boolean = false,
    val status: String = "未开始",
    val error: String? = null,
    val sessionEntries: List<SubtitleEntry> = emptyList(),
    val history: List<SubtitleEntry> = emptyList(),
    val activeEntryId: String? = null,
    val activeMode: EngineMode? = null,
    val targetLanguageId: String = Languages.default.id,
    val level: Float = 0f,
    val lastLatencyMs: Long? = null,
    val historyLoaded: Boolean = false,
) {
    /** Newest first, history followed by the current session. */
    val allEntriesNewestFirst: List<SubtitleEntry>
        get() = (history + sessionEntries).sortedByDescending { it.timestamp }
}
