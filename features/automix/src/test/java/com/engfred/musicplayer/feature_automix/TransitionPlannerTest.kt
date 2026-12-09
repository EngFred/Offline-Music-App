package com.engfred.musicplayer.feature_automix

import com.engfred.musicplayer.feature_automix.domain.model.AutoMixSettings
import com.engfred.musicplayer.feature_automix.domain.model.TrackAudioAnalysis
import com.engfred.musicplayer.feature_automix.domain.model.TrackMixCues
import com.engfred.musicplayer.feature_automix.domain.planning.TransitionPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class TransitionPlannerTest {
    @Test
    fun alignsTransitionAndAdjustsTempoWhenTracksAreCompatible() {
        val plan = TransitionPlanner.plan(
            outgoing = analysis(id = 1L, bpm = 120.0),
            incoming = analysis(id = 2L, bpm = 124.0, introStartMs = 750L),
            outgoingCues = null,
            incomingCues = null,
            settings = AutoMixSettings(transitionBeats = 16, maxTempoAdjustmentPercent = 6)
        )

        assertTrue(plan?.beatMatched == true)
        assertEquals(120.0 / 124.0, plan?.incomingPlaybackSpeed?.toDouble() ?: 0.0, 0.01)
        assertEquals(1_234L, plan?.incomingStartMs)
        assertTrue(plan!!.overlapDurationMs in 2_000L..20_000L)
        assertTrue(
            plan.outgoingStartMs + plan.overlapDurationMs <=
                analysis(id = 1L, bpm = 120.0).durationMs - 500L
        )
    }

    @Test
    fun fallsBackToUnmatchedTempoWhenTracksAreTooFarApart() {
        val plan = TransitionPlanner.plan(
            outgoing = analysis(id = 1L, bpm = 90.0),
            incoming = analysis(id = 2L, bpm = 130.0),
            outgoingCues = null,
            incomingCues = null,
            settings = AutoMixSettings()
        )

        assertFalse(plan?.beatMatched ?: true)
        assertEquals(1f, plan?.incomingPlaybackSpeed)
        assertEquals(2_500L, plan?.overlapDurationMs)
    }

    @Test
    fun skipsTransitionWhenIncomingCueLeavesTooLittlePlayableAudio() {
        val plan = TransitionPlanner.plan(
            outgoing = analysis(id = 1L, bpm = null),
            incoming = analysis(id = 2L, bpm = null),
            outgoingCues = null,
            incomingCues = TrackMixCues(2L, mixInMs = 178_000L),
            settings = AutoMixSettings()
        )

        assertEquals(null, plan)
    }

    @Test
    fun limitsLoudnessNormalizationToSixDecibelsInEitherDirection() {
        val plan = TransitionPlanner.plan(
            outgoing = analysis(id = 1L, bpm = null, loudnessDb = -40.0),
            incoming = analysis(id = 2L, bpm = null, loudnessDb = -5.0),
            outgoingCues = null,
            incomingCues = null,
            settings = AutoMixSettings(normalizeLoudness = true)
        )

        assertEquals(10.0.pow(6.0 / 20.0).toFloat(), plan?.outgoingGain ?: 0f, 0.001f)
        assertEquals(10.0.pow(-6.0 / 20.0).toFloat(), plan?.incomingGain ?: 0f, 0.001f)
    }

    @Test
    fun disablesLoudnessAdjustmentWhenTheSettingIsOff() {
        val plan = TransitionPlanner.plan(
            outgoing = analysis(id = 1L, bpm = null, loudnessDb = -40.0),
            incoming = analysis(id = 2L, bpm = null, loudnessDb = -5.0),
            outgoingCues = null,
            incomingCues = null,
            settings = AutoMixSettings(normalizeLoudness = false)
        )

        assertEquals(1f, plan?.outgoingGain)
        assertEquals(1f, plan?.incomingGain)
    }

    @Test
    fun declinesTracksTooShortForAUsefulOverlap() {
        val plan = TransitionPlanner.plan(
            outgoing = analysis(id = 1L, bpm = null).copy(durationMs = 7_999L),
            incoming = analysis(id = 2L, bpm = null),
            outgoingCues = null,
            incomingCues = null,
            settings = AutoMixSettings()
        )

        assertEquals(null, plan)
    }

    @Test
    fun userCuesOverrideAutomaticCueSelection() {
        val plan = TransitionPlanner.plan(
            outgoing = analysis(id = 1L, bpm = null),
            incoming = analysis(id = 2L, bpm = null),
            outgoingCues = TrackMixCues(1L, mixOutMs = 170_000L),
            incomingCues = TrackMixCues(2L, mixInMs = 12_000L),
            settings = AutoMixSettings()
        )

        assertEquals(170_000L, plan?.outgoingStartMs)
        assertEquals(12_000L, plan?.incomingStartMs)
    }

    @Test
    fun startsAtTheSelectedPercentageOfEachOutgoingTrack() {
        listOf(50, 70, 80, 90).forEach { percent ->
            val plan = TransitionPlanner.plan(
                outgoing = analysis(id = 1L, bpm = null),
                incoming = analysis(id = 2L, bpm = null),
                outgoingCues = null,
                incomingCues = null,
                settings = AutoMixSettings(startAtPercent = percent)
            )

            assertEquals(percent.toLong(), plan?.outgoingStartMs?.times(100)?.div(180_000L))
        }
    }

    private fun analysis(
        id: Long,
        bpm: Double?,
        introStartMs: Long = 0L,
        loudnessDb: Double? = -18.0
    ) = TrackAudioAnalysis(
        trackId = id,
        durationMs = 180_000L,
        tempoBpm = bpm,
        introBeatOffsetMs = 1_234L,
        outroBeatOffsetMs = 0L,
        outroWindowStartMs = 150_000L,
        introActiveStartMs = introStartMs,
        loudnessDb = loudnessDb,
        sourceFingerprint = "$id"
    )
}
