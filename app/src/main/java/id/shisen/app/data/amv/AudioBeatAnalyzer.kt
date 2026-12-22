package id.shisen.app.data.amv

import android.content.Context
import android.database.Cursor
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Menganalisis file musik lokal menggunakan MediaExtractor + MediaCodec tanpa izin penyimpanan luas.
 * Menghasilkan durasi, estimasi BPM, timestamp ketukan kuat (beat/snare), dan area drop energi tinggi.
 */
object AudioBeatAnalyzer {
    private const val TAG = "AudioBeatAnalyzer"
    private const val WINDOW_SEC = 0.02 // jendela RMS 20ms agar deteksi ketukan tajam (±10-20ms)
    private const val MAX_DECODE_SEC = 180.0
    private const val LOWPASS_CUTOFF_HZ = 160.0 // fokus energi kick drum & sub-bass

    suspend fun analyze(context: Context, uri: Uri): Result<AmvAudioBeatInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val displayName = queryDisplayName(context, uri) ?: "music_track"
            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            try {
                extractor.setDataSource(context, uri, null)
                val trackIndex = (0 until extractor.trackCount).firstOrNull { idx ->
                    extractor.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                } ?: throw IllegalStateException("File audio tidak berisi trek suara yang didukung.")

                val format = extractor.getTrackFormat(trackIndex)
                val mime = format.getString(MediaFormat.KEY_MIME)
                    ?: throw IllegalStateException("Format audio tidak dikenali.")
                val sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                } else 44100
                val channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    format.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                } else 2
                val rawDurationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) {
                    format.getLong(MediaFormat.KEY_DURATION)
                } else 0L
                val declaredDurationSec = (rawDurationUs / 1_000_000.0).coerceAtLeast(0.0)

                extractor.selectTrack(trackIndex)
                codec = MediaCodec.createDecoderByType(mime).apply {
                    configure(format, null, null, 0)
                    start()
                }

                val samplesPerWindow = (sampleRate * WINDOW_SEC).roundToInt().coerceAtLeast(128)
                val dt = 1.0 / sampleRate.toDouble()
                val rc = 1.0 / (2.0 * Math.PI * LOWPASS_CUTOFF_HZ)
                val lpAlpha = (dt / (rc + dt)).coerceIn(0.005, 0.25)
                var lpState = 0.0

                val fullEnergies = ArrayList<Double>(9000)
                val lowEnergies = ArrayList<Double>(9000)
                var sumSqFull = 0.0
                var sumSqLow = 0.0
                var sampleCountInWindow = 0
                var totalFramesDecoded = 0L
                var firstAudioPtsUs = -1L

                val bufferInfo = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                val maxFrames = (sampleRate * MAX_DECODE_SEC).toLong()

                while (!outputDone && totalFramesDecoded < maxFrames) {
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            val sampleSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            if (firstAudioPtsUs < 0L && bufferInfo.presentationTimeUs >= 0L) {
                                firstAudioPtsUs = bufferInfo.presentationTimeUs
                            }
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val shortBuf = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                            val totalShorts = shortBuf.remaining()
                            var i = 0
                            while (i + channels - 1 < totalShorts) {
                                var mono = 0.0
                                for (c in 0 until channels) {
                                    mono += shortBuf.get(i + c) / 32768.0
                                }
                                mono /= channels
                                // 1-pole low-pass untuk mengisolasi dentuman kick/bass dari vokal & hi-hat
                                lpState += lpAlpha * (mono - lpState)
                                sumSqFull += mono * mono
                                sumSqLow += lpState * lpState
                                sampleCountInWindow++
                                totalFramesDecoded++
                                if (sampleCountInWindow >= samplesPerWindow) {
                                    fullEnergies.add(sqrt(sumSqFull / sampleCountInWindow))
                                    lowEnergies.add(sqrt(sumSqLow / sampleCountInWindow))
                                    sumSqFull = 0.0
                                    sumSqLow = 0.0
                                    sampleCountInWindow = 0
                                }
                                i += channels
                            }
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }

                if (sampleCountInWindow > 0) {
                    fullEnergies.add(sqrt(sumSqFull / sampleCountInWindow))
                    lowEnergies.add(sqrt(sumSqLow / sampleCountInWindow))
                }

                val decodedDurationSec = totalFramesDecoded.toDouble() / sampleRate.toDouble()
                val durationSec = if (declaredDurationSec > 0.5) declaredDurationSec else decodedDurationSec.coerceAtLeast(1.0)
                val maxFull = fullEnergies.maxOrNull()?.takeIf { it > 1e-6 } ?: 1.0
                val maxLow = lowEnergies.maxOrNull()?.takeIf { it > 1e-6 } ?: 1.0
                val normFull = fullEnergies.map { (it / maxFull).coerceIn(0.0, 1.0) }
                val normLow = lowEnergies.map { (it / maxLow).coerceIn(0.0, 1.0) }
                // Bobot tinggi ke low-band agar beat terkunci pada dentuman kick/bass sebenarnya
                val onset = computeCombinedOnset(normLow, normFull)
                val ptsOffsetSec = if (firstAudioPtsUs > 0L && firstAudioPtsUs < 500_000L) {
                    firstAudioPtsUs / 1_000_000.0
                } else 0.0

                val bpm = estimateBpmByAutocorrelation(onset, WINDOW_SEC)
                val strongBeats = detectPhaseLockedBeats(onset, normLow, bpm, WINDOW_SEC, ptsOffsetSec)
                val drops = detectDrops(normFull, WINDOW_SEC)
                    .map { round3(it + ptsOffsetSec) }
                val envelope = downsampleEnvelope(normFull, 64)

                AmvAudioBeatInfo(
                    uriString = uri.toString(),
                    displayName = displayName,
                    durationSec = round2(durationSec),
                    sampleRate = sampleRate,
                    estimatedBpm = bpm,
                    strongBeatsSec = strongBeats,
                    dropTimestampsSec = drops,
                    energyEnvelope = envelope
                )
            } finally {
                runCatching { codec?.stop() }
                runCatching { codec?.release() }
                runCatching { extractor.release() }
            }
        }.onFailure { err ->
            Log.e(TAG, "Audio beat analysis failed", err)
        }
    }

    internal fun computeCombinedOnset(lowEnergy: List<Double>, fullEnergy: List<Double>): DoubleArray {
        val n = minOf(lowEnergy.size, fullEnergy.size)
        if (n < 2) return DoubleArray(0)
        val out = DoubleArray(n)
        for (i in 1 until n) {
            val dLow = (lowEnergy[i] - lowEnergy[i - 1]).coerceAtLeast(0.0)
            val dFull = (fullEnergy[i] - fullEnergy[i - 1]).coerceAtLeast(0.0)
            // Prioritaskan kick drum (low-band) + snare transient (full-band)
            out[i] = 0.65 * dLow + 0.35 * dFull
        }
        return out
    }

    internal fun estimateBpmByAutocorrelation(onset: DoubleArray, windowSec: Double = WINDOW_SEC): Int {
        if (onset.size < 40) return 124
        val minLag = (60.0 / 180.0 / windowSec).roundToInt().coerceAtLeast(5)
        val maxLag = (60.0 / 75.0 / windowSec).roundToInt().coerceAtMost(onset.size / 2)
        if (maxLag <= minLag) return 124

        // Kurangi rata-rata agar bagian lagu konstan tidak bias ke lag terpendek
        val mean = onset.average()
        val centered = DoubleArray(onset.size) { onset[it] - mean }
        val limit = centered.size.coerceAtMost(4000)

        var bestLag = minLag
        var bestScore = Double.NEGATIVE_INFINITY
        for (lag in minLag..maxLag) {
            var sum = 0.0
            var j = 0
            val maxJ = limit - lag
            while (j < maxJ) {
                sum += centered[j] * centered[j + lag]
                j++
            }
            val avgCorr = if (maxJ > 0) sum / maxJ else 0.0
            val candidateBpm = 60.0 / (lag * windowSec)
            // Prioritas lembut pada tempo AMV alami (100..155 BPM) untuk hindari half/double-time salah
            val prior = if (candidateBpm in 98.0..158.0) 1.12 else 1.0
            val score = avgCorr * prior
            if (score > bestScore) {
                bestScore = score
                bestLag = lag
            }
        }
        var bpm = (60.0 / (bestLag * windowSec)).roundToInt()
        while (bpm < 78) bpm *= 2
        while (bpm > 180) bpm = (bpm / 2.0).roundToInt()
        return bpm.coerceIn(75, 180)
    }

    /**
     * Kunci deteksi beat ke grid fase tempo nyata (BPM + offset beat pertama) lalu
     * pertajam ke puncak kick/onset terdekat (±60ms) agar setiap cut mendarat tepat di ketukan.
     */
    internal fun detectPhaseLockedBeats(
        onset: DoubleArray,
        lowEnergy: List<Double>,
        bpm: Int,
        windowSec: Double = WINDOW_SEC,
        ptsOffsetSec: Double = 0.0
    ): List<Double> {
        if (onset.size < 10) return emptyList()
        val beatPeriodSec = 60.0 / bpm.coerceIn(75, 180)
        val beatPeriodWin = beatPeriodSec / windowSec
        val phaseSteps = beatPeriodWin.roundToInt().coerceAtLeast(4)

        // Cari offset fase pertama yang memaksimalkan energi onset pada seluruh grid lagu
        var bestPhase = 0
        var bestPhaseScore = Double.NEGATIVE_INFINITY
        val evalLimit = onset.size.coerceAtMost(4500)
        for (phase in 0 until phaseSteps) {
            var score = 0.0
            var k = 0
            while (true) {
                val idx = (phase + k * beatPeriodWin).roundToInt()
                if (idx >= evalLimit) break
                val localMax = maxOf(
                    onset[idx],
                    if (idx > 0) onset[idx - 1] * 0.85 else 0.0,
                    if (idx + 1 < onset.size) onset[idx + 1] * 0.85 else 0.0
                )
                score += localMax
                k++
            }
            if (score > bestPhaseScore) {
                bestPhaseScore = score
                bestPhase = phase
            }
        }

        val searchRadius = (0.06 / windowSec).roundToInt().coerceIn(1, 4)
        val beats = ArrayList<Double>()
        var k = 0
        while (true) {
            val gridIdx = (bestPhase + k * beatPeriodWin).roundToInt()
            if (gridIdx >= onset.size) break
            val from = (gridIdx - searchRadius).coerceAtLeast(0)
            val to = (gridIdx + searchRadius).coerceAtMost(onset.lastIndex)
            var peakIdx = gridIdx
            var peakVal = -1.0
            for (i in from..to) {
                val combined = onset[i] + (lowEnergy.getOrElse(i) { 0.0 } * 0.15)
                if (combined > peakVal) {
                    peakVal = combined
                    peakIdx = i
                }
            }
            // Jika puncak transient nyata dekat grid, pakai puncak tersebut; selain itu kunci ke grid BPM stabil
            val chosenIdx = if (onset[peakIdx] >= 0.03) peakIdx else gridIdx
            beats.add(round3(chosenIdx * windowSec + ptsOffsetSec))
            k++
        }
        return beats.distinct().take(600)
    }

    internal fun detectStrongBeats(energy: List<Double>, windowSec: Double = 0.05): List<Double> {
        if (energy.size < 6) return emptyList()
        val fluxes = DoubleArray(energy.size)
        for (i in 1 until energy.size) {
            val delta = energy[i] - energy[i - 1]
            fluxes[i] = if (delta > 0) delta else 0.0
        }
        val avgFlux = fluxes.average()
        val stdFlux = sqrt(fluxes.map { (it - avgFlux) * (it - avgFlux) }.average())
        val threshold = (avgFlux + 0.95 * stdFlux).coerceAtLeast(0.045)
        val minSpacingWindows = (0.28 / windowSec).roundToInt().coerceAtLeast(3)

        val peaks = ArrayList<Double>()
        var lastIdx = -minSpacingWindows
        for (i in 2 until energy.size - 1) {
            val f = fluxes[i]
            if (f >= threshold && f >= fluxes[i - 1] && f >= fluxes[i + 1] && (i - lastIdx) >= minSpacingWindows) {
                peaks.add(round3(i * windowSec))
                lastIdx = i
            }
        }
        return peaks.take(600)
    }

    internal fun estimateBpm(beatsSec: List<Double>): Int {
        if (beatsSec.size < 4) return 124
        val intervals = ArrayList<Double>()
        for (i in 1 until beatsSec.size) {
            val diff = beatsSec[i] - beatsSec[i - 1]
            if (diff in 0.25..1.5) intervals.add(diff)
        }
        if (intervals.isEmpty()) return 124
        val sorted = intervals.sorted()
        val median = sorted[sorted.size / 2]
        var bpm = (60.0 / median).roundToInt()
        while (bpm < 78) bpm *= 2
        while (bpm > 180) bpm = (bpm / 2.0).roundToInt()
        return bpm.coerceIn(70, 185)
    }

    internal fun detectDrops(energy: List<Double>, windowSec: Double = 0.05): List<Double> {
        if (energy.size < 20) return emptyList()
        val lookback = (2.0 / windowSec).roundToInt().coerceAtLeast(10)
        val lookahead = (1.5 / windowSec).roundToInt().coerceAtLeast(8)
        val minSpacing = (6.0 / windowSec).roundToInt().coerceAtLeast(20)
        val drops = ArrayList<Double>()
        var lastDrop = -minSpacing
        for (i in lookback until energy.size - lookahead) {
            val prevAvg = energy.subList(i - lookback, i).average()
            val nextAvg = energy.subList(i, i + lookahead).average()
            if (nextAvg > 0.50 && (nextAvg - prevAvg) >= 0.18 && (i - lastDrop) >= minSpacing) {
                drops.add(round3(i * windowSec))
                lastDrop = i
            }
        }
        if (drops.isEmpty()) {
            val peakIdx = energy.indices.maxByOrNull { energy[it] } ?: 0
            if (peakIdx > 0) drops.add(round3(peakIdx * windowSec))
        }
        return drops.take(20)
    }

    private fun downsampleEnvelope(energy: List<Double>, buckets: Int): List<Double> {
        if (energy.isEmpty()) return emptyList()
        if (energy.size <= buckets) return energy.map { round2(it) }
        val step = energy.size.toDouble() / buckets
        return (0 until buckets).map { b ->
            val start = (b * step).toInt().coerceIn(0, energy.lastIndex)
            val end = (((b + 1) * step).toInt()).coerceIn(start + 1, energy.size)
            round2(energy.subList(start, end).maxOrNull() ?: 0.0)
        }
    }

    internal fun queryDisplayName(context: Context, uri: Uri): String? {
        return runCatching {
            val cursor: Cursor? = context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )
            cursor?.use {
                if (it.moveToFirst()) {
                    val idx = it.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) it.getString(idx) else null
                } else null
            }
        }.getOrNull()
    }

    private fun round2(v: Double): Double = round(v * 100.0) / 100.0
    private fun round3(v: Double): Double = round(v * 1000.0) / 1000.0
}
