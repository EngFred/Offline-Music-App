package com.engfred.musicplayer.feature_automix.data.analysis

data class DecodedAudioWindow(
    val samples: FloatArray,
    val sampleRateHz: Int,
    val startMs: Long
)
