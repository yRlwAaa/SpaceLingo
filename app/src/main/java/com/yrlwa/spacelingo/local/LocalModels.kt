package com.yrlwa.spacelingo.local

import android.content.Context
import android.os.StatFs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

data class LocalModelSpec(
    val id: String,
    val label: String,
    val fileName: String,
    val url: String,
    val expectedSize: Long,
)

data class LocalModelsState(
    val ready: Boolean = false,
    val asrReady: Boolean = false,
    val mtReady: Boolean = false,
    val downloading: Boolean = false,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = LocalModels.TOTAL_BYTES,
    val currentFile: String? = null,
    val error: String? = null,
)

/**
 * Owns the three local model files. Downloads are resumable and stay inside the app's
 * private storage, so no storage permission is needed. The models themselves are never
 * bundled in the APK.
 */
object LocalModels {
    private const val QWEN_REVISION = "86222636b790fae434fb24c03c46fc817dfb27b2"

    private const val ASR_MAIN_SIZE = 804_749_248L
    private const val ASR_MMPROJ_SIZE = 214_392_480L
    private const val MT_SIZE = 1_133_080_512L

    const val TOTAL_BYTES = ASR_MAIN_SIZE + ASR_MMPROJ_SIZE + MT_SIZE

    private val ASR_MAIN = LocalModelSpec(
        id = "qwen3-asr",
        label = "Qwen3-ASR-0.6B 识别模型",
        fileName = "Qwen3-ASR-0.6B-Q8_0.gguf",
        url = "https://modelscope.cn/models/ggml-org/Qwen3-ASR-0.6B-GGUF/resolve/$QWEN_REVISION/Qwen3-ASR-0.6B-Q8_0.gguf",
        expectedSize = ASR_MAIN_SIZE,
    )
    private val ASR_PROJECTOR = LocalModelSpec(
        id = "qwen3-asr-mmproj",
        label = "Qwen3-ASR 音频编码器",
        fileName = "mmproj-Qwen3-ASR-0.6B-Q8_0.gguf",
        url = "https://modelscope.cn/models/ggml-org/Qwen3-ASR-0.6B-GGUF/resolve/$QWEN_REVISION/mmproj-Qwen3-ASR-0.6B-Q8_0.gguf",
        expectedSize = ASR_MMPROJ_SIZE,
    )
    private val MT = LocalModelSpec(
        id = "hy-mt",
        label = "HY-MT1.5-1.8B 翻译模型",
        fileName = "HY-MT1.5-1.8B-Q4_K_M.gguf",
        url = "https://modelscope.cn/models/Tencent-Hunyuan/HY-MT1.5-1.8B-GGUF/resolve/acac2122e32c8d7e6221fb135f918f6e6c87ce49/HY-MT1.5-1.8B-Q4_K_M.gguf",
        expectedSize = MT_SIZE,
    )

    private val specs: List<LocalModelSpec> = listOf(ASR_MAIN, ASR_PROJECTOR, MT)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val _state = MutableStateFlow(LocalModelsState())
    val state: StateFlow<LocalModelsState> = _state.asStateFlow()

    private var appContext: Context? = null

    @Synchronized
    fun init(context: Context) {
        if (appContext != null) return
        appContext = context.applicationContext
        refresh()
    }

    private fun context(): Context = appContext
        ?: throw IllegalStateException("LocalModels.init(context) must be called first")

    private fun modelsDir(): File = File(context().filesDir, "models").apply { mkdirs() }

    fun asrModel(): File = File(modelsDir(), ASR_MAIN.fileName)
    fun asrProjector(): File = File(modelsDir(), ASR_PROJECTOR.fileName)
    fun mtModel(): File = File(modelsDir(), MT.fileName)

    fun isReady(): Boolean {
        if (appContext == null) return false
        return specs.all { File(modelsDir(), it.fileName).isFile && File(modelsDir(), it.fileName).length() == it.expectedSize }
    }

    fun refresh() {
        if (appContext == null) return
        val asrMainOk = asrModel().isFile && asrModel().length() == ASR_MAIN_SIZE
        val projectorOk = asrProjector().isFile && asrProjector().length() == ASR_MMPROJ_SIZE
        val mtOk = mtModel().isFile && mtModel().length() == MT_SIZE
        _state.update {
            it.copy(
                ready = asrMainOk && projectorOk && mtOk,
                asrReady = asrMainOk && projectorOk,
                mtReady = mtOk,
                downloadedBytes = existingBytes(),
            )
        }
    }

    private fun existingBytes(): Long {
        if (appContext == null) return 0L
        val dir = modelsDir()
        var total = 0L
        specs.forEach { spec ->
            val done = File(dir, spec.fileName)
            val part = File(dir, spec.fileName + ".part")
            total += when {
                done.isFile && done.length() == spec.expectedSize -> spec.expectedSize
                part.isFile -> part.length().coerceAtMost(spec.expectedSize)
                else -> 0L
            }
        }
        return total.coerceAtMost(TOTAL_BYTES)
    }

    fun downloadAll() {
        if (appContext == null || _state.value.downloading) return
        _state.update { it.copy(downloading = true, error = null, totalBytes = TOTAL_BYTES) }
        scope.launch {
            try {
                val dir = modelsDir()
                val existing = existingBytes()
                val needed = (TOTAL_BYTES - existing).coerceAtLeast(0L)
                val free = StatFs(dir.absolutePath).availableBytes
                if (free < needed + 256L * 1024L * 1024L) {
                    throw IOException("手机存储空间不足：还需约 ${formatSize(needed)}，请先清理空间")
                }
                var completed = 0L
                for (spec in specs) {
                    val finalFile = File(dir, spec.fileName)
                    if (finalFile.isFile && finalFile.length() == spec.expectedSize) {
                        completed += spec.expectedSize
                        _state.update { it.copy(downloadedBytes = completed) }
                        continue
                    }
                    val partFile = File(dir, spec.fileName + ".part")
                    if (finalFile.exists() && finalFile.length() != spec.expectedSize) {
                        finalFile.delete()
                    }
                    _state.update { it.copy(currentFile = spec.label, error = null) }
                    downloadOne(spec, partFile, completed)
                    if (partFile.length() != spec.expectedSize) {
                        throw IOException("${spec.label} 下载不完整，请重试（支持断点续传）")
                    }
                    if (finalFile.exists()) finalFile.delete()
                    if (!partFile.renameTo(finalFile)) {
                        throw IOException("无法保存 ${spec.label}，请检查存储权限")
                    }
                    completed += spec.expectedSize
                    _state.update {
                        it.copy(
                            downloadedBytes = completed,
                            asrReady = File(dir, ASR_MAIN.fileName).isFile && File(dir, ASR_PROJECTOR.fileName).isFile,
                            mtReady = File(dir, MT.fileName).isFile,
                            ready = specs.all { s -> File(dir, s.fileName).isFile && File(dir, s.fileName).length() == s.expectedSize },
                        )
                    }
                }
                refresh()
                _state.update {
                    it.copy(downloading = false, currentFile = null, error = null, downloadedBytes = TOTAL_BYTES)
                }
            } catch (t: Throwable) {
                _state.update {
                    it.copy(
                        downloading = false,
                        currentFile = null,
                        downloadedBytes = existingBytes(),
                        error = "模型下载失败：${t.message ?: "网络或存储异常"}",
                    )
                }
            }
        }
    }

    private fun downloadOne(spec: LocalModelSpec, partFile: File, completedBefore: Long) {
        if (partFile.exists() && partFile.length() > spec.expectedSize) partFile.delete()
        // A crash can leave a fully downloaded .part before it was renamed. Let the
        // caller's size check + rename finish the job instead of sending a Range past EOF.
        if (partFile.exists() && partFile.length() == spec.expectedSize) return
        val existing = if (partFile.exists()) partFile.length() else 0L
        val request = Request.Builder()
            .url(spec.url)
            .apply { if (existing > 0) header("Range", "bytes=$existing-") }
            .header("User-Agent", "SpaceLingo-Android/1.1")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val append = existing > 0 && response.code == 206
            if (!append && partFile.exists()) {
                // The server ignored our Range request; start over without appending.
                partFile.delete()
            }
            val body = response.body ?: throw IOException("下载响应为空")
            var written = if (append) existing else 0L
            FileOutputStream(partFile, append).use { out ->
                val buffer = ByteArray(512 * 1024)
                val input = body.byteStream()
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    out.write(buffer, 0, read)
                    written += read
                    _state.update {
                        it.copy(downloadedBytes = (completedBefore + written).coerceAtMost(TOTAL_BYTES))
                    }
                }
                out.flush()
            }
            if (written != spec.expectedSize) {
                throw IOException("${spec.label} 大小不符（$written / ${spec.expectedSize}）")
            }
        }
    }

    private fun formatSize(bytes: Long): String = when {
        bytes >= 1024L * 1024L * 1024L -> "%.2f GB".format(bytes / 1024.0 / 1024.0 / 1024.0)
        bytes >= 1024L * 1024L -> "%.0f MB".format(bytes / 1024.0 / 1024.0)
        else -> "$bytes B"
    }
}
