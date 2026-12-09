package com.engfred.musicplayer.feature_automix.data.analysis

import com.engfred.musicplayer.core.domain.model.AudioFile
import com.engfred.musicplayer.feature_automix.domain.analysis.TrackAnalyzer
import com.engfred.musicplayer.feature_automix.domain.model.TrackAudioAnalysis
import com.engfred.musicplayer.feature_automix.domain.planning.TempoEstimator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

@Singleton
class LocalTrackAnalyzer @Inject constructor(
    private val decoder: AudioWindowDecoder
) : TrackAnalyzer {
    override suspend fun analyze(audioFile: AudioFile): TrackAudioAnalysis = withContext(Dispatchers.Default) {
        require(audioFile.duration > 0L) { "Cannot analyze a track without a known duration." }

        val windowDurationMs = minOf(30_000L, audioFile.duration)
        val intro = decoder.decode(audioFile.uri, 0L, windowDurationMs)
        val outroStartMs = (audioFile.duration - windowDurationMs).coerceAtLeast(0L)
        val outro = if (outroStartMs == 0L) intro
        else decoder.decode(audioFile.uri, outroStartMs, windowDurationMs)

        val introTempo = TempoEstimator.estimate(intro.samples, intro.sampleRateHz)
        val outroTempo = TempoEstimator.estimate(outro.samples, outro.sampleRateHz)
        val activeStartMs = findActiveStartMs(intro.samples, intro.sampleRateHz)
        val loudnessDb = rmsDb(intro.samples, outro.samples)
        val fingerprint = listOf(
            audioFile.duration,
            audioFile.size ?: -1L,
            audioFile.dateAdded
        ).joinToString(":")

        TrackAudioAnalysis(
            trackId = audioFile.id,
            durationMs = audioFile.duration,
            tempoBpm = chooseTempo(introTempo?.bpm, outroTempo?.bpm),
            introBeatOffsetMs = introTempo?.beatOffsetMs,
            outroBeatOffsetMs = outroTempo?.beatOffsetMs,
            outroWindowStartMs = outroStartMs,
            introActiveStartMs = activeStartMs,
            loudnessDb = loudnessDb,
            sourceFingerprint = fingerprint
        )
    }

    private fun chooseTempo(introBpm: Double?, outroBpm: Double?): Double? {
        if (introBpm == null) return outroBpm
        if (outroBpm == null) return introBpm
        return if (kotlin.math.abs(introBpm - outroBpm) <= 3.0) {
            (introBpm + outroBpm) / 2.0
        } else {
            null
        }
    }

    private fun findActiveStartMs(samples: FloatArray, sampleRateHz: Int): Long {
        if (samples.isEmpty() || sampleRateHz <= 0) return 0L
        val frameSize = (sampleRateHz / 10).coerceAtLeast(1)
        var peakRms = 0.0
        val frameRms = DoubleArray((samples.size + frameSize - 1) / frameSize)
        for (frame in frameRms.indices) {
            val start = frame * frameSize
            val end = minOf(start + frameSize, samples.size)
            var sum = 0.0
            for (index in start until end) {
                val sample = samples[index].toDouble()
                sum += sample * sample
            }
            frameRms[frame] = sqrt(sum / (end - start))
            peakRms = max(peakRms, frameRms[frame])
        }

        val threshold = max(0.0005, peakRms * 0.08)
        val firstActiveFrame = frameRms.indexOfFirst { it >= threshold }.coerceAtLeast(0)
        return firstActiveFrame * 100L
    }

    private fun rmsDb(first: FloatArray, second: FloatArray): Double? {
        val count = first.size + second.size
        if (count == 0) return null
        var sum = 0.0
        for (sample in first) sum += sample.toDouble() * sample
        for (sample in second) sum += sample.toDouble() * sample
        val rms = sqrt(sum / count)
        return if (rms > 0.0) 20.0 * log10(rms) else null
    }
}
