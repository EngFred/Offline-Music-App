package com.engfred.musicplayer.feature_automix.data.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.engfred.musicplayer.feature_automix.domain.model.TransitionPlan
import kotlin.math.abs

internal class CrossfadeMixer(
    private val foreground: ExoPlayer,
    private val incoming: ExoPlayer
) {
    private enum class Stage { IDLE, FADING, WAITING_FOR_FOREGROUND, HANDOFF }

    private var stage = Stage.IDLE
    private var plan: TransitionPlan? = null
    private var targetIndex: Int = C.INDEX_UNSET
    private var fadeStartPositionMs: Long = 0L
    private var handoffStartedAtMs: Long = 0L
    private var handoffPositionMs: Long = 0L
    private var baseVolume: Float = 1f

    val isActive: Boolean
        get() = stage != Stage.IDLE

    val isHandoff: Boolean
        get() = stage == Stage.WAITING_FOR_FOREGROUND || stage == Stage.HANDOFF

    fun start(plan: TransitionPlan, targetIndex: Int) {
        check(stage == Stage.IDLE)
        this.plan = plan
        this.targetIndex = targetIndex
        fadeStartPositionMs = foreground.currentPosition
        handoffPositionMs = plan.incomingStartMs
        incoming.seekTo(plan.incomingStartMs)
        incoming.playbackParameters = PlaybackParameters(plan.incomingPlaybackSpeed)
        incoming.volume = 0f
        incoming.play()
        stage = Stage.FADING
    }

    fun update() {
        val activePlan = plan ?: return
        when (stage) {
            Stage.IDLE -> Unit
            Stage.FADING -> updateFade(activePlan)
            Stage.WAITING_FOR_FOREGROUND -> updateWaitForForeground(activePlan)
            Stage.HANDOFF -> updateHandoff(activePlan)
        }
    }

    fun abort() {
        if (stage == Stage.IDLE) return
        incoming.pause()
        incoming.stop()
        incoming.clearMediaItems()
        incoming.volume = 0f
        incoming.playbackParameters = PlaybackParameters.DEFAULT
        val currentTrackId = foreground.currentMediaItem?.mediaId?.toLongOrNull()
        val restoreGain = when (currentTrackId) {
            plan?.toTrackId -> plan?.incomingGain
            plan?.fromTrackId -> plan?.outgoingGain
            else -> null
        } ?: 1f
        foreground.volume = baseVolume * restoreGain
        clearState()
    }

    fun restoreUnmixedPlayback() {
        abort()
        foreground.volume = 1f
        foreground.playbackParameters = PlaybackParameters.DEFAULT
    }

    private fun updateFade(activePlan: TransitionPlan) {
        updateHandoffPosition(activePlan)
        val elapsedMs = (foreground.currentPosition - fadeStartPositionMs).coerceAtLeast(0L)
        val progress = (elapsedMs.toFloat() / activePlan.overlapDurationMs).coerceIn(0f, 1f)
        val gains = equalPowerCrossfadeGains(progress)
        foreground.volume = baseVolume * activePlan.outgoingGain * gains.outgoing
        incoming.volume = baseVolume * activePlan.incomingGain * gains.incoming
        if (progress >= 1f) {
            foreground.volume = 0f
            foreground.playbackParameters = PlaybackParameters(activePlan.incomingPlaybackSpeed)
            foreground.seekTo(targetIndex, handoffPositionMs)
            foreground.play()
            stage = Stage.WAITING_FOR_FOREGROUND
        }
    }

    private fun updateWaitForForeground(activePlan: TransitionPlan) {
        updateHandoffPosition(activePlan)
        if (
            foreground.currentMediaItemIndex == targetIndex &&
            foreground.playbackState == Player.STATE_READY &&
            foreground.isPlaying
        ) {
            if (
                foreground.currentPosition == C.TIME_UNSET ||
                abs(foreground.currentPosition - handoffPositionMs) > HANDOFF_POSITION_TOLERANCE_MS
            ) {
                foreground.seekTo(targetIndex, handoffPositionMs)
                foreground.play()
                return
            }
            handoffStartedAtMs = SystemClock.elapsedRealtime()
            stage = Stage.HANDOFF
            updateHandoff(activePlan)
        }
    }

    private fun updateHandoffPosition(activePlan: TransitionPlan) {
        handoffPositionMs = latestHandoffPositionMs(
            lastKnownPositionMs = handoffPositionMs,
            incomingPositionMs = incoming.currentPosition,
            incomingStartMs = activePlan.incomingStartMs
        )
    }

    private fun updateHandoff(activePlan: TransitionPlan) {
        val elapsedMs = SystemClock.elapsedRealtime() - handoffStartedAtMs
        val progress = (elapsedMs.toFloat() / HANDOFF_DURATION_MS).coerceIn(0f, 1f)
        val gains = equalPowerCrossfadeGains(progress)
        foreground.volume = baseVolume * activePlan.incomingGain * gains.incoming
        incoming.volume = baseVolume * activePlan.incomingGain * gains.outgoing
        if (progress >= 1f) {
            incoming.pause()
            incoming.stop()
            incoming.clearMediaItems()
            incoming.volume = 0f
            incoming.playbackParameters = PlaybackParameters.DEFAULT
            foreground.volume = baseVolume * activePlan.incomingGain
            clearState()
        }
    }

    private fun clearState() {
        stage = Stage.IDLE
        plan = null
        targetIndex = C.INDEX_UNSET
        fadeStartPositionMs = 0L
        handoffStartedAtMs = 0L
        handoffPositionMs = 0L
    }

    private companion object {
        const val HANDOFF_DURATION_MS = 300L
        const val HANDOFF_POSITION_TOLERANCE_MS = 100L
    }
}
