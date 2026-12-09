package com.engfred.musicplayer.feature_automix

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.engfred.musicplayer.feature_automix.data.local.AutoMixAnalysisDao
import com.engfred.musicplayer.feature_automix.data.local.AutoMixAnalysisEntity
import com.engfred.musicplayer.feature_automix.data.repository.AutoMixRepositoryImpl
import com.engfred.musicplayer.feature_automix.domain.model.AutoMixSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class AutoMixRepositoryImplTest {
    @Test
    fun persistsAndBoundsTheChosenTransitionStartPercentage() = runBlocking {
        val dataStoreFile = File.createTempFile("automix-test", ".preferences_pb")
        dataStoreFile.delete()
        val dataStoreScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        try {
            val dataStore = PreferenceDataStoreFactory.create(
                scope = dataStoreScope,
                produceFile = { dataStoreFile }
            )
            val repository = AutoMixRepositoryImpl(dataStore, EmptyAnalysisDao)

            repository.updateSettings(AutoMixSettings(startAtPercent = 70))
            assertEquals(70, repository.observeSettings().first().startAtPercent)

            repository.updateSettings(AutoMixSettings(startAtPercent = 95))
            assertEquals(90, repository.observeSettings().first().startAtPercent)
        } finally {
            dataStoreScope.cancel()
            dataStoreFile.delete()
        }
    }

    private object EmptyAnalysisDao : AutoMixAnalysisDao {
        override suspend fun get(trackId: Long): AutoMixAnalysisEntity? = null

        override suspend fun upsert(analysis: AutoMixAnalysisEntity) = Unit
    }
}
