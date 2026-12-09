package com.engfred.musicplayer.feature_automix.domain.model

data class TrackAudioAnalysis(
    val trackId: Long,
    val durationMs: Long,
    val tempoBpm: Double?,
    val introBeatOffsetMs: Long?,
    val outroBeatOffsetMs: Long?,
    val outroWindowStartMs: Long,
    val introActiveStartMs: Long,
    val loudnessDb: Double?,
    val sourceFingerprint: String
)

data class TrackMixCues(
    val trackId: Long,
    val mixInMs: Long? = null,
    val mixOutMs: Long? = null
)
