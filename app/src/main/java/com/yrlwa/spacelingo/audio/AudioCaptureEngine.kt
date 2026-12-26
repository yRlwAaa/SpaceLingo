package com.yrlwa.spacelingo.audio

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.max

/**
 * Captures the phone's internal media playback (not the microphone) through Android's
 * AudioPlaybackCapture API. 16 kHz mono PCM16 is sent as 100 ms chunks.
 */
class AudioCaptureEngine(
    context: Context,
    private val mediaProjection: MediaProjection,
    val sampleRate: Int = SAMPLE_RATE,
) {
    private val appContext = context.applicationContext
    private var audioRecord: AudioRecord? = null
    @Volatile
    private var capturing = false

    val chunkSamples: Int = sampleRate * CHUNK_MS / 1000

    @Synchronized
    fun start() {
        if (capturing) return
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            throw SecurityException("缺少录音权限")
        }
        val minBuffer = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuffer <= 0) {
            throw IllegalStateException("设备不支持 ${sampleRate}Hz 单声道内录（$minBuffer）")
        }
        val captureConfig = AudioPlaybackCaptureConfiguration.Builder(mediaProjection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        val format = AudioFormat.Builder()
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setSampleRate(sampleRate)
            .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .build()
        val bufferSize = max(minBuffer * 2, chunkSamples * 2 * 4)
        val record = AudioRecord.Builder()
            .setAudioPlaybackCaptureConfig(captureConfig)
            .setAudioFormat(format)
            .setBufferSizeInBytes(bufferSize)
            .build()
        if (record.state != AudioRecord.STATE_INITIALIZED) {
            record.release()
            throw IllegalStateException("音频捕获初始化失败（可能缺少录音权限或系统限制）")
        }
        try {
            record.startRecording()
        } catch (t: Throwable) {
            record.release()
            throw t
        }
        if (record.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            record.release()
            throw IllegalStateException("系统拒绝了内部音频捕获，请确认正在播放 X Spaces")
        }
        audioRecord = record
        capturing = true
    }

    /**
     * Blocks while capture is active. Call [stop] from another coroutine/thread to unblock.
     * [onChunk] is invoked on the IO dispatcher with a fresh ShortArray per chunk.
     */
    suspend fun readLoop(
        onChunk: (ShortArray) -> Unit,
        onError: (Throwable) -> Unit,
    ) = withContext(Dispatchers.IO) {
        val record = audioRecord ?: throw IllegalStateException("AudioRecord 尚未启动")
        val buffer = ShortArray(chunkSamples)
        try {
            while (capturing) {
                val read = record.read(buffer, 0, buffer.size, AudioRecord.READ_BLOCKING)
                if (read > 0) {
                    onChunk(if (read == buffer.size) buffer.copyOf() else buffer.copyOf(read))
                } else if (read == AudioRecord.ERROR_INVALID_OPERATION || read == AudioRecord.ERROR_BAD_VALUE) {
                    if (capturing) onError(IOException("音频读取错误：$read"))
                    break
                } else if (read < 0) {
                    if (capturing) onError(IOException("音频读取失败：$read"))
                    break
                }
            }
        } catch (t: Throwable) {
            if (capturing) onError(t)
        }
    }

    @Synchronized
    fun stop() {
        capturing = false
        val record = audioRecord
        audioRecord = null
        if (record != null) {
            runCatching { record.stop() }
            runCatching { record.release() }
        }
    }

    companion object {
        const val SAMPLE_RATE = 16000
        const val CHUNK_MS = 100
    }
}
