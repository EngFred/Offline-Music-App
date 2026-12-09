package com.engfred.musicplayer.feature_automix.data.playback

import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.ExoPlayer
import com.engfred.musicplayer.feature_automix.domain.model.TransitionPlan

internal class CrossfadeMixer(
    private var foreground: ExoPlayer,
    private var incoming: ExoPlayer
) {
    private enum class Stage { IDLE, FADING }

    private var stage = Stage.IDLE
    private var plan: TransitionPlan? = null
    private var fadeStartPositionMs: Long = 0L
    private var baseVolume: Float = 1f

    val isActive: Boolean
        get() = stage != Stage.IDLE

    fun start(plan: TransitionPlan) {
        check(stage == Stage.IDLE)
        this.plan = plan
        fadeStartPositionMs = foreground.currentPosition
        incoming.playbackParameters = PlaybackParameters(plan.incomingPlaybackSpeed)
        incoming.volume = 0f
        incoming.play()
        stage = Stage.FADING
    }

    fun update(): Boolean {
        val activePlan = plan ?: return false
        return when (stage) {
            Stage.IDLE -> false
            Stage.FADING -> updateFade(activePlan)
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

    fun swapPlayers() {
        check(stage == Stage.IDLE)
        val previousForeground = foreground
        foreground = incoming
        incoming = previousForeground
    }

    fun restoreUnmixedPlayback() {
        abort()
        foreground.volume = 1f
        foreground.playbackParameters = PlaybackParameters.DEFAULT
    }

    private fun updateFade(activePlan: TransitionPlan): Boolean {
        val elapsedMs = (foreground.currentPosition - fadeStartPositionMs).coerceAtLeast(0L)
        val progress = (elapsedMs.toFloat() / activePlan.overlapDurationMs).coerceIn(0f, 1f)
        val gains = equalPowerCrossfadeGains(progress)
        foreground.volume = baseVolume * activePlan.outgoingGain * gains.outgoing
        incoming.volume = baseVolume * activePlan.incomingGain * gains.incoming
        if (progress >= 1f) {
            foreground.volume = 0f
            incoming.volume = baseVolume * activePlan.incomingGain
            clearState()
            return true
        }
        return false
    }

    private fun clearState() {
        stage = Stage.IDLE
        plan = null
        fadeStartPositionMs = 0L
    }
}
