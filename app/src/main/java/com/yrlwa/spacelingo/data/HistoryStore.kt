package com.yrlwa.spacelingo.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import com.yrlwa.spacelingo.model.EngineMode
import com.yrlwa.spacelingo.model.EntryPhase
import com.yrlwa.spacelingo.model.Languages
import com.yrlwa.spacelingo.model.SubtitleEntry
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object HistoryStore {
    private const val FILE_NAME = "history.jsonl"
    private const val MAX_ENTRIES = 2000

    private val lock = Any()
    private fun historyFile(context: Context) = File(context.applicationContext.filesDir, FILE_NAME)

    fun load(context: Context): List<SubtitleEntry> {
        synchronized(lock) {
            val target = historyFile(context)
            if (!target.exists()) return emptyList()
            val byId = LinkedHashMap<String, SubtitleEntry>()
            target.forEachLine { line ->
                if (line.isBlank()) return@forEachLine
                val entry = runCatching { parse(line) }.getOrNull()
                if (entry != null) {
                    // A late source transcript may append a corrected record; the last one wins.
                    byId.remove(entry.id)
                    byId[entry.id] = entry
                }
            }
            return byId.values.sortedBy { it.timestamp }.takeLast(MAX_ENTRIES)
        }
    }

    fun append(context: Context, entry: SubtitleEntry) {
        if (!entry.hasText) return
        val stored = entry.copy(streaming = false, phase = EntryPhase.FINAL)
        synchronized(lock) {
            val target = historyFile(context)
            target.parentFile?.mkdirs()
            target.appendText(encode(stored) + "\n", Charsets.UTF_8)
        }
    }

    fun clear(context: Context) {
        synchronized(lock) {
            val target = historyFile(context)
            if (target.exists()) target.writeText("", Charsets.UTF_8)
        }
    }

    private fun encode(entry: SubtitleEntry): String = JSONObject()
        .put("id", entry.id)
        .put("ts", entry.timestamp)
        .put("src", entry.source)
        .put("dst", entry.translation)
        .put("target", entry.targetLanguageId)
        .put("mode", entry.mode.storageKey)
        .apply {
            entry.latencyMs?.let { put("latency", it) }
        }
        .toString()

    private fun parse(line: String): SubtitleEntry {
        val json = JSONObject(line)
        return SubtitleEntry(
            id = json.optString("id"),
            timestamp = json.optLong("ts", System.currentTimeMillis()),
            source = json.optString("src"),
            translation = json.optString("dst"),
            targetLanguageId = Languages.byId(json.optString("target")).id,
            mode = EngineMode.fromKey(json.optString("mode")),
            latencyMs = if (json.has("latency")) json.optLong("latency") else null,
            streaming = false,
            phase = EntryPhase.FINAL,
        )
    }

    /**
     * Writes a readable transcript into Downloads/SpaceLingo (no storage permission needed
     * on API 29+). Returns a user-visible relative path.
     */
    fun exportToDownloads(context: Context, entries: List<SubtitleEntry>): Result<String> = runCatching {
        val sorted = entries.filter { it.hasText }.sortedBy { it.timestamp }
        require(sorted.isNotEmpty()) { "没有可以导出的字幕" }

        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val displayName = "spacelingo-$stamp.txt"
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, displayName)
            put(MediaStore.Downloads.MIME_TYPE, "text/plain")
            put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/SpaceLingo")
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri: Uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("系统下载目录不可写")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                out.write(buildExportText(context, sorted).toByteArray(Charsets.UTF_8))
            } ?: error("无法写入导出文件")
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
        } catch (t: Throwable) {
            runCatching { resolver.delete(uri, null, null) }
            throw t
        }
        "下载/SpaceLingo/$displayName"
    }

    fun buildExportText(context: Context, entries: List<SubtitleEntry>): String = buildString {
        appendLine("空间译 · X Spaces 实时字幕")
        appendLine("导出时间：${SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.CHINA).format(Date())}")
        appendLine("共 ${entries.size} 条字幕")
        appendLine("=".repeat(36))
        appendLine()
        val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.CHINA)
        entries.forEach { entry ->
            val mode = if (entry.mode == EngineMode.REALTIME) "极速流式" else "省流分片"
            val target = Languages.byId(entry.targetLanguageId).nativeName
            val latency = entry.latencyMs?.let { " · 约 ${String.format(Locale.US, "%.1f", it / 1000f)} 秒" } ?: ""
            appendLine("[${timeFormat.format(Date(entry.timestamp))}] $mode → $target$latency")
            if (entry.source.isNotBlank()) appendLine("原文：${entry.source}")
            if (entry.translation.isNotBlank()) appendLine("译文：${entry.translation}")
            appendLine()
        }
    }
}
