package com.engfred.musicplayer.feature_automix.domain.analysis

import com.engfred.musicplayer.core.domain.model.AudioFile
import com.engfred.musicplayer.feature_automix.domain.model.TrackAudioAnalysis

interface TrackAnalyzer {
    suspend fun analyze(audioFile: AudioFile): TrackAudioAnalysis
}
