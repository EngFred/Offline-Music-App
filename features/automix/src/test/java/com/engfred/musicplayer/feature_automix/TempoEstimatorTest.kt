package com.engfred.musicplayer.feature_automix

import com.engfred.musicplayer.feature_automix.domain.planning.TempoEstimator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TempoEstimatorTest {
    @Test
    fun estimatesBeatPeriodAndPhaseFromPercussivePulses() {
        val samples = FloatArray(20_000)
        for (pulseStart in 0 until samples.size step 500) {
            for (sample in pulseStart until minOf(pulseStart + 80, samples.size)) {
                samples[sample] = 0.8f
            }
        }

        val result = TempoEstimator.estimate(samples, sampleRateHz = 1_000)

        assertEquals(120.0, result?.bpm ?: 0.0, 2.5)
        assertEquals(0L, result?.beatOffsetMs)
    }

    @Test
    fun estimatesSlowerTempoAndNonZeroBeatPhase() {
        val sampleRateHz = 1_000
        val samples = FloatArray(sampleRateHz * 20)
        val pulsePeriodSamples = 667
        val firstPulseSample = 230
        for (pulseStart in firstPulseSample until samples.size step pulsePeriodSamples) {
            for (sample in pulseStart until minOf(pulseStart + 60, samples.size)) {
                samples[sample] = 0.8f
            }
        }

        val result = TempoEstimator.estimate(samples, sampleRateHz)

        assertEquals(90.0, result?.bpm ?: 0.0, 2.0)
        assertTrue(
            kotlin.math.abs((result?.beatOffsetMs ?: -1L) - firstPulseSample) <= 10L
        )
        assertTrue((result?.confidence ?: 0.0) >= 0.12)
    }

    @Test
    fun returnsNoEstimateForSilenceOrTooShortAudio() {
        assertNull(TempoEstimator.estimate(FloatArray(10_000), sampleRateHz = 1_000))
        assertNull(TempoEstimator.estimate(FloatArray(100), sampleRateHz = 1_000))
        assertNull(TempoEstimator.estimate(FloatArray(10_000), sampleRateHz = 0))
    }

    @Test
    fun returnsNoEstimateForSteadyNonPercussiveAudio() {
        assertNull(TempoEstimator.estimate(FloatArray(20_000) { 0.1f }, sampleRateHz = 1_000))
    }
}
