package com.engfred.musicplayer.feature_automix.data.repository

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.engfred.musicplayer.feature_automix.data.local.AutoMixAnalysisDao
import com.engfred.musicplayer.feature_automix.data.local.AutoMixAnalysisEntity
import com.engfred.musicplayer.feature_automix.di.AutoMixPreferences
import com.engfred.musicplayer.feature_automix.domain.model.AutoMixSettings
import com.engfred.musicplayer.feature_automix.domain.model.TrackAudioAnalysis
import com.engfred.musicplayer.feature_automix.domain.model.TrackMixCues
import com.engfred.musicplayer.feature_automix.domain.repository.AutoMixRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AutoMixRepositoryImpl @Inject constructor(
    @AutoMixPreferences private val dataStore: DataStore<Preferences>,
    private val analysisDao: AutoMixAnalysisDao
) : AutoMixRepository {
    override fun observeSettings(): Flow<AutoMixSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            AutoMixSettings(
                enabled = preferences[ENABLED] ?: false,
                startAtPercent = preferences[START_AT_PERCENT] ?: 80,
                transitionBeats = preferences[TRANSITION_BEATS] ?: 16,
                maxTempoAdjustmentPercent = preferences[MAX_TEMPO_ADJUSTMENT] ?: 6,
                normalizeLoudness = preferences[NORMALIZE_LOUDNESS] ?: true
            )
        }

    override suspend fun updateSettings(settings: AutoMixSettings) {
        dataStore.edit { preferences ->
            preferences[ENABLED] = settings.enabled
            preferences[START_AT_PERCENT] = settings.startAtPercent.coerceIn(50, 90)
            preferences[TRANSITION_BEATS] = settings.transitionBeats.coerceIn(4, 64)
            preferences[MAX_TEMPO_ADJUSTMENT] = settings.maxTempoAdjustmentPercent.coerceIn(0, 10)
            preferences[NORMALIZE_LOUDNESS] = settings.normalizeLoudness
        }
    }

    override fun observeCues(trackId: Long): Flow<TrackMixCues> = dataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { preferences ->
            TrackMixCues(
                trackId = trackId,
                mixInMs = preferences[cueInKey(trackId)],
                mixOutMs = preferences[cueOutKey(trackId)]
            )
        }

    override suspend fun setMixInCue(trackId: Long, positionMs: Long?) {
        dataStore.edit { preferences ->
            val key = cueInKey(trackId)
            if (positionMs == null) preferences.remove(key) else preferences[key] = positionMs.coerceAtLeast(0L)
        }
    }

    override suspend fun setMixOutCue(trackId: Long, positionMs: Long?) {
        dataStore.edit { preferences ->
            val key = cueOutKey(trackId)
            if (positionMs == null) preferences.remove(key) else preferences[key] = positionMs.coerceAtLeast(0L)
        }
    }

    override suspend fun getCachedAnalysis(
        trackId: Long,
        fingerprint: String
    ): TrackAudioAnalysis? = withContext(Dispatchers.IO) {
        analysisDao.get(trackId)
            ?.takeIf { it.sourceFingerprint == fingerprint }
            ?.toDomain()
    }

    override suspend fun saveAnalysis(analysis: TrackAudioAnalysis) {
        withContext(Dispatchers.IO) {
            analysisDao.upsert(AutoMixAnalysisEntity.fromDomain(analysis))
        }
    }

    private fun cueInKey(trackId: Long) = longPreferencesKey("cue_in_$trackId")
    private fun cueOutKey(trackId: Long) = longPreferencesKey("cue_out_$trackId")

    private companion object {
        val ENABLED = booleanPreferencesKey("enabled")
        val START_AT_PERCENT = intPreferencesKey("start_at_percent")
        val TRANSITION_BEATS = intPreferencesKey("transition_beats")
        val MAX_TEMPO_ADJUSTMENT = intPreferencesKey("max_tempo_adjustment")
        val NORMALIZE_LOUDNESS = booleanPreferencesKey("normalize_loudness")
    }
}
