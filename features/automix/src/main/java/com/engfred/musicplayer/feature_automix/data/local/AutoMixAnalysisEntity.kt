package com.engfred.musicplayer.feature_automix.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.engfred.musicplayer.feature_automix.domain.model.TrackAudioAnalysis

@Entity(tableName = "automix_track_analysis")
data class AutoMixAnalysisEntity(
    @PrimaryKey val trackId: Long,
    val durationMs: Long,
    val tempoBpm: Double?,
    val introBeatOffsetMs: Long?,
    val outroBeatOffsetMs: Long?,
    val outroWindowStartMs: Long,
    val introActiveStartMs: Long,
    val loudnessDb: Double?,
    val sourceFingerprint: String
) {
    fun toDomain() = TrackAudioAnalysis(
        trackId = trackId,
        durationMs = durationMs,
        tempoBpm = tempoBpm,
        introBeatOffsetMs = introBeatOffsetMs,
        outroBeatOffsetMs = outroBeatOffsetMs,
        outroWindowStartMs = outroWindowStartMs,
        introActiveStartMs = introActiveStartMs,
        loudnessDb = loudnessDb,
        sourceFingerprint = sourceFingerprint
    )

    companion object {
        fun fromDomain(analysis: TrackAudioAnalysis) = AutoMixAnalysisEntity(
            trackId = analysis.trackId,
            durationMs = analysis.durationMs,
            tempoBpm = analysis.tempoBpm,
            introBeatOffsetMs = analysis.introBeatOffsetMs,
            outroBeatOffsetMs = analysis.outroBeatOffsetMs,
            outroWindowStartMs = analysis.outroWindowStartMs,
            introActiveStartMs = analysis.introActiveStartMs,
            loudnessDb = analysis.loudnessDb,
            sourceFingerprint = analysis.sourceFingerprint
        )
    }
}
