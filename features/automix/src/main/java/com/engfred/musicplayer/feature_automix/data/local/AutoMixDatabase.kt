package com.engfred.musicplayer.feature_automix.data.local

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(entities = [AutoMixAnalysisEntity::class], version = 1, exportSchema = false)
abstract class AutoMixDatabase : RoomDatabase() {
    abstract fun analysisDao(): AutoMixAnalysisDao
}
