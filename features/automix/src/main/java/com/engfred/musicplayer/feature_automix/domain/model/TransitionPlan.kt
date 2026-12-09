package com.engfred.musicplayer.feature_automix.domain.model

data class TransitionPlan(
    val fromTrackId: Long,
    val toTrackId: Long,
    val outgoingStartMs: Long,
    val incomingStartMs: Long,
    val overlapDurationMs: Long,
    val incomingPlaybackSpeed: Float,
    val outgoingGain: Float,
    val incomingGain: Float,
    val beatMatched: Boolean
)
