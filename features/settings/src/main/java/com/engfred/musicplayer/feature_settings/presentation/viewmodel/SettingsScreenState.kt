package com.engfred.musicplayer.feature_settings.presentation.viewmodel

import com.engfred.musicplayer.core.domain.model.AudioFileTypeFilter
import com.engfred.musicplayer.core.domain.model.AudioPreset
import com.engfred.musicplayer.core.domain.model.PlayerLayout
import com.engfred.musicplayer.core.domain.model.PlaylistLayoutType
import com.engfred.musicplayer.core.domain.model.UpdateInfo
import com.engfred.musicplayer.core.domain.model.WidgetBackgroundMode
import com.engfred.musicplayer.core.ui.theme.AppThemeType
import com.engfred.musicplayer.feature_automix.domain.model.AutoMixSettings
import com.engfred.musicplayer.feature_automix.domain.model.TrackMixCues

data class SettingsScreenState(
    val selectedTheme: AppThemeType = AppThemeType.NEON_DARK,
    val selectedPlayerLayout: PlayerLayout = PlayerLayout.ETHEREAL_FLOW,
    val playlistLayoutType: PlaylistLayoutType = PlaylistLayoutType.LIST,
    val audioPreset: AudioPreset = AudioPreset.NONE,
    val widgetBackgroundMode: WidgetBackgroundMode = WidgetBackgroundMode.STATIC,
    val audioFileTypeFilter: AudioFileTypeFilter = AudioFileTypeFilter.ALL,
    val autoMixSettings: AutoMixSettings = AutoMixSettings(),
    val currentTrackId: Long? = null,
    val currentTrackTitle: String? = null,
    val currentPlaybackPositionMs: Long = 0L,
    val currentTrackCues: TrackMixCues? = null,
    val isLoading: Boolean = false,
    val error: String? = null,
    val updateInfo: UpdateInfo? = null,
)