package com.yrlwa.spacelingo

import com.yrlwa.spacelingo.audio.SegmentEvent
import com.yrlwa.spacelingo.audio.SpeechSegmenter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class SpeechSegmenterTest {
    private val rate = 24000

    private fun silence(ms: Int): ShortArray = ShortArray(rate * ms / 1000)

    private fun tone(ms: Int, amplitude: Double = 11000.0): ShortArray {
        val count = rate * ms / 1000
        return ShortArray(count) { index ->
            (amplitude * sin(2.0 * PI * 220.0 * index / rate)).toInt().toShort()
        }
    }

    private fun feed(segmenter: SpeechSegmenter, pcm: ShortArray): List<SegmentEvent> {
        val events = ArrayList<SegmentEvent>()
        val chunk = rate / 10
        var offset = 0
        while (offset < pcm.size) {
            val count = minOf(chunk, pcm.size - offset)
            events += segmenter.process(pcm.copyOfRange(offset, offset + count))
            offset += count
        }
        return events
    }

    @Test
    fun speechIsDetectedAndEndedOnSilence() {
        val segmenter = SpeechSegmenter(
            sampleRate = rate,
            silenceMs = 200,
            minSpeechMs = 220,
            maxSegmentMs = 3000,
            preRollMs = 100,
        )
        val events = ArrayList<SegmentEvent>()
        events += feed(segmenter, silence(500))
        events += feed(segmenter, tone(1000))
        events += feed(segmenter, silence(500))

        assertTrue(events.any { it is SegmentEvent.SpeechStarted })
        val segments = events.filterIsInstance<SegmentEvent.SegmentEnded>()
        assertEquals(1, segments.size)
        assertFalse(segments.first().forced)
        assertTrue("speech should be at least one second", segments.first().durationMs >= 1000)
        assertTrue("speech should include trailing silence", segments.first().pcm.isNotEmpty())
    }

    @Test
    fun continuousSoundIsForceCutAtMaximumLength() {
        val segmenter = SpeechSegmenter(
            sampleRate = rate,
            silenceMs = 300,
            minSpeechMs = 220,
            maxSegmentMs = 600,
            preRollMs = 100,
        )
        feed(segmenter, silence(300))
        val events = feed(segmenter, tone(1500))
        val segments = events.filterIsInstance<SegmentEvent.SegmentEnded>()
        assertTrue(segments.isNotEmpty())
        assertTrue(segments.first().forced)
        assertTrue(segments.first().durationMs <= 700)
    }

    @Test
    fun veryShortBlipIsNotEmittedAsSpeech() {
        val segmenter = SpeechSegmenter(
            sampleRate = rate,
            silenceMs = 200,
            minSpeechMs = 220,
            maxSegmentMs = 3000,
            preRollMs = 100,
        )
        feed(segmenter, silence(300))
        val events = ArrayList<SegmentEvent>()
        events += feed(segmenter, tone(60))
        events += feed(segmenter, silence(400))
        assertTrue(events.filterIsInstance<SegmentEvent.SegmentEnded>().isEmpty())
    }

    @Test
    fun silenceNeverStartsSpeech() {
        val segmenter = SpeechSegmenter(sampleRate = rate)
        val events = feed(segmenter, silence(1500))
        assertTrue(events.isEmpty())
    }
}
