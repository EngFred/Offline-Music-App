package com.engfred.musicplayer.feature_automix.domain.repository

import com.engfred.musicplayer.feature_automix.domain.model.AutoMixSettings
import com.engfred.musicplayer.feature_automix.domain.model.TrackAudioAnalysis
import com.engfred.musicplayer.feature_automix.domain.model.TrackMixCues
import kotlinx.coroutines.flow.Flow

interface AutoMixRepository {
    fun observeSettings(): Flow<AutoMixSettings>
    suspend fun updateSettings(settings: AutoMixSettings)
    fun observeCues(trackId: Long): Flow<TrackMixCues>
    suspend fun setMixInCue(trackId: Long, positionMs: Long?)
    suspend fun setMixOutCue(trackId: Long, positionMs: Long?)
    suspend fun getCachedAnalysis(trackId: Long, fingerprint: String): TrackAudioAnalysis?
    suspend fun saveAnalysis(analysis: TrackAudioAnalysis)
}
