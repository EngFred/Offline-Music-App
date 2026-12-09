package com.engfred.musicplayer.feature_automix.data.playback

import android.util.Log
import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.engfred.musicplayer.core.domain.model.AudioFile
import com.engfred.musicplayer.core.mapper.AudioFileMapper
import com.engfred.musicplayer.feature_automix.domain.analysis.TrackAnalyzer
import com.engfred.musicplayer.feature_automix.domain.model.AutoMixSettings
import com.engfred.musicplayer.feature_automix.domain.model.TrackAudioAnalysis
import com.engfred.musicplayer.feature_automix.domain.planning.TransitionPlanner
import com.engfred.musicplayer.feature_automix.domain.repository.AutoMixRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "AutoMixCoordinator"

class AutoMixPlaybackCoordinator(
    foreground: ExoPlayer,
    incoming: ExoPlayer,
    private val repository: AutoMixRepository,
    private val analyzer: TrackAnalyzer,
    private val audioFileMapper: AudioFileMapper,
    private val scope: CoroutineScope,
    private val onPlayerPromoted: (activePlayer: ExoPlayer, previousPlayer: ExoPlayer) -> Unit
) {
    private var foreground = foreground
    private var incoming = incoming
    private val mixer = CrossfadeMixer(foreground, incoming)
    private var settings = AutoMixSettings()
    private var settingsJob: Job? = null
    private var planningJob: Job? = null
    private var routeKey: Pair<Long, Long>? = null
    private var transitionPlan: com.engfred.musicplayer.feature_automix.domain.model.TransitionPlan? = null
    private var preparedTargetId: Long? = null

    init {
        settingsJob = scope.launch {
            repository.observeSettings().collect { updatedSettings ->
                val changed = settings != updatedSettings
                settings = updatedSettings
                if (!settings.enabled) {
                    resetRoute()
                    mixer.restoreUnmixedPlayback()
                } else if (changed && !mixer.isActive) {
                    resetRoute()
                }
            }
        }
    }

    fun update(queue: List<AudioFile>, isLocalAudio: Boolean) {
        if (!isLocalAudio || !settings.enabled) {
            if (mixer.isActive) resetRoute()
            return
        }
        if (!foreground.isPlaying) {
            if (foreground.playWhenReady) {
                if (mixer.isActive) updateMixer()
            } else if (mixer.isActive) {
                resetRoute()
            }
            return
        }
        if (mixer.isActive) {
            updateMixer()
            return
        }
        if (foreground.repeatMode == Player.REPEAT_MODE_ONE) {
            resetRoute()
            return
        }

        val nextIndex = foreground.nextMediaItemIndex
        if (nextIndex == C.INDEX_UNSET) {
            resetRoute()
            return
        }
        val current = queue.firstOrNull {
            it.id.toString() == foreground.currentMediaItem?.mediaId
        } ?: return
        val nextMediaItem = foreground.getMediaItemAt(nextIndex)
        val next = queue.firstOrNull { it.id.toString() == nextMediaItem.mediaId }
            ?: audioFileMapper.mapMediaItemToAudioFile(nextMediaItem)
            ?: return
        if (next.id == current.id) {
            resetRoute()
            return
        }
        val nextRouteKey = current.id to next.id
        if (routeKey != nextRouteKey) {
            prepareTransition(current, next, nextIndex, nextRouteKey)
            return
        }

        val plan = transitionPlan ?: return
        if (
            preparedTargetId == next.id &&
            incoming.playbackState == Player.STATE_READY &&
            foreground.currentPosition >= plan.outgoingStartMs
        ) {
            mixer.start(plan)
        }
    }

    fun onExternalTransition() {
        if (mixer.isActive) {
            mixer.restoreUnmixedPlayback()
        }
        resetRoute()
    }

    fun onSeek() {
        resetRoute()
    }

    fun onPlaybackPaused() {
        resetRoute()
    }

    fun release() {
        resetRoute()
        settingsJob?.cancel()
        settingsJob = null
    }

    private fun updateMixer() {
        if (!mixer.update()) return
        val previousForeground = foreground
        foreground = incoming
        incoming = previousForeground
        mixer.swapPlayers()
        resetRoute()
        onPlayerPromoted(foreground, incoming)
    }

    private fun prepareTransition(
        outgoing: AudioFile,
        incomingTrack: AudioFile,
        nextIndex: Int,
        nextRouteKey: Pair<Long, Long>
    ) {
        resetRoute()
        routeKey = nextRouteKey
        planningJob = scope.launch {
            try {
                val currentProfile = loadAnalysis(outgoing)
                val incomingProfile = loadAnalysis(incomingTrack)
                val effectiveOutgoingProfile = currentProfile.copy(
                    tempoBpm = currentProfile.tempoBpm?.times(
                        withContext(Dispatchers.Main.immediate) {
                            foreground.playbackParameters.speed
                        }
                    )
                )
                combine(
                    repository.observeCues(outgoing.id),
                    repository.observeCues(incomingTrack.id)
                ) { outgoingCues, incomingCues -> outgoingCues to incomingCues }
                    .collectLatest { (outgoingCues, incomingCues) ->
                        val currentSettings = withContext(Dispatchers.Main.immediate) { settings }
                        val plan = withContext(Dispatchers.Default) {
                            TransitionPlanner.plan(
                                outgoing = effectiveOutgoingProfile,
                                incoming = incomingProfile,
                                outgoingCues = outgoingCues,
                                incomingCues = incomingCues,
                                settings = currentSettings
                            )
                        }

                        withContext(Dispatchers.Main.immediate) {
                            if (routeKey != nextRouteKey || mixer.isActive) return@withContext
                            transitionPlan = plan
                            preparedTargetId = null
                            incoming.pause()
                            incoming.stop()
                            incoming.clearMediaItems()
                            if (plan != null) {
                                val mediaItems = (0 until foreground.mediaItemCount)
                                    .map(foreground::getMediaItemAt)
                                if (
                                    nextIndex !in mediaItems.indices ||
                                    mediaItems[nextIndex].mediaId != incomingTrack.id.toString()
                                ) {
                                    Log.w(TAG, "Incoming queue changed while preparing AutoMix transition.")
                                    resetRoute()
                                    return@withContext
                                }
                                incoming.setMediaItems(mediaItems, nextIndex, plan.incomingStartMs)
                                incoming.repeatMode = foreground.repeatMode
                                incoming.setShuffleOrder(foreground.shuffleOrder)
                                incoming.shuffleModeEnabled = foreground.shuffleModeEnabled
                                incoming.playbackParameters = PlaybackParameters(plan.incomingPlaybackSpeed)
                                incoming.volume = 0f
                                incoming.prepare()
                                preparedTargetId = incomingTrack.id
                            }
                        }
                    }
            } catch (error: Exception) {
                Log.e(TAG, "Offline analysis/preload failed; keeping normal player transition.", error)
            }
        }
    }

    private suspend fun loadAnalysis(audioFile: AudioFile): TrackAudioAnalysis {
        val fingerprint = listOf(
            audioFile.duration,
            audioFile.size ?: -1L,
            audioFile.dateAdded
        ).joinToString(":")
        repository.getCachedAnalysis(audioFile.id, fingerprint)?.let { return it }
        val analysis = analyzer.analyze(audioFile)
        repository.saveAnalysis(analysis)
        return analysis
    }

    private fun resetRoute() {
        planningJob?.cancel()
        planningJob = null
        mixer.abort()
        routeKey = null
        transitionPlan = null
        preparedTargetId = null
    }
}
