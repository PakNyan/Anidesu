package id.shisen.app.data.subtitle

import id.shisen.app.data.model.SubtitleCue
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Mesin Auto-Sync Subtitle berbasis Real-Time Audio Voice Activity Detection (VAD) & Cross-Correlation.
 * Mengukur offset optimal antara segmen ucapan di audio PCM video dan timestamp cue subtitle.
 */
object AudioSpeechSyncEngine {
    private const val FRAME_MS = 25
    private const val MAX_FRAMES = 4800 // 120 detik sliding buffer
    private const val MIN_SPEECH_RMS = 0.018f

    @Volatile
    private var sampleRate: Int = 48000

    @Volatile
    private var channelCount: Int = 2

    @Volatile
    private var pcmEncoding: Int = 2 // C.ENCODING_PCM_16BIT

    private val speechTimeline = ArrayList<Pair<Long, Boolean>>(MAX_FRAMES)
    private var accumSumSq = 0.0
    private var accumSamples = 0L
    private var frameStartPtsMs = 0L

    @Synchronized
    fun reset() {
        speechTimeline.clear()
        accumSumSq = 0.0
        accumSamples = 0L
        frameStartPtsMs = 0L
    }

    @Synchronized
    fun configureFormat(sr: Int, ch: Int, encoding: Int = 2) {
        sampleRate = sr.coerceAtLeast(8000)
        channelCount = ch.coerceAtLeast(1)
        pcmEncoding = encoding
    }

    @Synchronized
    fun ingestPcm(buffer: ByteBuffer, presentationTimeUs: Long) {
        if (pcmEncoding != 2 || !buffer.hasRemaining()) return
        val dup = buffer.slice().order(ByteOrder.LITTLE_ENDIAN)
        val ptsMs = (presentationTimeUs / 1000L).coerceAtLeast(0L)
        if (accumSamples == 0L) frameStartPtsMs = ptsMs

        val samplesPerFrame = ((sampleRate * channelCount * FRAME_MS) / 1000).coerceAtLeast(1)
        while (dup.remaining() >= 2) {
            val sample = dup.short.toDouble() / 32768.0
            accumSumSq += sample * sample
            accumSamples++
            if (accumSamples >= samplesPerFrame) {
                val rms = sqrt(accumSumSq / accumSamples).toFloat()
                val isSpeech = rms >= MIN_SPEECH_RMS
                if (speechTimeline.size >= MAX_FRAMES) {
                    speechTimeline.removeAt(0)
                }
                speechTimeline.add(frameStartPtsMs to isSpeech)
                frameStartPtsMs += FRAME_MS
                accumSumSq = 0.0
                accumSamples = 0L
            }
        }
    }

    @Synchronized
    fun hasEnoughTelemetry(): Boolean = speechTimeline.size >= 40

    fun computeOptimalOffsetMs(cues: List<SubtitleCue>): Long {
        if (cues.isEmpty()) return 0L
        val snapshot = synchronized(this) {
            if (speechTimeline.size < 40) return 0L
            speechTimeline.toList()
        }
        val firstPts = snapshot.first().first
        val lastPts = snapshot.last().first
        val relevantCues = cues.filter { it.endMs >= firstPts - 10_000L && it.startMs <= lastPts + 10_000L }
        if (relevantCues.size < 3) return 0L

        var bestLagMs = 0L
        var bestScore = Long.MIN_VALUE

        var lag = -8000L
        while (lag <= 8000L) {
            var score = 0L
            for ((pts, isSpeech) in snapshot) {
                val shifted = pts - lag
                val insideCue = relevantCues.any { shifted in it.startMs..it.endMs }
                score += when {
                    isSpeech && insideCue -> 3L
                    !isSpeech && !insideCue -> 1L
                    isSpeech && !insideCue -> -1L
                    else -> -2L
                }
            }
            if (score > bestScore || (score == bestScore && abs(lag) < abs(bestLagMs))) {
                bestScore = score
                bestLagMs = lag
            }
            lag += 100L
        }
        return bestLagMs
    }
}
