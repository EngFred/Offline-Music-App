package com.engfred.musicplayer.feature_automix.domain.planning

import com.engfred.musicplayer.feature_automix.domain.model.AutoMixSettings
import com.engfred.musicplayer.feature_automix.domain.model.TrackAudioAnalysis
import com.engfred.musicplayer.feature_automix.domain.model.TrackMixCues
import com.engfred.musicplayer.feature_automix.domain.model.TransitionPlan
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.roundToLong

object TransitionPlanner {
    private const val FALLBACK_OVERLAP_MS = 2_500L
    private const val MIN_OVERLAP_MS = 2_000L
    private const val MAX_OVERLAP_MS = 20_000L
    private const val TRANSITION_GUARD_MS = 500L
    private const val NORMALIZATION_TARGET_DB = -14.0
    private const val MAX_GAIN_DB = 6.0
    private const val MIN_GAIN_DB = -6.0

    fun plan(
        outgoing: TrackAudioAnalysis,
        incoming: TrackAudioAnalysis,
        outgoingCues: TrackMixCues?,
        incomingCues: TrackMixCues?,
        settings: AutoMixSettings
    ): TransitionPlan? {
        if (outgoing.durationMs < 8_000L || incoming.durationMs < 8_000L) return null

        val outgoingBpm = outgoing.tempoBpm?.takeIf { it > 0.0 }
        val incomingBpm = incoming.tempoBpm?.takeIf { it > 0.0 }
        val speed = if (outgoingBpm != null && incomingBpm != null) {
            matchingSpeed(
                outgoingBpm,
                incomingBpm,
                settings.maxTempoAdjustmentPercent.coerceIn(0, 10)
            )
        } else {
            null
        }
        val beatMatched = speed != null && outgoingBpm != null
        val beatPeriodMs = outgoingBpm
            ?.takeIf { beatMatched }
            ?.let { 60_000.0 / it }
        val requestedOverlapMs = beatPeriodMs
            ?.times(settings.transitionBeats.coerceIn(4, 64))
            ?.roundToLong()
            ?.coerceIn(MIN_OVERLAP_MS, MAX_OVERLAP_MS)
            ?: FALLBACK_OVERLAP_MS
        val maxOutgoingStartMs =
            (outgoing.durationMs - MIN_OVERLAP_MS - TRANSITION_GUARD_MS).coerceAtLeast(0L)
        val automaticStartMs =
            (outgoing.durationMs * settings.startAtPercent.coerceIn(50, 90) / 100.0)
                .roundToLong()
        val desiredOutgoingStartMs = outgoingCues?.mixOutMs
            ?.coerceIn(0L, outgoing.durationMs)
            ?: alignedOutgoingStart(outgoing, automaticStartMs, beatPeriodMs)
        val outgoingStartMs = desiredOutgoingStartMs.coerceAtMost(maxOutgoingStartMs)
        val incomingStartMs = incomingCues?.mixInMs
            ?.coerceIn(0L, incoming.durationMs)
            ?: alignedIncomingStart(incoming, incomingBpm.takeIf { beatMatched })

        val outgoingAvailableMs =
            outgoing.durationMs - outgoingStartMs - TRANSITION_GUARD_MS
        val incomingAvailableMs =
            ((incoming.durationMs - incomingStartMs - TRANSITION_GUARD_MS).coerceAtLeast(0L) /
                (speed ?: 1f)).toLong()
        val preferredOverlapMs = if (outgoingCues?.mixOutMs != null) {
            outgoingAvailableMs
        } else {
            requestedOverlapMs
        }
        val overlapDurationMs = minOf(
            outgoingAvailableMs,
            incomingAvailableMs,
            preferredOverlapMs,
            MAX_OVERLAP_MS
        )
        if (overlapDurationMs < MIN_OVERLAP_MS) return null

        return TransitionPlan(
            fromTrackId = outgoing.trackId,
            toTrackId = incoming.trackId,
            outgoingStartMs = outgoingStartMs,
            incomingStartMs = incomingStartMs,
            overlapDurationMs = overlapDurationMs,
            incomingPlaybackSpeed = speed ?: 1f,
            outgoingGain = loudnessGain(outgoing.loudnessDb, settings.normalizeLoudness),
            incomingGain = loudnessGain(incoming.loudnessDb, settings.normalizeLoudness),
            beatMatched = beatMatched
        )
    }

    private fun alignedOutgoingStart(
        outgoing: TrackAudioAnalysis,
        targetMs: Long,
        beatPeriodMs: Double?
    ): Long {
        val target = targetMs.coerceIn(0L, outgoing.durationMs)
        val periodMs = beatPeriodMs ?: return target

        val phaseMs = outgoing.outroBeatOffsetMs
            ?.plus(outgoing.outroWindowStartMs)
            ?.rem(periodMs.toLong().coerceAtLeast(1L))
            ?: outgoing.introBeatOffsetMs
                ?.rem(periodMs.toLong().coerceAtLeast(1L))
            ?: return target
        val beatIndex = ((target - phaseMs) / periodMs).roundToLong()
        return (phaseMs + beatIndex * periodMs).roundToLong()
            .coerceIn(0L, outgoing.durationMs)
    }

    private fun alignedIncomingStart(
        incoming: TrackAudioAnalysis,
        incomingBpm: Double?
    ): Long {
        val activeStartMs = incoming.introActiveStartMs.coerceIn(0L, incoming.durationMs)
        val beatOffsetMs = incoming.introBeatOffsetMs ?: return activeStartMs
        val bpm = incomingBpm ?: return activeStartMs
        if (bpm <= 0.0) return activeStartMs

        val periodMs = 60_000.0 / bpm
        val beatsToStart = ((activeStartMs - beatOffsetMs) / periodMs)
            .coerceAtLeast(0.0)
            .let { kotlin.math.ceil(it) }
        return (beatOffsetMs + beatsToStart * periodMs)
            .roundToLong()
            .coerceIn(activeStartMs, incoming.durationMs)
    }

    private fun matchingSpeed(
        outgoingBpm: Double,
        incomingBpm: Double,
        maxAdjustmentPercent: Int
    ): Float? {
        val maxAdjustment = maxAdjustmentPercent / 100.0
        val speed = outgoingBpm / incomingBpm
        if (abs(speed - 1.0) < 0.001) return 1f
        if (maxAdjustment <= 0.0) return null

        if (abs(speed - 1.0) > maxAdjustment) return null
        return speed.toFloat()
    }

    private fun loudnessGain(loudnessDb: Double?, enabled: Boolean): Float {
        if (!enabled || loudnessDb == null || !loudnessDb.isFinite()) return 1f
        val adjustmentDb = (NORMALIZATION_TARGET_DB - loudnessDb)
            .coerceIn(MIN_GAIN_DB, MAX_GAIN_DB)
        return 10.0.pow(adjustmentDb / 20.0).toFloat()
    }
}
