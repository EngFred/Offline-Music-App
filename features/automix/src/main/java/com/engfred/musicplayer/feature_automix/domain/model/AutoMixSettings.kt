package com.engfred.musicplayer.feature_automix.domain.model

data class AutoMixSettings(
    val enabled: Boolean = false,
    val startAtPercent: Int = 80,
    val transitionBeats: Int = 16,
    val maxTempoAdjustmentPercent: Int = 6,
    val normalizeLoudness: Boolean = true
)
