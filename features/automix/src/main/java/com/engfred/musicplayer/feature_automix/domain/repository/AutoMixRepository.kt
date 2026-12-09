package com.engfred.musicplayer.feature_automix.domain.repository

import com.engfred.musicplayer.feature_automix.domain.model.AutoMixSettings
import com.engfred.musicplayer.feature_automix.domain.model.TrackAudioAnalysis
import kotlinx.coroutines.flow.Flow

interface AutoMixRepository {
    fun observeSettings(): Flow<AutoMixSettings>
    suspend fun updateSettings(settings: AutoMixSettings)
    suspend fun getCachedAnalysis(trackId: Long, fingerprint: String): TrackAudioAnalysis?
    suspend fun saveAnalysis(analysis: TrackAudioAnalysis)
}
