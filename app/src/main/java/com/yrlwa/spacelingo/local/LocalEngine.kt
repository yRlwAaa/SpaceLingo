package com.yrlwa.spacelingo.local

import android.content.Context
import android.os.SystemClock
import com.yrlwa.spacelingo.ai.ChatSseParser
import com.yrlwa.spacelingo.model.Language
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.ArrayDeque
import java.util.concurrent.TimeUnit

class LocalEngineException(message: String, cause: Throwable? = null) : IOException(message, cause)

/**
 * Starts the two llama-server instances (ASR and translation) from the runtime packaged in
 * jniLibs and exposes the two local HTTP calls used by the foreground service.
 */
class LocalEngine(context: Context, private val threads: Int = 4) : Closeable {
    private val appContext = context.applicationContext
    private val healthHttp = OkHttpClient.Builder()
        .proxy(java.net.Proxy.NO_PROXY)
        .connectTimeout(1, TimeUnit.SECONDS)
        .readTimeout(2, TimeUnit.SECONDS)
        .build()
    private val asrHttp = OkHttpClient.Builder()
        .proxy(java.net.Proxy.NO_PROXY)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
    private val chatHttp = OkHttpClient.Builder()
        .proxy(java.net.Proxy.NO_PROXY)
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(180, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    @Volatile
    private var asr: LlamaServer? = null
    @Volatile
    private var translator: LlamaServer? = null
    @Volatile
    private var closed = false

    fun start() {
        if (closed) throw LocalEngineException("本地引擎已取消")
        check(LocalModels.isReady()) { "本地模型尚未下载完成，请先在设置里下载模型" }
        val binary = File(appContext.applicationInfo.nativeLibraryDir, "libspacelingo_llama_server.so")
        if (!binary.isFile) {
            throw LocalEngineException("APK 缺少本地运行时（libspacelingo_llama_server.so）")
        }
        if (!binary.canExecute()) binary.setExecutable(true)
        if (!binary.canExecute()) {
            throw LocalEngineException("本地运行时不可执行，系统可能禁止了从应用目录启动原生程序")
        }

        try {
            val asrServer = LlamaServer.start(
                context = appContext,
                binary = binary,
                model = LocalModels.asrModel(),
                mmproj = LocalModels.asrProjector(),
                threads = threads,
                label = "ASR",
            )
            asr = asrServer
            if (closed) throw LocalEngineException("本地引擎已取消")
            val mtServer = LlamaServer.start(
                context = appContext,
                binary = binary,
                model = LocalModels.mtModel(),
                mmproj = null,
                threads = threads,
                label = "MT",
            )
            translator = mtServer
            if (closed) throw LocalEngineException("本地引擎已取消")
            awaitReady(listOf(asrServer, mtServer))
            if (closed) throw LocalEngineException("本地引擎已取消")
        } catch (t: Throwable) {
            close()
            throw t
        }
    }

    private fun awaitReady(servers: List<LlamaServer>, timeoutMs: Long = 180_000L) {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        val pending = LinkedHashMap<LlamaServer, String>()
        servers.forEach { pending[it] = "未就绪" }
        while (pending.isNotEmpty()) {
            val iterator = pending.entries.iterator()
            while (iterator.hasNext()) {
                val (server, _) = iterator.next()
                if (!server.isAlive) {
                    val detail = server.lastLog().ifBlank { "进程已退出" }
                    throw LocalEngineException("本地模型 ${server.label} 加载失败：$detail")
                }
                if (health(server.baseUrl)) {
                    iterator.remove()
                }
            }
            if (pending.isEmpty()) break
            if (SystemClock.elapsedRealtime() >= deadline) {
                val blocked = pending.keys.joinToString("/") { it.label }
                val detail = pending.keys.joinToString("；") { it.lastLog() }
                throw LocalEngineException("本地模型 $blocked 加载超时：${detail.ifBlank { "请检查手机内存与模型文件" }}")
            }
            Thread.sleep(250)
        }
    }

    private fun health(baseUrl: String): Boolean {
        val request = Request.Builder().url("$baseUrl/health").get().build()
        return runCatching {
            healthHttp.newCall(request).execute().use { response -> response.isSuccessful }
        }.getOrDefault(false)
    }

    fun transcribe(wav: ByteArray): String {
        val server = asr ?: throw LocalEngineException("本地识别引擎尚未启动")
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", "speech.wav", wav.toRequestBody("audio/wav".toMediaType()))
            .build()
        val request = Request.Builder()
            .url("${server.baseUrl}/v1/audio/transcriptions")
            .post(body)
            .build()
        chatHttp.newCall(request).execute().use { response ->
            val text = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw LocalEngineException("本地识别失败（HTTP ${response.code}）：${text.take(160)}")
            }
            val json = runCatching { JSONObject(text) }.getOrNull()
                ?: throw LocalEngineException("本地识别返回无法解析：${text.take(160)}")
            var result = json.optString("text")
            val marker = result.indexOf("<asr_text>")
            if (marker >= 0) result = result.substring(marker + "<asr_text>".length)
            return result
                .replace("<|im_end|>", "")
                .replace("<|endoftext|>", "")
                .trim()
        }
    }

    fun streamTranslation(
        source: String,
        target: Language,
        onDelta: (String) -> Unit,
    ): String {
        val server = translator ?: throw LocalEngineException("本地翻译引擎尚未启动")
        val targetName = when (target.id) {
            "zh-Hans" -> "中文"
            "zh-Hant" -> "繁体中文"
            else -> target.englishName
        }
        val prompt = if (target.id.startsWith("zh")) {
            "将以下文本翻译为$targetName，注意只需要输出翻译后的结果，不要额外解释：\n\n$source"
        } else {
            "Translate the following segment into $targetName, without additional explanation.\n\n$source"
        }
        val messages = JSONArray()
            .put(JSONObject().put("role", "user").put("content", prompt))
        val body = JSONObject()
            .put("model", "hy-mt")
            .put("stream", true)
            .put("max_tokens", 512)
            .put("temperature", 0.7)
            .put("top_k", 20)
            .put("top_p", 0.6)
            .put("repeat_penalty", 1.05)
            .put("messages", messages)
            .toString()
        val request = Request.Builder()
            .url("${server.baseUrl}/v1/chat/completions")
            .header("Accept", "text/event-stream")
            .post(body.toRequestBody("application/json".toMediaType()))
            .build()
        val result = StringBuilder()
        chatHttp.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw LocalEngineException("本地翻译失败（HTTP ${response.code}）：${response.body?.string()?.take(160).orEmpty()}")
            }
            val stream = response.body?.source() ?: throw LocalEngineException("本地翻译响应为空")
            while (!stream.exhausted()) {
                val line = stream.readUtf8Line() ?: break
                val delta = ChatSseParser.extractDelta(line)
                if (delta != null) {
                    result.append(delta)
                    onDelta(delta)
                }
            }
        }
        val finalText = result.toString().trim()
        if (finalText.isBlank()) {
            throw LocalEngineException("本地翻译返回空结果，请检查 HY-MT 模型是否完整")
        }
        return finalText
    }

    override fun close() {
        closed = true
        val a = asr
        val t = translator
        asr = null
        translator = null
        a?.stop()
        t?.stop()
        runCatching { asrHttp.dispatcher.executorService.shutdown() }
        runCatching { chatHttp.dispatcher.executorService.shutdown() }
        runCatching { healthHttp.dispatcher.executorService.shutdown() }
    }

    private class LlamaServer private constructor(
        private val process: Process,
        val baseUrl: String,
        val label: String,
    ) {
        private val log = ArrayDeque<String>()
        private val logLock = Any()
        private val reader = Thread({
            runCatching {
                BufferedReader(InputStreamReader(process.inputStream, StandardCharsets.UTF_8)).useLines { lines ->
                    lines.forEach { line ->
                        synchronized(logLock) {
                            log.addLast(line)
                            while (log.size > 60) log.removeFirst()
                        }
                    }
                }
            }
        }, "LocalEngine-$label-log").apply { isDaemon = true; start() }

        val isAlive: Boolean get() = process.isAlive

        fun lastLog(): String = synchronized(logLock) {
            log.filter { it.isNotBlank() }.takeLast(3).joinToString(" | ").take(300)
        }

        fun stop() {
            runCatching { process.destroy() }
            runCatching { process.waitFor(1500, TimeUnit.MILLISECONDS) }
            if (process.isAlive) runCatching { process.destroyForcibly() }
            runCatching { reader.interrupt() }
        }

        companion object {
            fun start(
                context: Context,
                binary: File,
                model: File,
                mmproj: File?,
                threads: Int,
                label: String,
            ): LlamaServer {
                if (!model.isFile) throw LocalEngineException("缺少本地模型文件：${model.name}")
                if (mmproj != null && !mmproj.isFile) throw LocalEngineException("缺少音频编码器：${mmproj.name}")
                val port = freePort()
                val libDir = binary.parentFile ?: throw LocalEngineException("本地运行时目录异常")
                val command = mutableListOf(
                    binary.absolutePath,
                    "--host", "127.0.0.1",
                    "--port", port.toString(),
                    "-m", model.absolutePath,
                    "--device", "none",
                    "-ngl", "0",
                    "-t", threads.toString(),
                    "--threads-batch", threads.toString(),
                    "-b", "512",
                    "--ubatch-size", "256",
                    "--cache-ram", "0",
                    "-c", "2048",
                    "-n", "256",
                    "--parallel", "1",
                    "-lv", "3",
                    "--no-webui",
                )
                if (mmproj != null) {
                    command += listOf("--mmproj", mmproj.absolutePath, "--no-mmproj-offload")
                }
                val builder = ProcessBuilder(command)
                    .directory(libDir)
                    .redirectErrorStream(true)
                builder.environment()["LD_LIBRARY_PATH"] =
                    "${libDir.absolutePath}:/system/lib64:/vendor/lib64"
                val process = try {
                    builder.start()
                } catch (t: Throwable) {
                    throw LocalEngineException("无法启动本地运行时（$label）：${t.message ?: t.javaClass.simpleName}", t)
                }
                return LlamaServer(process, "http://127.0.0.1:$port", label)
            }

            private fun freePort(): Int {
                ServerSocket(0, 1, InetAddress.getByName("127.0.0.1")).use { return it.localPort }
            }
        }
    }
}
