package com.engfred.musicplayer.feature_automix.domain.planning

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class TempoEstimate(
    val bpm: Double,
    val beatOffsetMs: Long,
    val confidence: Double
)

object TempoEstimator {
    private const val ENVELOPE_RATE_HZ = 100
    private const val MIN_BPM = 70
    private const val MAX_BPM = 180
    private const val MIN_CONFIDENCE = 0.12

    fun estimate(samples: FloatArray, sampleRateHz: Int): TempoEstimate? {
        if (sampleRateHz <= 0 || samples.isEmpty()) return null

        val hopSize = max(1, sampleRateHz / ENVELOPE_RATE_HZ)
        val frameCount = samples.size / hopSize
        if (frameCount < ENVELOPE_RATE_HZ * 8) return null

        val energy = DoubleArray(frameCount)
        for (frame in 0 until frameCount) {
            val start = frame * hopSize
            val end = min(start + hopSize, samples.size)
            var sum = 0.0
            for (index in start until end) {
                val value = samples[index].toDouble()
                sum += value * value
            }
            energy[frame] = sqrt(sum / (end - start))
        }

        val onset = DoubleArray(frameCount)
        var onsetMean = 0.0
        for (index in 1 until frameCount) {
            onset[index] = max(0.0, energy[index] - energy[index - 1])
            onsetMean += onset[index]
        }
        onsetMean /= frameCount
        if (onsetMean <= 1e-8) return null
        for (index in onset.indices) onset[index] = max(0.0, onset[index] - onsetMean)

        val minLag = (ENVELOPE_RATE_HZ * 60.0 / MAX_BPM).roundToInt()
        val maxLag = (ENVELOPE_RATE_HZ * 60.0 / MIN_BPM).roundToInt()
        var bestLag = 0
        var bestScore = 0.0

        for (lag in minLag..maxLag) {
            var correlation = 0.0
            var leftEnergy = 0.0
            var rightEnergy = 0.0
            for (index in 0 until frameCount - lag) {
                val left = onset[index]
                val right = onset[index + lag]
                correlation += left * right
                leftEnergy += left * left
                rightEnergy += right * right
            }
            val denominator = sqrt(leftEnergy * rightEnergy)
            val score = if (denominator > 0.0) correlation / denominator else 0.0
            if (score > bestScore) {
                bestLag = lag
                bestScore = score
            }
        }

        if (bestLag == 0 || bestScore < MIN_CONFIDENCE) return null

        val strongestOnset = onset.maxOrNull() ?: return null
        val firstStrongOnset = onset.indexOfFirst { it >= strongestOnset * 0.2 }
            .coerceAtLeast(0)
        val phaseWindowEnd = min(frameCount, firstStrongOnset + bestLag * 8)
        var bestPhase = 0
        var bestPhaseScore = Double.NEGATIVE_INFINITY
        for (phase in 0 until bestLag) {
            var score = 0.0
            var index = phase
            while (index < phaseWindowEnd) {
                score += onset[index]
                index += bestLag
            }
            if (score > bestPhaseScore) {
                bestPhase = phase
                bestPhaseScore = score
            }
        }

        return TempoEstimate(
            bpm = ENVELOPE_RATE_HZ * 60.0 / bestLag,
            beatOffsetMs = bestPhase * 1000L / ENVELOPE_RATE_HZ,
            confidence = bestScore
        )
    }
}
