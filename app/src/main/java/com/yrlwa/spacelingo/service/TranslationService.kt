package com.yrlwa.spacelingo.service

import android.Manifest
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.yrlwa.spacelingo.R
import com.yrlwa.spacelingo.audio.AudioCaptureEngine
import com.yrlwa.spacelingo.audio.PcmUtils
import com.yrlwa.spacelingo.audio.SegmentEvent
import com.yrlwa.spacelingo.audio.SpeechSegmenter
import com.yrlwa.spacelingo.audio.WavEncoder
import com.yrlwa.spacelingo.data.HistoryStore
import com.yrlwa.spacelingo.data.SettingsRepository
import com.yrlwa.spacelingo.local.LocalEngine
import com.yrlwa.spacelingo.local.LocalModels
import com.yrlwa.spacelingo.model.AppSettings
import com.yrlwa.spacelingo.model.EngineMode
import com.yrlwa.spacelingo.model.EntryPhase
import com.yrlwa.spacelingo.model.Language
import com.yrlwa.spacelingo.model.Languages
import com.yrlwa.spacelingo.model.SubtitleEntry
import com.yrlwa.spacelingo.state.LiveState
import com.yrlwa.spacelingo.ui.MainActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Owns the MediaProjection capture session, the fully local llama-server pipeline
 * (Qwen3-ASR + HY-MT) and the floating subtitle overlay.
 */
class TranslationService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var settings: AppSettings = AppSettings()
    private var target: Language = Languages.default

    @Volatile
    private var active = false

    @Volatile
    private var stopping = false
    private var mediaProjection: MediaProjection? = null
    private var audioEngine: AudioCaptureEngine? = null
    private var overlay: OverlayController? = null
    private var engine: LocalEngine? = null

    private var queue: Channel<LocalSegment>? = null
    private var audioJob: Job? = null
    private var queueJob: Job? = null
    private var monitorJob: Job? = null
    private var overlayJob: Job? = null
    private var styleJob: Job? = null
    private var loadJob: Job? = null

    @Volatile
    private var lastAudibleAt = 0L
    private var silenceHintShown = false

    private data class LocalSegment(val wav: ByteArray, val endedAt: Long)

    private val projectionCallback = object : MediaProjection.Callback() {
        override fun onStop() {
            mainHandler.post { if (!stopping && active) failAndStop("系统已结束录屏/音频授权") }
        }
    }

    override fun onCreate() {
        super.onCreate()
        SettingsRepository.init(applicationContext)
        LocalModels.init(applicationContext)
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopSession()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                if (active || stopping) return START_NOT_STICKY
                try {
                    ServiceCompat.startForeground(
                        this,
                        NOTIFICATION_ID,
                        buildNotification("正在准备内部音频捕获…"),
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
                    )
                } catch (t: Throwable) {
                    LiveState.setError("无法启动前台服务：${t.message ?: t.javaClass.simpleName}", "已停止")
                    stopSelf()
                    return START_NOT_STICKY
                }
                handleStart(intent)
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        if (!stopping) {
            stopping = true
            active = false
            releaseSessionResources()
            LiveState.endSession("已停止")
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun handleStart(intent: Intent) {
        active = true
        stopping = false
        settings = SettingsRepository.settings.value
        target = settings.targetLanguage

        if (!LocalModels.isReady()) {
            failAndStop("本地模型尚未下载完成，请先在设置里下载约 2.2GB 模型")
            return
        }
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
        val resultData = IntentCompat.getParcelableExtra(intent, EXTRA_RESULT_DATA, Intent::class.java)
        if (resultCode != Activity.RESULT_OK || resultData == null) {
            failAndStop("没有获得录屏/音频授权")
            return
        }
        val projectionManager = getSystemService(MediaProjectionManager::class.java)
        val projection = try {
            projectionManager.getMediaProjection(resultCode, resultData)
        } catch (t: Throwable) {
            null
        }
        if (projection == null) {
            failAndStop("系统没有提供音频捕获令牌，请重试")
            return
        }
        mediaProjection = projection
        projection.registerCallback(projectionCallback, mainHandler)

        val controller = OverlayController(this) { stopSession() }
        try {
            controller.attach()
        } catch (t: Throwable) {
            failAndStop(t.message ?: "悬浮字幕添加失败")
            return
        }
        overlay = controller

        LiveState.beginSession(EngineMode.LOCAL, target.id)
        startOverlayCollectors()

        LiveState.setStatus("正在加载本地模型（约需 20～60 秒）…")
        updateNotification("本地模型加载中…")
        loadEngines()
    }

    private fun startOverlayCollectors() {
        overlayJob = serviceScope.launch {
            LiveState.state
                .map { state ->
                    OverlayData(
                        entries = state.sessionEntries.takeLast(2),
                        status = state.status,
                        lastLatencyMs = state.lastLatencyMs,
                        activeEntryId = state.activeEntryId,
                        activeMode = state.activeMode,
                    )
                }
                .distinctUntilChanged()
                .collect { overlay?.render(it) }
        }
        styleJob = serviceScope.launch {
            SettingsRepository.settings
                .map { Triple(it.showOriginal, it.overlayFontScale, it.overlayOpacity) }
                .distinctUntilChanged()
                .collect { overlay?.refreshStyle() }
        }
    }

    private fun loadEngines() {
        loadJob?.cancel()
        loadJob = serviceScope.launch {
            try {
                val loaded = LocalEngine(applicationContext)
                // Assign before the blocking start so a stop during loading can close it.
                engine = loaded
                withContext(Dispatchers.IO) { loaded.start() }
                if (!active || stopping) {
                    withContext(Dispatchers.IO) { loaded.close() }
                    return@launch
                }
                startEngineSession()
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                mainHandler.post {
                    if (!stopping) {
                        failAndStop("本地模型加载失败：${cleanError(t)}")
                    }
                }
            }
        }
    }

    private fun startEngineSession() {
        if (!active || stopping) return
        silenceHintShown = false
        val channel = Channel<LocalSegment>(capacity = 4)
        queue = channel
        queueJob = serviceScope.launch(Dispatchers.IO) {
            try {
                for (segment in channel) {
                    if (!active || stopping) break
                    processSegment(segment)
                }
            } catch (t: Throwable) {
                if (t is CancellationException) throw t
                mainHandler.post {
                    if (!stopping) failAndStop("本地同传异常：${cleanError(t)}")
                }
            }
        }
        updateNotification("本地同传 · 正在聆听")
        LiveState.setListening("本地引擎已就绪，正在聆听 X Spaces…")
        startAudioCapture()
    }

    private fun startAudioCapture() {
        if (!active || stopping) return
        val projection = mediaProjection ?: run {
            failAndStop("音频捕获令牌已失效")
            return
        }
        val capture = AudioCaptureEngine(applicationContext, projection, AudioCaptureEngine.SAMPLE_RATE)
        val vad = SpeechSegmenter(
            sampleRate = AudioCaptureEngine.SAMPLE_RATE,
            silenceMs = 350,
            maxSegmentMs = 7000,
            preRollMs = 200,
        )
        try {
            capture.start()
        } catch (t: Throwable) {
            failAndStop("内部音频捕获启动失败：${cleanError(t)}")
            return
        }
        audioEngine = capture
        lastAudibleAt = SystemClock.elapsedRealtime()
        audioJob?.cancel()
        audioJob = serviceScope.launch {
            capture.readLoop(
                onChunk = { samples -> onAudioChunk(samples, vad) },
                onError = { t ->
                    mainHandler.post {
                        if (!stopping && active) failAndStop("音频捕获中断：${t.message ?: "读取失败"}")
                    }
                },
            )
        }
        startSilenceMonitor()
    }

    private fun onAudioChunk(samples: ShortArray, vad: SpeechSegmenter) {
        if (!active || stopping) return
        val level = PcmUtils.level(samples)
        if (level >= AUDIBLE_LEVEL) lastAudibleAt = SystemClock.elapsedRealtime()
        LiveState.setLevel(level)

        val events = vad.process(samples)
        events.forEach { event ->
            if (event is SegmentEvent.SegmentEnded) {
                val endedAt = SystemClock.elapsedRealtime()
                enqueueSegment(WavEncoder.encode(event.pcm, AudioCaptureEngine.SAMPLE_RATE), endedAt)
            }
        }
    }

    private fun enqueueSegment(wav: ByteArray, endedAt: Long) {
        if (!active || stopping) return
        val q = queue ?: return
        val segment = LocalSegment(wav, endedAt)
        if (q.trySend(segment).isFailure) {
            q.tryReceive()
            q.trySend(segment)
            LiveState.setError("本地处理速度跟不上，已丢弃较早的一段字幕")
        }
    }

    private suspend fun processSegment(segment: LocalSegment) {
        val local = engine ?: return
        var workingEntry: SubtitleEntry? = null
        try {
            if (!active || stopping) return
            LiveState.setStatus("正在本地识别…")
            val source = local.transcribe(segment.wav).trim()
            if (source.isBlank()) {
                LiveState.setStatus(idleStatus())
                return
            }
            val entry = SubtitleEntry(
                timestamp = System.currentTimeMillis(),
                source = source,
                translation = "",
                targetLanguageId = target.id,
                mode = EngineMode.LOCAL,
                latencyMs = null,
                streaming = true,
                phase = EntryPhase.TRANSLATING,
            )
            workingEntry = entry
            LiveState.setError(null)
            LiveState.addEntry(entry)
            LiveState.setStatus("正在本地翻译…")

            val collected = StringBuilder()
            var firstDeltaAt: Long? = null
            val full = withContext(Dispatchers.IO) {
                local.streamTranslation(source, target) { delta ->
                    val deltaAt = firstDeltaAt ?: SystemClock.elapsedRealtime().also { firstDeltaAt = it }
                    collected.append(delta)
                    val latency = (deltaAt - segment.endedAt).coerceAtLeast(0)
                    val updated = entry.copy(
                        translation = collected.toString(),
                        latencyMs = latency,
                        streaming = true,
                    )
                    workingEntry = updated
                    if (active && !stopping) LiveState.upsertEntry(updated, makeActive = true)
                }
            }
            if (!active || stopping) return
            val latency = firstDeltaAt?.let { (it - segment.endedAt).coerceAtLeast(0) }
            val finished = entry.copy(
                translation = full.ifBlank { collected.toString() },
                latencyMs = latency,
                streaming = false,
                phase = EntryPhase.FINAL,
            )
            LiveState.finalizeEntry(finished)
            runCatching { HistoryStore.append(applicationContext, finished) }
            LiveState.setStatus(idleStatus())
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            if (!active || stopping) return
            workingEntry?.let { failed ->
                val finalFailed = failed.copy(streaming = false, phase = EntryPhase.FAILED)
                if (finalFailed.hasText) LiveState.upsertEntry(finalFailed, makeActive = false)
                else LiveState.removeEntry(finalFailed.id)
            }
            LiveState.setError("本地识别/翻译失败：${cleanError(t)}", "继续聆听…")
        }
    }

    private fun startSilenceMonitor() {
        monitorJob?.cancel()
        monitorJob = serviceScope.launch {
            while (isActive) {
                delay(1500)
                if (!active || stopping) break
                val idle = SystemClock.elapsedRealtime() - lastAudibleAt
                if (idle > SILENCE_HINT_MS && !silenceHintShown) {
                    silenceHintShown = true
                    LiveState.setStatus(SILENCE_HINT_TEXT)
                } else if (silenceHintShown && idle < 2000) {
                    silenceHintShown = false
                    LiveState.setStatus("正在聆听 X Spaces…")
                }
            }
        }
    }

    private fun idleStatus(): String = if (silenceHintShown) SILENCE_HINT_TEXT else "正在聆听 X Spaces…"

    private fun cleanError(t: Throwable): String =
        (t.message ?: t.javaClass.simpleName).lineSequence().firstOrNull()?.take(240)
            ?: t.javaClass.simpleName

    // ---------------------------------------------------------------- lifecycle

    private fun stopSession() {
        if (stopping) return
        LiveState.setError(null)
        stopSessionInternal()
    }

    private fun failAndStop(message: String) {
        if (stopping) return
        LiveState.setError(message, "已停止")
        stopSessionInternal()
    }

    private fun stopSessionInternal() {
        if (stopping) return
        stopping = true
        active = false
        cancelJobs()
        LiveState.state.value.sessionEntries.filter { it.streaming }.forEach { entry ->
            if (entry.hasText) {
                LiveState.finalizeEntry(entry.copy(streaming = false, phase = EntryPhase.FAILED))
            } else {
                LiveState.removeEntry(entry.id)
            }
        }
        releaseSessionResources()
        LiveState.endSession("已停止")
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun releaseSessionResources() {
        monitorJob?.cancel()
        audioJob?.cancel()
        queueJob?.cancel()
        overlayJob?.cancel()
        styleJob?.cancel()
        loadJob?.cancel()
        queue?.close()
        queue = null
        runCatching { audioEngine?.stop() }
        audioEngine = null
        val local = engine
        engine = null
        if (local != null) runCatching { local.close() }
        runCatching { overlay?.detach() }
        overlay = null
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
    }

    private fun cancelJobs() {
        monitorJob?.cancel()
        audioJob?.cancel()
        queueJob?.cancel()
        overlayJob?.cancel()
        styleJob?.cancel()
        loadJob?.cancel()
    }

    // ---------------------------------------------------------------- notification

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(text: String): Notification {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, TranslationService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.notification_title))
            .setContentText(text)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(R.string.notification_stop), stopIntent)
            .build()
    }

    private fun updateNotification(text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching {
            NotificationManagerCompat.from(this).notify(NOTIFICATION_ID, buildNotification(text))
        }
    }

    companion object {
        const val ACTION_START = "com.yrlwa.spacelingo.action.START"
        const val ACTION_STOP = "com.yrlwa.spacelingo.action.STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"

        private const val CHANNEL_ID = "spacelingo_listening"
        private const val NOTIFICATION_ID = 4102
        private const val SILENCE_HINT_MS = 8_000L
        private const val AUDIBLE_LEVEL = 0.05f
        private const val SILENCE_HINT_TEXT = "没有检测到内部声音：确认 X Spaces 正在播放，且未被系统静音"
    }
}
