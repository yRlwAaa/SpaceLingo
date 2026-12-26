package com.yrlwa.spacelingo.state

import android.content.Context
import com.yrlwa.spacelingo.data.HistoryStore
import com.yrlwa.spacelingo.model.EngineMode
import com.yrlwa.spacelingo.model.EntryPhase
import com.yrlwa.spacelingo.model.LiveUiState
import com.yrlwa.spacelingo.model.SubtitleEntry
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * The single source of truth shared by the UI and the foreground service.
 */
object LiveState {
    private const val MAX_SESSION_ENTRIES = 300
    private const val MAX_HISTORY_ENTRIES = 2000

    private val _state = MutableStateFlow(LiveUiState())
    val state: StateFlow<LiveUiState> = _state.asStateFlow()

    fun ensureHistoryLoaded(context: Context) {
        if (_state.value.historyLoaded) return
        val loaded = runCatching { HistoryStore.load(context) }.getOrDefault(emptyList())
        _state.update {
            if (it.historyLoaded) it else it.copy(history = loaded, historyLoaded = true)
        }
    }

    fun beginSession(mode: EngineMode, targetLanguageId: String) {
        _state.update { current ->
            // Keep the previous session visible in history after the next one starts.
            val finished = current.sessionEntries.filter {
                !it.streaming && it.phase == EntryPhase.FINAL && it.hasText
            }
            val merged = LinkedHashMap<String, SubtitleEntry>()
            current.history.forEach { merged[it.id] = it }
            finished.forEach { merged[it.id] = it }
            current.copy(
                running = true,
                connecting = true,
                status = "正在准备…",
                error = null,
                sessionEntries = emptyList(),
                history = merged.values.toList().sortedBy { it.timestamp }.takeLast(MAX_HISTORY_ENTRIES),
                activeEntryId = null,
                activeMode = mode,
                targetLanguageId = targetLanguageId,
                level = 0f,
                lastLatencyMs = null,
            )
        }
    }

    fun setConnecting(status: String) {
        _state.update { it.copy(connecting = true, status = status) }
    }

    fun setListening(status: String = "正在聆听 X Spaces…") {
        _state.update { it.copy(connecting = false, status = status, error = null) }
    }

    fun setStatus(status: String) {
        _state.update { it.copy(status = status) }
    }

    fun setError(message: String?, status: String? = null) {
        _state.update {
            it.copy(
                error = message,
                status = status ?: it.status,
            )
        }
    }

    fun setLevel(level: Float) {
        val clamped = level.coerceIn(0f, 1f)
        _state.update {
            if (kotlin.math.abs(it.level - clamped) < 0.012f) it else it.copy(level = clamped)
        }
    }

    fun addEntry(entry: SubtitleEntry) {
        _state.update { current ->
            current.copy(
                sessionEntries = (current.sessionEntries + entry).takeLast(MAX_SESSION_ENTRIES),
                activeEntryId = entry.id,
            )
        }
    }

    fun upsertEntry(entry: SubtitleEntry, makeActive: Boolean = true) {
        _state.update { current ->
            val index = current.sessionEntries.indexOfFirst { it.id == entry.id }
            val entries = current.sessionEntries.toMutableList()
            if (index >= 0) entries[index] = entry else entries += entry
            current.copy(
                sessionEntries = entries.takeLast(MAX_SESSION_ENTRIES),
                activeEntryId = if (makeActive) entry.id else current.activeEntryId,
                lastLatencyMs = entry.latencyMs ?: current.lastLatencyMs,
            )
        }
    }

    fun finalizeEntry(entry: SubtitleEntry) {
        val finished = entry.copy(streaming = false, phase = EntryPhase.FINAL)
        _state.update { current ->
            val index = current.sessionEntries.indexOfFirst { it.id == finished.id }
            val entries = current.sessionEntries.toMutableList()
            if (index >= 0) entries[index] = finished else entries += finished
            current.copy(
                sessionEntries = entries.takeLast(MAX_SESSION_ENTRIES),
                activeEntryId = if (current.activeEntryId == finished.id) null else current.activeEntryId,
                lastLatencyMs = finished.latencyMs ?: current.lastLatencyMs,
            )
        }
    }

    fun removeEntry(entryId: String) {
        _state.update { current ->
            current.copy(
                sessionEntries = current.sessionEntries.filterNot { it.id == entryId },
                activeEntryId = if (current.activeEntryId == entryId) null else current.activeEntryId,
            )
        }
    }

    fun updateEntrySource(entryId: String, source: String) {
        _state.update { current ->
            val index = current.sessionEntries.indexOfFirst { it.id == entryId }
            if (index < 0) return@update current
            val existing = current.sessionEntries[index]
            if (existing.source == source) return@update current
            val entries = current.sessionEntries.toMutableList()
            entries[index] = existing.copy(source = source)
            current.copy(sessionEntries = entries)
        }
    }

    fun endSession(status: String = "已停止") {
        _state.update {
            it.copy(
                running = false,
                connecting = false,
                activeEntryId = null,
                activeMode = null,
                level = 0f,
                status = status,
            )
        }
    }

    fun clearHistory(context: Context) {
        runCatching { HistoryStore.clear(context) }
        _state.update {
            it.copy(history = emptyList(), sessionEntries = emptyList(), activeEntryId = null, lastLatencyMs = null)
        }
    }
}
