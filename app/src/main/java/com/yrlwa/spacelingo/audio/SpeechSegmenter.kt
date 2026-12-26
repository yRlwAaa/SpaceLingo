package com.yrlwa.spacelingo.audio

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

sealed interface SegmentEvent {
    data object SpeechStarted : SegmentEvent
    data class SegmentEnded(
        val pcm: ShortArray,
        val durationMs: Int,
        val forced: Boolean,
    ) : SegmentEvent
}

/**
 * Lightweight energy VAD tuned for phone-internal playback audio.
 *
 * It keeps a small pre-roll, requires a few consecutive loud frames before speech starts,
 * and ends an utterance after [silenceMs] below the adaptive noise floor. Continuous sound
 * is force-cut at [maxSegmentMs] so captions can never wait forever. Pure Kotlin and
 * deterministic, so it is covered by JVM tests.
 */
class SpeechSegmenter(
    private val sampleRate: Int = 24000,
    private val frameMs: Int = 20,
    private val silenceMs: Int = 300,
    private val minSpeechMs: Int = 220,
    private val maxSegmentMs: Int = 7000,
    private val preRollMs: Int = 200,
) {
    private val frameSize: Int = sampleRate * frameMs / 1000
    private val requiredSilenceFrames: Int = ceil(silenceMs.toDouble() / frameMs).toInt().coerceAtLeast(1)
    private val preRollFrames: Int = ceil(preRollMs.toDouble() / frameMs).toInt().coerceAtLeast(0)
    private val maxFrames: Int = floor(maxSegmentMs.toDouble() / frameMs).toInt().coerceAtLeast(2)

    private val pending = ShortArray(frameSize)
    private var pendingSize = 0
    private val preRoll = ArrayDeque<ShortArray>()
    private val frames = ArrayList<ShortArray>()
    private var voicedFrames = 0
    private var aboveThresholdFrames = 0
    private var silenceFrames = 0
    private var noiseFloorDb = -60.0
    private var lastDb = -90.0

    var isSpeaking: Boolean = false
        private set

    val currentNoiseFloorDb: Double get() = noiseFloorDb
    val latestDb: Double get() = lastDb

    fun reset() {
        pendingSize = 0
        preRoll.clear()
        frames.clear()
        voicedFrames = 0
        aboveThresholdFrames = 0
        silenceFrames = 0
        noiseFloorDb = -60.0
        lastDb = -90.0
        isSpeaking = false
    }

    fun process(samples: ShortArray): List<SegmentEvent> {
        if (samples.isEmpty()) return emptyList()
        val events = ArrayList<SegmentEvent>(2)
        var offset = 0
        while (offset < samples.size) {
            val needed = frameSize - pendingSize
            val copy = minOf(needed, samples.size - offset)
            System.arraycopy(samples, offset, pending, pendingSize, copy)
            pendingSize += copy
            offset += copy
            if (pendingSize == frameSize) {
                processFrame(pending, events)
                pendingSize = 0
            }
        }
        return events
    }

    private fun processFrame(frame: ShortArray, events: MutableList<SegmentEvent>) {
        val db = frameDb(frame)
        lastDb = db
        val onThreshold = noiseFloorDb + 6.0
        val offThreshold = noiseFloorDb + 2.5

        if (!isSpeaking) {
            // This frame is also a candidate speech frame, so it is part of the pre-roll.
            preRoll.addLast(frame.copyOf())
            while (preRoll.size > preRollFrames + 2) preRoll.removeFirst()

            if (db >= onThreshold) aboveThresholdFrames++ else aboveThresholdFrames = 0

            if (aboveThresholdFrames >= 2) {
                frames.clear()
                frames.addAll(preRoll)
                preRoll.clear()
                voicedFrames = 2
                isSpeaking = true
                silenceFrames = if (db < offThreshold) 1 else 0
                aboveThresholdFrames = 0
                events += SegmentEvent.SpeechStarted
                if (frames.size >= maxFrames) finishSegment(events, forced = true)
            } else {
                adaptNoiseFloor(db)
            }
            return
        }

        frames += frame.copyOf()
        if (db >= onThreshold) voicedFrames++
        if (db < offThreshold) silenceFrames++ else silenceFrames = 0

        if (silenceFrames >= requiredSilenceFrames) {
            finishSegment(events, forced = false)
        } else if (frames.size >= maxFrames) {
            finishSegment(events, forced = true)
        }
    }

    private fun finishSegment(events: MutableList<SegmentEvent>, forced: Boolean) {
        val voicedMs = voicedFrames * frameMs
        val snapshot = frames.toList()
        frames.clear()
        preRoll.clear()
        isSpeaking = false
        voicedFrames = 0
        silenceFrames = 0
        aboveThresholdFrames = 0
        if (voicedMs >= minSpeechMs) {
            val pcm = ShortArray(snapshot.size * frameSize)
            snapshot.forEachIndexed { index, frame ->
                System.arraycopy(frame, 0, pcm, index * frameSize, frameSize)
            }
            events += SegmentEvent.SegmentEnded(
                pcm = pcm,
                durationMs = snapshot.size * frameMs,
                forced = forced,
            )
        }
    }

    private fun frameDb(frame: ShortArray): Double {
        var sum = 0.0
        for (sample in frame) {
            val value = sample.toDouble()
            sum += value * value
        }
        val rms = sqrt(sum / frame.size)
        if (rms < 0.5) return -90.0
        return 20.0 * log10(rms / 32768.0)
    }

    private fun adaptNoiseFloor(db: Double) {
        noiseFloorDb = if (db < noiseFloorDb) {
            noiseFloorDb * 0.7 + db * 0.3
        } else {
            noiseFloorDb * 0.995 + db * 0.005
        }
        noiseFloorDb = noiseFloorDb.coerceIn(-70.0, -20.0)
    }
}
