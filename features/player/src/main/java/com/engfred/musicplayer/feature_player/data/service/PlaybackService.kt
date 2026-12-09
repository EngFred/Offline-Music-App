package com.engfred.musicplayer.feature_player.data.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.engfred.musicplayer.core.data.SharedAudioDataSource
import com.engfred.musicplayer.core.domain.ActivePlayerRegistry
import com.engfred.musicplayer.core.domain.model.AudioPreset
import com.engfred.musicplayer.core.domain.model.LastPlaybackState
import com.engfred.musicplayer.core.domain.model.WidgetBackgroundMode
import com.engfred.musicplayer.core.domain.model.WidgetDisplayInfo
import com.engfred.musicplayer.core.domain.repository.LibraryRepository
import com.engfred.musicplayer.core.domain.repository.PlaybackController
import com.engfred.musicplayer.core.domain.repository.RepeatMode
import com.engfred.musicplayer.core.domain.repository.SettingsRepository
import com.engfred.musicplayer.core.mapper.AudioFileMapper
import com.engfred.musicplayer.core.util.sortAudioFiles
import com.engfred.musicplayer.core.data.audio.eq.BandEqAudioProcessor
import com.engfred.musicplayer.core.domain.repository.ShuffleMode
import com.engfred.musicplayer.feature_automix.data.playback.AutoMixPlaybackCoordinator
import com.engfred.musicplayer.feature_automix.domain.analysis.TrackAnalyzer
import com.engfred.musicplayer.feature_automix.domain.repository.AutoMixRepository
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import javax.inject.Inject

private const val TAG = "PlaybackService"
private const val MUSIC_NOTIFICATION_CHANNEL_ID = "music_player_channel"
private const val MUSIC_NOTIFICATION_ID = 1001
private const val UNKNOWN_ARTIST = "Unknown Artist"
private const val PERIODIC_SAVE_INTERVAL_MS = 5000L
private const val AUTO_MIX_UPDATE_INTERVAL_MS = 50L
private const val EXTRA_OPEN_AUDIO_PLAYER = "com.engfred.musicplayer.extra.OPEN_AUDIO_PLAYER"
private const val EXTRA_OPEN_VIDEO_CAST = "com.engfred.musicplayer.extra.OPEN_VIDEO_CAST"

@UnstableApi
@AndroidEntryPoint
class PlaybackService : MediaSessionService() {

    @Inject
    lateinit var musicNotificationProvider: MusicNotificationProvider

    @Inject
    lateinit var playbackController: PlaybackController

    @Inject
    lateinit var libRepo: LibraryRepository

    @Inject
    lateinit var sharedAudioDataSource: SharedAudioDataSource

    @Inject
    lateinit var settingsRepository: SettingsRepository

    @Inject
    lateinit var activePlayerRegistry: ActivePlayerRegistry

    @Inject
    lateinit var eqProcessor: BandEqAudioProcessor

    @Inject
    lateinit var autoMixRepository: AutoMixRepository

    @Inject
    lateinit var trackAnalyzer: TrackAnalyzer

    @Inject
    lateinit var audioFileMapper: AudioFileMapper

    @Inject
    lateinit var castSessionManager: com.engfred.musicplayer.feature_player.data.cast.CastSessionManager

    @Inject
    lateinit var castPlaybackBridge: com.engfred.musicplayer.feature_player.data.cast.CastPlaybackBridge

    private lateinit var exoPlayer: ExoPlayer
    private lateinit var incomingPlayer: ExoPlayer
    private lateinit var autoMixEqProcessor: BandEqAudioProcessor
    private lateinit var playerAudioAttributes: androidx.media3.common.AudioAttributes
    private var playbackListener: Player.Listener? = null
    private var autoMixPlaybackCoordinator: AutoMixPlaybackCoordinator? = null
    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var lastIdleDisplayInfo: WidgetDisplayInfo? = null
    private var preferredRepeatMode: RepeatMode = RepeatMode.OFF
    private var widgetThemeAware: Boolean = false
    private var isFullShown: Boolean = false

    companion object {
        const val WIDGET_PROVIDER_CLASS = "com.engfred.musicplayer.widget.PlayerWidgetProvider"
        const val ACTION_WIDGET_PLAY_PAUSE = "com.engfred.musicplayer.ACTION_WIDGET_PLAY_PAUSE"
        const val ACTION_WIDGET_NEXT = "com.engfred.musicplayer.ACTION_WIDGET_NEXT"
        const val ACTION_WIDGET_PREV = "com.engfred.musicplayer.ACTION_WIDGET_PREV"
        const val ACTION_REFRESH_WIDGET = "com.engfred.musicplayer.ACTION_REFRESH_WIDGET"
        const val ACTION_WIDGET_REPEAT = "com.engfred.musicplayer.ACTION_WIDGET_REPEAT"
        const val ACTION_WIDGET_SHUFFLE = "com.engfred.musicplayer.ACTION_WIDGET_SHUFFLE"
    }

    private fun openPlayerPendingIntent(isVideo: Boolean): PendingIntent {
        val intent = Intent().setClassName(this, "${packageName}.MainActivity").apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(
                if (isVideo) EXTRA_OPEN_VIDEO_CAST else EXTRA_OPEN_AUDIO_PLAYER,
                true
            )
        }
        val requestCode = if (isVideo) 7102 else 7101
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        return PendingIntent.getActivity(this, requestCode, intent, flags)
    }

    private fun serviceActionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, PlaybackService::class.java).apply { this.action = action }
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
        return PendingIntent.getService(this, requestCode, intent, flags)
    }

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "PlaybackService onCreate called")

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                MUSIC_NOTIFICATION_CHANNEL_ID,
                "Playback Service",
                NotificationManager.IMPORTANCE_LOW
            )
            notificationManager.createNotificationChannel(channel)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notification = NotificationCompat.Builder(this, MUSIC_NOTIFICATION_CHANNEL_ID)
                .setContentTitle("Music Player")
                .setContentText("Starting music service...")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setPriority(NotificationManager.IMPORTANCE_MIN)
                .setSilent(true)
                .build()
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        MUSIC_NOTIFICATION_ID,
                        notification,
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                } else {
                    startForeground(MUSIC_NOTIFICATION_ID, notification)
                }
            } catch (e: Exception) {
                Log.e(TAG, "startForeground failed in onCreate: ${e.message}", e)
                stopSelf()
                return
            }
        }

        try {
            playerAudioAttributes = AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build()

            exoPlayer = ExoPlayer.Builder(this, createRenderersFactory(eqProcessor)).build().apply {
                setAudioAttributes(playerAudioAttributes, true)
                setHandleAudioBecomingNoisy(true)
            }
            autoMixEqProcessor = BandEqAudioProcessor()
            incomingPlayer = ExoPlayer.Builder(
                this,
                createRenderersFactory(autoMixEqProcessor)
            ).build().apply {
                setAudioAttributes(playerAudioAttributes, false)
                setHandleAudioBecomingNoisy(false)
                volume = 0f
            }
            autoMixPlaybackCoordinator = AutoMixPlaybackCoordinator(
                foreground = exoPlayer,
                incoming = incomingPlayer,
                repository = autoMixRepository,
                analyzer = trackAnalyzer,
                audioFileMapper = audioFileMapper,
                scope = serviceScope,
                onPlayerPromoted = ::promoteAutoMixPlayer
            )

            val intent = Intent().setClassName(this, "${packageName}.MainActivity").apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0
            val pendingIntent = PendingIntent.getActivity(this, 0, intent, flags)

            mediaSession = MediaSession.Builder(this, exoPlayer)
                .setSessionActivity(pendingIntent)
                .setCallback(MediaSessionCallback())
                .build()

            setMediaNotificationProvider(musicNotificationProvider)

            serviceScope.launch {
                loadLastIdleDisplayInfo()
                if (sharedAudioDataSource.playingQueueAudioFiles.value.isEmpty()) {
                    Log.d(TAG, "Playing queue was empty, loading songs...")
                    loadPlayingQueue()
                }

                val lastState = settingsRepository.getLastPlaybackState().first()
                val playingQueue = sharedAudioDataSource.playingQueueAudioFiles.value
                if (playingQueue.isNotEmpty() && exoPlayer.mediaItemCount == 0) {
                    val mediaItems = playingQueue.map { audioFileMapper.mapAudioFileToMediaItem(it) }
                    val startIndex = lastState.audioId?.let { id -> playingQueue.indexOfFirst { it.id == id } }?.takeIf { it != -1 } ?: 0
                    val startPos = if (lastState.positionMs > 0) lastState.positionMs else 0L

                    exoPlayer.setMediaItems(mediaItems, startIndex, startPos)
                    exoPlayer.prepare()
                    Log.d(TAG, "Pre-populated ExoPlayer queue: ${mediaItems.size} items, startIndex=$startIndex, startPos=$startPos")
                }
                isFullShown = lastIdleDisplayInfo != null
            }

            val listener = object : Player.Listener {
                @RequiresApi(Build.VERSION_CODES.P)
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    super.onIsPlayingChanged(isPlaying)
                    if (isPlaying) {
                        activePlayerRegistry.setActiveMediaType(com.engfred.musicplayer.core.domain.ActiveMediaType.AUDIO)
                    } else if (!exoPlayer.playWhenReady) {
                        autoMixPlaybackCoordinator?.onPlaybackPaused()
                    }
                    updateWidgetWithInfo()
                }

                override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) {
                    super.onMediaItemTransition(mediaItem, reason)
                    autoMixPlaybackCoordinator?.onExternalTransition()
                    if (mediaItem == null) {
                        serviceScope.launch {
                            updateWidgetWithInfo()
                        }
                    } else {
                        updateWidgetWithInfo()
                    }
                }

                override fun onPositionDiscontinuity(reason: Int) {
                    super.onPositionDiscontinuity(reason)
                    if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                        autoMixPlaybackCoordinator?.onSeek()
                    }
                    updateWidgetWithInfo()
                }

                override fun onRepeatModeChanged(repeatMode: Int) {
                    super.onRepeatModeChanged(repeatMode)
                    updateWidgetWithInfo()
                }

                override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                    super.onShuffleModeEnabledChanged(shuffleModeEnabled)
                    updateWidgetWithInfo()
                }
            }
            playbackListener = listener
            exoPlayer.addListener(listener)

            castPlaybackBridge.onCastStateUpdated = {
                updateWidgetWithInfo()
                if (castSessionManager.isConnected()) {
                    updateCastForegroundState()
                }
            }

            serviceScope.launch {
                while (true) {
                    delay(AUTO_MIX_UPDATE_INTERVAL_MS)
                    autoMixPlaybackCoordinator?.update(
                        queue = sharedAudioDataSource.playingQueueAudioFiles.value,
                        isLocalAudio = !castSessionManager.isConnected() &&
                            activePlayerRegistry.activeMediaType.value ==
                            com.engfred.musicplayer.core.domain.ActiveMediaType.AUDIO
                    )
                }
            }

            serviceScope.launch {
                while (true) {
                    delay(1000)
                    if (exoPlayer.isPlaying || (castSessionManager.isConnected() && castSessionManager.isRemotePlaying())) {
                        updateWidgetWithInfo()
                    }
                }
            }

            serviceScope.launch {
                while (true) {
                    delay(PERIODIC_SAVE_INTERVAL_MS)
                    if (exoPlayer.currentMediaItem != null && !castSessionManager.isConnected()) {
                        savePlaybackStateAsync(serviceScope, settingsRepository, exoPlayer)
                    }
                }
            }

            serviceScope.launch {
                val appSettings = settingsRepository.getAppSettings().first()
                preferredRepeatMode = appSettings.repeatMode
                widgetThemeAware = (appSettings.widgetBackgroundMode == WidgetBackgroundMode.THEME_AWARE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    WidgetUpdater.updateWidget(
                        this@PlaybackService,
                        exoPlayer,
                        lastIdleDisplayInfo,
                        getIdleRepeatMode(),
                        widgetThemeAware,
                        isInitial = true
                    )
                }
            }

            serviceScope.launch {
                var lastRepeat: RepeatMode? = null
                var lastWidgetMode: WidgetBackgroundMode? = null
                var lastPreset: AudioPreset? = null
                settingsRepository.getAppSettings().collectLatest { settings ->
                    if (settings.repeatMode != lastRepeat || settings.widgetBackgroundMode != lastWidgetMode) {
                        lastRepeat = settings.repeatMode
                        lastWidgetMode = settings.widgetBackgroundMode
                        preferredRepeatMode = settings.repeatMode
                        widgetThemeAware = (settings.widgetBackgroundMode == WidgetBackgroundMode.THEME_AWARE)
                        val idleInfo = lastIdleDisplayInfo
                        val idleRepeat = getIdleRepeatMode()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            WidgetUpdater.updateWidget(this@PlaybackService, exoPlayer, idleInfo, idleRepeat, widgetThemeAware)
                        }
                    }
                    if (settings.audioPreset != lastPreset) {
                        lastPreset = settings.audioPreset
                        eqProcessor.setPreset(settings.audioPreset)
                        autoMixEqProcessor.setPreset(settings.audioPreset)
                    }
                }
            }

            castSessionManager.onSessionConnected = { _, _ ->
                serviceScope.launch(Dispatchers.Main) {
                    updateCastForegroundState()
                    if (activePlayerRegistry.activeMediaType.value == com.engfred.musicplayer.core.domain.ActiveMediaType.VIDEO) {
                        Log.d(TAG, "Cast session connected while Video is active - skipping audio queue load")
                        return@launch
                    }

                    val shouldResumeOnReceiver = exoPlayer.isPlaying
                    val currentPos = exoPlayer.currentPosition
                    val currentIndex = exoPlayer.currentMediaItemIndex
                    val queue = sharedAudioDataSource.playingQueueAudioFiles.value

                    if (shouldResumeOnReceiver) {
                        exoPlayer.pause()
                    }

                    if (queue.isNotEmpty()) {
                        castSessionManager.loadQueue(
                            queue = queue,
                            startIndex = currentIndex,
                            startPositionMs = currentPos,
                            repeatMode = preferredRepeatMode,
                            autoPlay = shouldResumeOnReceiver
                        )
                    }
                }
            }

            castSessionManager.onSessionDisconnected = { lastRemotePos ->
                serviceScope.launch(Dispatchers.Main) {
                    if (activePlayerRegistry.activeMediaType.value != com.engfred.musicplayer.core.domain.ActiveMediaType.AUDIO) {
                        if (!exoPlayer.isPlaying) {
                            stopForeground(STOP_FOREGROUND_REMOVE)
                        }
                        return@launch
                    }
                    if (lastRemotePos > 0) {
                        exoPlayer.seekTo(lastRemotePos)
                    }
                    exoPlayer.play()
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "onCreate error: ${e.message}", e)
            stopSelf()
        }
    }

    private fun createRenderersFactory(processor: BandEqAudioProcessor): DefaultRenderersFactory =
        object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink = DefaultAudioSink.Builder(context)
                .setAudioProcessors(arrayOf(processor))
                .build()
        }

    private fun getIdleRepeatMode(): Int = when (preferredRepeatMode) {
        RepeatMode.OFF -> Player.REPEAT_MODE_OFF
        RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        RepeatMode.ALL -> Player.REPEAT_MODE_ALL
    }

    private suspend fun loadLastIdleDisplayInfo() {
        val lastState = settingsRepository.getLastPlaybackState().first()
        if (lastState.audioId != null) {
            val audios = libRepo.getAllAudioFiles().first()
            val audio = audios.find { it.id == lastState.audioId }
            if (audio != null) {
                lastIdleDisplayInfo = WidgetDisplayInfo(
                    title = audio.title,
                    artist = audio.artist ?: UNKNOWN_ARTIST,
                    durationMs = audio.duration,
                    positionMs = lastState.positionMs.coerceAtLeast(0L)
                        .coerceAtMost(audio.duration),
                    artworkUri = audio.albumArtUri
                )
                Log.d(TAG, "Cached last idle display info: ${audio.title} by ${audio.artist}")
            } else {
                settingsRepository.saveLastPlaybackState(LastPlaybackState(null))
                lastIdleDisplayInfo = null
                Log.w(TAG, "Last audio ID ${lastState.audioId} not found; cleared state")
            }
        } else {
            lastIdleDisplayInfo = null
        }
    }

    private suspend fun loadPlayingQueue() {
        val lastState = settingsRepository.getLastPlaybackState().first()
        val deviceAudios = libRepo.getAllAudioFiles().first()

        val filter = settingsRepository.getFilterOption().first()
        val sorted = sortAudioFiles(deviceAudios, filter)
        val playingQueue = lastState.queueIds?.takeIf { it.isNotEmpty() }?.let { ids ->
            val idToAudio = deviceAudios.associateBy { it.id }
            ids.mapNotNull { idToAudio[it] }.takeIf { it.isNotEmpty() } ?: sorted
        } ?: sorted

        sharedAudioDataSource.setPlayingQueue(playingQueue)
        Log.d(TAG, "Loaded ${playingQueue.size} songs into playing queue on service create")
    }

    private suspend fun handleWidgetPlayPause() {
        try {
            if (!playbackController.waitUntilReady(10000L)) {
                Log.e(TAG, "Playback controller not ready after timeout")
                Toast.makeText(applicationContext, "Player starting, try again", Toast.LENGTH_SHORT).show()
                return
            }
            Log.d(TAG, "Playback controller ready")
            if (exoPlayer.mediaItemCount == 0) {
                preparePlayingQueue()
            } else {
                playbackController.playPause()
            }
            isFullShown = true
        } catch (e: Exception) {
            Log.e(TAG, "handleWidgetPlayPause error: ${e.message}", e)
        }
    }

    private suspend fun preparePlayingQueue() {
        val lastState = settingsRepository.getLastPlaybackState().first()
        val playingQueue = sharedAudioDataSource.playingQueueAudioFiles.value

        val startAudio = lastState.audioId?.let { id ->
            playingQueue.find { it.id == id }
        }
        val startUri = startAudio?.uri ?: playingQueue.firstOrNull()?.uri
        if (startUri != null) {
            val resumePosition =
                if (startAudio != null && lastState.positionMs > 0) lastState.positionMs else C.TIME_UNSET
            Log.d(TAG, "Starting playback with URI: $startUri (resumePos=$resumePosition)")
            playbackController.initiatePlayback(startUri, resumePosition)
        }
    }

    private fun updateWidgetWithInfo() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (castSessionManager.isConnected()) {
                val castState = castPlaybackBridge.getLatestPlaybackState()
                val currentAudio = castState.currentAudioFile
                if (currentAudio != null) {
                    val info = WidgetDisplayInfo(
                        title = currentAudio.title,
                        artist = currentAudio.artist ?: "Unknown Artist",
                        durationMs = castState.totalDurationMs,
                        positionMs = castState.playbackPositionMs,
                        artworkUri = currentAudio.albumArtUri
                    )
                    val repeatModeInt = when (preferredRepeatMode) {
                        RepeatMode.ONE -> Player.REPEAT_MODE_ONE
                        RepeatMode.ALL -> Player.REPEAT_MODE_ALL
                        else -> Player.REPEAT_MODE_OFF
                    }
                    val shuffleOn = (castState.shuffleMode == ShuffleMode.ON) || exoPlayer.shuffleModeEnabled
                    WidgetUpdater.updateWidget(
                        this,
                        exoPlayer = null,
                        idleDisplayInfo = info,
                        idleRepeatMode = repeatModeInt,
                        useThemeAware = widgetThemeAware,
                        overrideIsPlaying = castState.isPlaying,
                        overrideShuffle = shuffleOn
                    )
                    return
                }
            }
            WidgetUpdater.updateWidget(this, exoPlayer, lastIdleDisplayInfo, getIdleRepeatMode(), widgetThemeAware)
        }
    }

    private fun updateCastForegroundState() {
        val isCastActive = castSessionManager.isConnected()
        if (isCastActive) {
            val isVideo = castSessionManager.isCurrentMediaVideo() || activePlayerRegistry.activeMediaType.value == com.engfred.musicplayer.core.domain.ActiveMediaType.VIDEO
            val deviceName = castSessionManager.connectedDeviceName.value ?: "Smart TV"
            val title = if (isVideo) {
                castSessionManager.getCurrentVideo()?.title ?: "Video"
            } else {
                castPlaybackBridge.getLatestPlaybackState().currentAudioFile?.title ?: "Audio Track"
            }

            val builder = NotificationCompat.Builder(this, MUSIC_NOTIFICATION_CHANNEL_ID)
                .setContentTitle(title)
                .setContentText("Casting to $deviceName")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setPriority(NotificationManager.IMPORTANCE_LOW)
                .setOngoing(true)
                .setContentIntent(openPlayerPendingIntent(isVideo))

            if (!isVideo) {
                builder
                    .addAction(
                        android.R.drawable.ic_media_previous,
                        "Previous",
                        serviceActionPendingIntent(ACTION_WIDGET_PREV, 7201)
                    )
                    .addAction(
                        if (castSessionManager.isRemotePlaying()) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                        if (castSessionManager.isRemotePlaying()) "Pause" else "Play",
                        serviceActionPendingIntent(ACTION_WIDGET_PLAY_PAUSE, 7202)
                    )
                    .addAction(
                        android.R.drawable.ic_media_next,
                        "Next",
                        serviceActionPendingIntent(ACTION_WIDGET_NEXT, 7203)
                    )
                    .setStyle(
                        androidx.media.app.NotificationCompat.MediaStyle()
                            .setShowActionsInCompactView(0, 1, 2)
                    )
            } else {
                builder
                    .addAction(
                        if (castSessionManager.isRemotePlaying()) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                        if (castSessionManager.isRemotePlaying()) "Pause" else "Play",
                        serviceActionPendingIntent(ACTION_WIDGET_PLAY_PAUSE, 7202)
                    )
                    .setStyle(
                        androidx.media.app.NotificationCompat.MediaStyle()
                            .setShowActionsInCompactView(0)
                    )
            }

            val notification = builder.build()

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val foregroundType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or
                            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
                    } else {
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    }
                    startForeground(MUSIC_NOTIFICATION_ID, notification, foregroundType)
                } else {
                    startForeground(MUSIC_NOTIFICATION_ID, notification)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to startForeground during cast: ${e.message}")
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val superResult = super.onStartCommand(intent, flags, startId)
        val action = intent?.action

        if (action == "com.engfred.musicplayer.ACTION_CAST_ACTIVE") {
            updateCastForegroundState()
            return START_STICKY
        }

        when (action) {
            ACTION_WIDGET_PLAY_PAUSE -> serviceScope.launch {
                if (castSessionManager.isConnected()) {
                    castSessionManager.togglePlayPause()
                } else {
                    handleWidgetPlayPause()
                }
            }
            ACTION_WIDGET_NEXT -> serviceScope.launch { playbackController.skipToNext() }
            ACTION_WIDGET_PREV -> serviceScope.launch { playbackController.skipToPrevious() }
            ACTION_REFRESH_WIDGET -> updateWidgetWithInfo()
            ACTION_WIDGET_REPEAT -> serviceScope.launch {
                val nextMode = when (preferredRepeatMode) {
                    RepeatMode.OFF -> RepeatMode.ALL
                    RepeatMode.ALL -> RepeatMode.ONE
                    RepeatMode.ONE -> RepeatMode.OFF
                }
                preferredRepeatMode = nextMode
                settingsRepository.updateRepeatMode(nextMode)
                playbackController.setRepeatMode(nextMode)
                updateWidgetWithInfo()
            }
            ACTION_WIDGET_SHUFFLE -> serviceScope.launch {
                val nextShuffle = !exoPlayer.shuffleModeEnabled
                exoPlayer.shuffleModeEnabled = nextShuffle
                playbackController.setShuffleMode(if (nextShuffle) ShuffleMode.ON else ShuffleMode.OFF)
                updateWidgetWithInfo()
            }
        }

        return superResult
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    private fun promoteAutoMixPlayer(activePlayer: ExoPlayer, previousPlayer: ExoPlayer) {
        val session = checkNotNull(mediaSession) {
            "Cannot promote AutoMix player before the media session is initialized."
        }
        session.setPlayer(activePlayer)
        playbackListener?.let { listener ->
            previousPlayer.removeListener(listener)
            activePlayer.addListener(listener)
        }

        exoPlayer = activePlayer
        incomingPlayer = previousPlayer
        previousPlayer.pause()
        previousPlayer.stop()
        previousPlayer.clearMediaItems()
        previousPlayer.volume = 0f
        previousPlayer.playbackParameters = androidx.media3.common.PlaybackParameters.DEFAULT
        previousPlayer.setAudioAttributes(playerAudioAttributes, false)
        previousPlayer.setHandleAudioBecomingNoisy(false)
        activePlayer.setAudioAttributes(playerAudioAttributes, true)
        activePlayer.setHandleAudioBecomingNoisy(true)
        updateWidgetWithInfo()
    }

    override fun onDestroy() {
        autoMixPlaybackCoordinator?.release()
        autoMixPlaybackCoordinator = null
        if (::incomingPlayer.isInitialized) incomingPlayer.release()
        serviceScope.cancel()
        val session = mediaSession
        if (session != null) {
            session.player.release()
            session.release()
            mediaSession = null
        } else if (::exoPlayer.isInitialized) {
            exoPlayer.release()
        }
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        val isCastActive = castSessionManager.isConnected()
        val isLocalAudioPlaying = player != null && (player.playWhenReady || player.isPlaying)

        if (isLocalAudioPlaying || isCastActive) {
            Log.d(TAG, "Task removed while playing or casting (isCast=$isCastActive) — service remains alive")
            return
        }
        Log.d(TAG, "Task removed while idle and not casting — stopping service")
        stopSelf()
    }

    private inner class MediaSessionCallback : MediaSession.Callback {
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val settableFuture = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            serviceScope.launch {
                try {
                    if (exoPlayer.mediaItemCount == 0) {
                        loadPlayingQueue()
                    }
                    val lastState = settingsRepository.getLastPlaybackState().first()
                    val playingQueue = sharedAudioDataSource.playingQueueAudioFiles.value
                    if (playingQueue.isNotEmpty()) {
                        val startIndex = lastState.audioId?.let { id ->
                            playingQueue.indexOfFirst { it.id == id }
                        }?.takeIf { it != -1 } ?: 0

                        val mediaItems = playingQueue.map { audioFileMapper.mapAudioFileToMediaItem(it) }
                        val startPos = if (lastState.positionMs > 0) lastState.positionMs else 0L

                        val result = MediaSession.MediaItemsWithStartPosition(
                            mediaItems,
                            startIndex,
                            startPos
                        )
                        settableFuture.set(result)
                        return@launch
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "onPlaybackResumption error: ${e.message}", e)
                }
                settableFuture.setException(UnsupportedOperationException("No media items available to resume"))
            }
            return settableFuture
        }
    }
}
