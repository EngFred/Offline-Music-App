package com.engfred.musicplayer.feature_automix.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface AutoMixAnalysisDao {
    @Query("SELECT * FROM automix_track_analysis WHERE trackId = :trackId")
    suspend fun get(trackId: Long): AutoMixAnalysisEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(analysis: AutoMixAnalysisEntity)
}
