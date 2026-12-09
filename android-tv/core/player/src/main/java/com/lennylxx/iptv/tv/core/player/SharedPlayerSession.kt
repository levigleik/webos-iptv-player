package com.lennylxx.iptv.tv.core.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.session.MediaSession
import com.lennylxx.iptv.tv.core.domain.ChannelIdentity
import com.lennylxx.iptv.tv.core.model.AppConfig
import com.lennylxx.iptv.tv.core.model.AspectRatioMode
import com.lennylxx.iptv.tv.core.model.AudioPref
import com.lennylxx.iptv.tv.core.model.AudioTrackOption
import com.lennylxx.iptv.tv.core.model.AutoFrameRateMode
import com.lennylxx.iptv.tv.core.model.CatchupInfo
import com.lennylxx.iptv.tv.core.model.Channel
import com.lennylxx.iptv.tv.core.model.DvrWindow
import com.lennylxx.iptv.tv.core.model.HeaderPlaybackMode
import com.lennylxx.iptv.tv.core.model.LivePlaybackStatus
import com.lennylxx.iptv.tv.core.model.StreamInfo
import com.lennylxx.iptv.tv.core.model.SubtitleFormat
import com.lennylxx.iptv.tv.core.model.SubtitlePref
import com.lennylxx.iptv.tv.core.model.SubtitleTrackOption
import com.lennylxx.iptv.tv.core.model.VodQueueItem
import com.lennylxx.iptv.tv.core.parsers.SubtitleCue
import com.lennylxx.iptv.tv.core.parsers.SubtitleParsers
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.round

/**
 * Abstraction for custom subtitle cue rendering (Canvas ASS/SSA renderer or future libass JNI).
 */
interface SubtitleCueRenderer {
    fun parse(text: String, format: SubtitleFormat): List<SubtitleCue>
    fun activeCues(cues: List<SubtitleCue>, positionMs: Long, offsetMs: Long): List<SubtitleCue>
}

object DefaultSubtitleCueRenderer : SubtitleCueRenderer {
    override fun parse(text: String, format: SubtitleFormat): List<SubtitleCue> = when (format) {
        SubtitleFormat.ASS, SubtitleFormat.SSA -> SubtitleParsers.parseAssDocument(text).cues
        SubtitleFormat.VTT -> SubtitleParsers.parseWebVtt(text)
        SubtitleFormat.SRT -> SubtitleParsers.parseSrt(text)
    }

    override fun activeCues(cues: List<SubtitleCue>, positionMs: Long, offsetMs: Long): List<SubtitleCue> =
        SubtitleParsers.activeCuesAt(cues, positionMs, offsetMs)
}

data class PlayerUiState(
    val status: LivePlaybackStatus = LivePlaybackStatus.LOADING,
    val activeChannel: Channel? = null,
    val activeCatchup: CatchupInfo? = null,
    val activeVod: VodQueueItem? = null,
    val currentPlaybackUrl: String = "",
    val title: String = "",
    val subtitle: String = "",
    val isLive: Boolean = true,
    val isRadio: Boolean = false,
    val isMuted: Boolean = false,
    val isPaused: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val dvrWindow: DvrWindow? = null,
    val streamInfo: StreamInfo = StreamInfo(),
    val audioTracks: List<AudioTrackOption> = emptyList(),
    val subtitleTracks: List<SubtitleTrackOption> = emptyList(),
    val externalSubtitleLabel: String? = null,
    val subtitleOffsetSecs: Double = 0.0,
    val activeOverlayCues: List<SubtitleCue> = emptyList(),
    val aspectRatio: AspectRatioMode = AspectRatioMode.AUTO,
    val playbackSpeed: Float = 1.0f,
    val errorMessage: String? = null,
    val resyncing: Boolean = false,
    val reconnectAttempt: Int = 0,
)

sealed interface PlayerEvent {
    data object AdvanceNextChannel : PlayerEvent
    data object PlaybackEnded : PlayerEvent
    data class PlaybackHealthy(val channel: Channel, val latencyMs: Long) : PlayerEvent
    data class PlaybackFailed(val channel: Channel, val reason: String) : PlayerEvent
    data class Toast(val message: String) : PlayerEvent
}

/**
 * Single shared Media3 ExoPlayer + MediaSession instance owned at application scope so
 * Live Preview, fullscreen PlayerScreen, and HDMI-CEC / media keys share one playback stream
 * with zero rebuffering.
 */
@OptIn(UnstableApi::class)
@Singleton
class SharedPlayerSession @Inject constructor(
    @ApplicationContext private val context: Context,
    private val httpClient: OkHttpClient,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val timelineWindow = Timeline.Window()
    private val subtitleRenderer: SubtitleCueRenderer = DefaultSubtitleCueRenderer

    private var _exoPlayer: ExoPlayer? = null
    private var mediaSession: MediaSession? = null
    val exoPlayer: ExoPlayer
        get() = _exoPlayer ?: createPlayer().also { _exoPlayer = it }

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<PlayerEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<PlayerEvent> = _events.asSharedFlow()

    private var audioHandles: List<TrackManager.TrackHandle> = emptyList()
    private var subtitleHandles: List<TrackManager.TrackHandle> = emptyList()
    private var externalCues: List<SubtitleCue> = emptyList()
    private var pendingAudioPref: AudioPref? = null
    private var pendingSubtitlePref: SubtitlePref? = null
    private var lastRequest: StreamRequest? = null
    private var loadStartedAtMs: Long = 0L
    private var autoFrameRateMode: AutoFrameRateMode = AutoFrameRateMode.OFF
    private var recovery = PlaybackRecoveryController()
    private val startupWatchdog = StartupWatchdog(scope)
    private val stallWatchdog = StallWatchdog(scope)
    private var tickerJob: Job? = null
    private var subtitleSyncJob: Job? = null
    private var resyncJob: Job? = null
    private var appliedInitialTracks = false

    private fun createPlayer(): ExoPlayer {
        val renderers = DefaultRenderersFactory(context)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
            .setEnableDecoderFallback(true)

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                15_000,
                AppConfig.Player.BUFFER_LENGTH_SECS * 1000,
                1_500,
                3_000,
            )
            .build()

        val player = ExoPlayer.Builder(context, renderers)
            .setLoadControl(loadControl)
            .build()
            .apply {
                addListener(playerListener)
                addAnalyticsListener(analyticsListener)
                applyFrameRateStrategy(this, autoFrameRateMode)
            }

        // Bind Media3 MediaSession for HDMI-CEC and system media-key handling
        runCatching {
            mediaSession?.release()
            mediaSession = MediaSession.Builder(context, player)
                .setId("iptv_android_tv_session")
                .build()
        }
        return player
    }

    fun setAutoFrameRateMode(mode: AutoFrameRateMode) {
        autoFrameRateMode = mode
        _exoPlayer?.let { applyFrameRateStrategy(it, mode) }
    }

    private fun applyFrameRateStrategy(player: ExoPlayer, mode: AutoFrameRateMode) {
        val strategy = when (mode) {
            AutoFrameRateMode.OFF -> C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF
            AutoFrameRateMode.SEAMLESS, AutoFrameRateMode.ALWAYS -> C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS
        }
        runCatching { player.videoChangeFrameRateStrategy = strategy }
    }

    fun playChannel(
        channel: Channel,
        headerMode: HeaderPlaybackMode = HeaderPlaybackMode.ON,
        aspectRatio: AspectRatioMode = AspectRatioMode.AUTO,
        audioPref: AudioPref? = null,
        subtitlePref: SubtitlePref? = null,
        subtitleOffsetSecs: Double = 0.0,
        maxReconnectAttempts: Int = AppConfig.Player.DEFAULT_LIVE_RECONNECT_ATTEMPTS,
        muted: Boolean = false,
    ) {
        val current = _state.value.activeChannel
        if (current != null &&
            _state.value.activeCatchup == null &&
            _state.value.activeVod == null &&
            ChannelIdentity.channelExactStreamIdentity(current) == ChannelIdentity.channelExactStreamIdentity(channel) &&
            _state.value.status != LivePlaybackStatus.ERROR
        ) {
            setMuted(muted)
            setAspectRatio(aspectRatio)
            return
        }

        clearExternalSubtitles()
        val request = StreamRequest.fromChannel(channel, headerMode)
        recovery = PlaybackRecoveryController(maxReconnectAttempts)
        pendingAudioPref = audioPref
        pendingSubtitlePref = subtitlePref
        appliedInitialTracks = false
        lastRequest = request

        _state.value = PlayerUiState(
            status = LivePlaybackStatus.LOADING,
            activeChannel = channel,
            currentPlaybackUrl = channel.url,
            title = channel.name,
            isLive = true,
            isRadio = channel.radio,
            isMuted = muted,
            aspectRatio = aspectRatio,
            subtitleOffsetSecs = subtitleOffsetSecs,
        )

        loadRequest(request, muted)
    }

    fun playCatchup(
        channel: Channel,
        catchup: CatchupInfo,
        catchupUrl: String,
        headerMode: HeaderPlaybackMode = HeaderPlaybackMode.ON,
        aspectRatio: AspectRatioMode = AspectRatioMode.AUTO,
        audioPref: AudioPref? = null,
        subtitlePref: SubtitlePref? = null,
        subtitleOffsetSecs: Double = 0.0,
    ) {
        clearExternalSubtitles()
        val headers = if (headerMode == HeaderPlaybackMode.ON) {
            ChannelIdentity.channelHttpHeaders(channel)
        } else {
            emptyMap()
        }
        val request = StreamRequest(
            url = catchupUrl,
            title = catchup.title,
            httpHeaders = headers,
            startPositionMs = ((catchup.resumeSecs ?: 0.0) * 1000.0).toLong().takeIf { it > 0L } ?: C.TIME_UNSET,
        )
        recovery = PlaybackRecoveryController(0)
        pendingAudioPref = audioPref
        pendingSubtitlePref = subtitlePref
        appliedInitialTracks = false
        lastRequest = request

        _state.value = PlayerUiState(
            status = LivePlaybackStatus.LOADING,
            activeChannel = channel,
            activeCatchup = catchup,
            currentPlaybackUrl = catchupUrl,
            title = catchup.title,
            subtitle = channel.name,
            isLive = false,
            aspectRatio = aspectRatio,
            subtitleOffsetSecs = subtitleOffsetSecs,
        )

        loadRequest(request, muted = false)
    }

    fun playVod(
        item: VodQueueItem,
        resumeSecs: Double = 0.0,
        aspectRatio: AspectRatioMode = AspectRatioMode.AUTO,
        audioPref: AudioPref? = null,
        subtitlePref: SubtitlePref? = null,
        subtitleOffsetSecs: Double = 0.0,
    ) {
        clearExternalSubtitles()
        val request = StreamRequest(
            url = item.url,
            title = item.title,
            sidecarSubtitles = item.subtitles,
            startPositionMs = (resumeSecs * 1000.0).toLong().takeIf { it > 0L } ?: C.TIME_UNSET,
        )
        recovery = PlaybackRecoveryController(0)
        pendingAudioPref = audioPref
        pendingSubtitlePref = subtitlePref
        appliedInitialTracks = false
        lastRequest = request

        _state.value = PlayerUiState(
            status = LivePlaybackStatus.LOADING,
            activeVod = item,
            currentPlaybackUrl = item.url,
            title = item.title,
            subtitle = item.episodeTitle.orEmpty(),
            isLive = false,
            aspectRatio = aspectRatio,
            subtitleOffsetSecs = subtitleOffsetSecs,
        )

        loadRequest(request, muted = false)
    }

    /**
     * Applies an online or sidecar subtitle directly over the running playback
     * (SRT / WebVTT / full-styled ASS/SSA) without reloading video.
     */
    fun applyExternalSubtitles(
        label: String,
        text: String,
        format: SubtitleFormat,
        offsetSecs: Double = _state.value.subtitleOffsetSecs,
    ): Int {
        val parsed = subtitleRenderer.parse(text, format)
        if (parsed.isEmpty()) return 0
        externalCues = parsed
        // Disable built-in ExoPlayer text tracks so native and overlay subtitles never double-render.
        _exoPlayer?.let { TrackManager.selectSubtitle(it, null) }
        val clamped = clampSubtitleOffset(offsetSecs)
        val pos = _exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: _state.value.positionMs
        val active = subtitleRenderer.activeCues(parsed, pos, (clamped * 1000.0).toLong())
        _state.update {
            it.copy(
                externalSubtitleLabel = label,
                subtitleOffsetSecs = clamped,
                activeOverlayCues = active,
            )
        }
        startSubtitleSyncTicker()
        return parsed.size
    }

    fun clearExternalSubtitles() {
        subtitleSyncJob?.cancel()
        subtitleSyncJob = null
        externalCues = emptyList()
        _state.update { it.copy(externalSubtitleLabel = null, activeOverlayCues = emptyList()) }
    }

    fun setSubtitleOffsetSecs(offsetSecs: Double): Double {
        val clamped = clampSubtitleOffset(offsetSecs)
        val pos = _exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: _state.value.positionMs
        val active = if (externalCues.isNotEmpty()) {
            subtitleRenderer.activeCues(externalCues, pos, (clamped * 1000.0).toLong())
        } else {
            emptyList()
        }
        _state.update { it.copy(subtitleOffsetSecs = clamped, activeOverlayCues = active) }
        return clamped
    }

    private fun clampSubtitleOffset(secs: Double): Double {
        val step = AppConfig.Player.SUBTITLE_OFFSET_STEP_SECS
        val max = AppConfig.Player.SUBTITLE_OFFSET_MAX_SECS
        val snapped = round(secs / step) * step
        return snapped.coerceIn(-max, max)
    }

    private fun startSubtitleSyncTicker() {
        subtitleSyncJob?.cancel()
        if (externalCues.isEmpty()) return
        subtitleSyncJob = scope.launch {
            while (isActive && externalCues.isNotEmpty()) {
                val pos = _exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
                val offsetMs = (_state.value.subtitleOffsetSecs * 1000.0).toLong()
                val next = subtitleRenderer.activeCues(externalCues, pos, offsetMs)
                if (next != _state.value.activeOverlayCues) {
                    _state.update { it.copy(activeOverlayCues = next) }
                }
                delay(50L)
            }
        }
    }

    private fun loadRequest(request: StreamRequest, muted: Boolean) {
        val player = exoPlayer
        // Clear stale per-stream audio/text overrides from the previous playback so
        // disabling subtitles on one video never hides tracks on the next stream.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
        val mediaSource = MediaSourceFactoryBuilder.buildMediaSource(httpClient, request)
        loadStartedAtMs = System.currentTimeMillis()
        player.volume = if (muted) 0f else 1f
        player.setMediaSource(mediaSource)
        if (request.startPositionMs != C.TIME_UNSET && request.startPositionMs > 0L) {
            player.seekTo(request.startPositionMs)
        }
        player.prepare()
        player.playWhenReady = true

        startupWatchdog.start { handleFailure("Stream startup timed out") }
        startTickerAndStallWatchdog()
    }

    fun togglePlayPause() {
        val player = _exoPlayer ?: return
        if (player.isPlaying) {
            player.pause()
            _state.update { it.copy(isPaused = true, status = LivePlaybackStatus.PAUSED) }
        } else {
            player.play()
            _state.update { it.copy(isPaused = false, status = LivePlaybackStatus.PLAYING) }
        }
    }

    fun setMuted(muted: Boolean) {
        _exoPlayer?.volume = if (muted) 0f else 1f
        _state.update { it.copy(isMuted = muted) }
    }

    fun setAspectRatio(mode: AspectRatioMode) {
        _state.update { it.copy(aspectRatio = mode) }
    }

    fun setPlaybackSpeed(rate: Float) {
        val clamped = rate.coerceIn(0.5f, 2.0f)
        _exoPlayer?.setPlaybackSpeed(clamped)
        _state.update { it.copy(playbackSpeed = clamped) }
    }

    fun seekToMs(targetMs: Long) {
        val player = _exoPlayer ?: return
        player.seekTo(targetMs.coerceAtLeast(0L))
    }

    fun skipForwardSeconds(deltaSecs: Int) {
        val player = _exoPlayer ?: return
        val next = (player.currentPosition + deltaSecs * 1000L).coerceAtLeast(0L)
        player.seekTo(next)
    }

    fun resyncAudioVideo() {
        val player = _exoPlayer ?: return
        resyncJob?.cancel()
        _state.update { it.copy(resyncing = true) }
        val target = (player.currentPosition - AppConfig.Player.RESYNC_SEEK_BACK_MS).coerceAtLeast(0L)
        player.seekTo(target)
        resyncJob = scope.launch {
            delay(AppConfig.Player.RESYNC_TIMEOUT_MS)
            _state.update { it.copy(resyncing = false) }
        }
    }

    fun selectAudioTrack(index: Int): AudioPref? {
        val player = _exoPlayer ?: return null
        val handle = audioHandles.getOrNull(index) ?: return null
        TrackManager.selectAudio(player, handle)
        val option = _state.value.audioTracks.firstOrNull { it.index == index }
        return option?.let { AudioPref(it.name, it.language) }
    }

    fun selectSubtitleTrack(index: Int): SubtitlePref {
        val player = _exoPlayer ?: return SubtitlePref(off = true)
        clearExternalSubtitles()
        return if (index < 0) {
            TrackManager.selectSubtitle(player, null)
            SubtitlePref(off = true)
        } else {
            val handle = subtitleHandles.getOrNull(index)
            TrackManager.selectSubtitle(player, handle)
            val option = _state.value.subtitleTracks.firstOrNull { it.index == index }
            SubtitlePref(off = false, name = option?.name.orEmpty(), lang = option?.language.orEmpty())
        }
    }

    fun stop() {
        startupWatchdog.cancel()
        stallWatchdog.cancel()
        tickerJob?.cancel()
        subtitleSyncJob?.cancel()
        resyncJob?.cancel()
        externalCues = emptyList()
        _exoPlayer?.stop()
        _exoPlayer?.clearMediaItems()
        _state.update {
            it.copy(
                status = LivePlaybackStatus.PAUSED,
                activeChannel = null,
                activeCatchup = null,
                activeVod = null,
                currentPlaybackUrl = "",
                externalSubtitleLabel = null,
                activeOverlayCues = emptyList(),
                errorMessage = null,
                resyncing = false,
            )
        }
    }

    fun release() {
        stop()
        runCatching { mediaSession?.release() }
        mediaSession = null
        _exoPlayer?.release()
        _exoPlayer = null
    }

    private fun startTickerAndStallWatchdog() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                val player = _exoPlayer
                if (player != null) {
                    val pos = player.currentPosition.coerceAtLeast(0L)
                    var dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
                    var dvr: DvrWindow? = null

                    val tl = player.currentTimeline
                    if (!tl.isEmpty) {
                        val idx = player.currentMediaItemIndex.coerceIn(0, tl.windowCount - 1)
                        tl.getWindow(idx, timelineWindow)
                        val winDur = timelineWindow.durationMs.takeIf { it != C.TIME_UNSET && it > 0L } ?: dur
                        if (timelineWindow.isDynamic && timelineWindow.isSeekable && winDur > 0L) {
                            dur = winDur
                            dvr = DvrWindow(0.0, winDur / 1000.0, pos / 1000.0)
                        }
                    } else if (player.isCurrentMediaItemDynamic && dur > 0L) {
                        dvr = DvrWindow(0.0, dur / 1000.0, pos / 1000.0)
                    }

                    _state.update {
                        it.copy(positionMs = pos, durationMs = dur, dvrWindow = dvr)
                    }
                }
                delay(1000L)
            }
        }

        stallWatchdog.start(
            isPlayingProvider = {
                val s = _state.value.status
                s == LivePlaybackStatus.PLAYING || s == LivePlaybackStatus.BUFFERING
            },
            positionMsProvider = { _exoPlayer?.currentPosition ?: 0L },
            onStall = { handleFailure("Playback stalled") },
        )
    }

    private fun handleFailure(reason: String) {
        startupWatchdog.cancel()
        val ch = _state.value.activeChannel
        when (recovery.onFailure(_state.value.isLive)) {
            RecoveryAction.RETRY_IN_PLACE -> {
                val attempt = recovery.attempts
                _state.update { it.copy(status = LivePlaybackStatus.BUFFERING, reconnectAttempt = attempt) }
                val req = lastRequest ?: return
                loadRequest(req, _state.value.isMuted)
            }
            RecoveryAction.ADVANCE_NEXT_CHANNEL -> {
                if (ch != null && _state.value.isLive) {
                    _events.tryEmit(PlayerEvent.PlaybackFailed(ch, reason))
                }
                _state.update { it.copy(status = LivePlaybackStatus.ERROR, errorMessage = reason, reconnectAttempt = 0) }
                _events.tryEmit(PlayerEvent.AdvanceNextChannel)
            }
            RecoveryAction.REPORT_ERROR -> {
                if (ch != null && _state.value.isLive) {
                    _events.tryEmit(PlayerEvent.PlaybackFailed(ch, reason))
                }
                _state.update { it.copy(status = LivePlaybackStatus.ERROR, errorMessage = reason) }
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    _state.update { it.copy(status = LivePlaybackStatus.BUFFERING) }
                }
                Player.STATE_READY -> {
                    startupWatchdog.cancel()
                    recovery.onPlaybackHealthy()
                    val paused = _exoPlayer?.playWhenReady == false
                    val ch = _state.value.activeChannel
                    if (ch != null && _state.value.isLive && loadStartedAtMs > 0L) {
                        val latency = (System.currentTimeMillis() - loadStartedAtMs).coerceAtLeast(1L)
                        loadStartedAtMs = 0L
                        _events.tryEmit(PlayerEvent.PlaybackHealthy(ch, latency))
                    }
                    _state.update {
                        it.copy(
                            status = if (paused) LivePlaybackStatus.PAUSED else LivePlaybackStatus.PLAYING,
                            isPaused = paused,
                            errorMessage = null,
                            resyncing = false,
                            reconnectAttempt = 0,
                        )
                    }
                }
                Player.STATE_ENDED -> {
                    _state.update { it.copy(status = LivePlaybackStatus.PAUSED) }
                    _events.tryEmit(PlayerEvent.PlaybackEnded)
                }
                Player.STATE_IDLE -> Unit
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            handleFailure(error.localizedMessage ?: "Playback error (${error.errorCodeName})")
        }

        override fun onTracksChanged(tracks: Tracks) {
            val (audioOpts, aHandles) = TrackManager.extractAudioTracks(tracks)
            val (subOpts, sHandles) = TrackManager.extractSubtitleTracks(tracks)
            audioHandles = aHandles
            subtitleHandles = sHandles
            _state.update { it.copy(audioTracks = audioOpts, subtitleTracks = subOpts) }

            if (!appliedInitialTracks && (audioOpts.isNotEmpty() || subOpts.size > 1)) {
                appliedInitialTracks = true
                pendingAudioPref?.let { pref ->
                    TrackManager.matchAudioPref(audioOpts, pref)?.let { idx -> selectAudioTrack(idx) }
                }
                if (externalCues.isEmpty()) {
                    val pref = pendingSubtitlePref
                    val target = when {
                        pref != null -> TrackManager.matchSubtitlePref(subOpts, pref)
                        else -> subOpts.firstOrNull { it.index >= 0 && it.isForced }?.index ?: -1
                    }
                    if (target != null) selectSubtitleTrack(target)
                }
            }
        }
    }

    private val analyticsListener = object : AnalyticsListener {
        override fun onVideoSizeChanged(eventTime: AnalyticsListener.EventTime, videoSize: VideoSize) {
            _state.update {
                it.copy(streamInfo = it.streamInfo.copy(width = videoSize.width, height = videoSize.height))
            }
        }

        override fun onVideoInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
        ) {
            val hdr = when (format.colorInfo?.colorTransfer) {
                C.COLOR_TRANSFER_ST2084 -> "HDR10"
                C.COLOR_TRANSFER_HLG -> "HLG"
                else -> ""
            }
            val codec = format.sampleMimeType?.substringAfter('/')?.uppercase().orEmpty()
            _state.update {
                it.copy(
                    streamInfo = it.streamInfo.copy(
                        width = format.width.takeIf { w -> w > 0 } ?: it.streamInfo.width,
                        height = format.height.takeIf { h -> h > 0 } ?: it.streamInfo.height,
                        frameRate = format.frameRate.takeIf { f -> f > 0f } ?: it.streamInfo.frameRate,
                        videoCodec = codec,
                        hdrLabel = hdr,
                        bitrateBps = format.bitrate.takeIf { b -> b > 0 } ?: it.streamInfo.bitrateBps,
                    ),
                )
            }
        }

        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
        ) {
            val codec = format.sampleMimeType?.substringAfter('/')?.uppercase().orEmpty()
            _state.update {
                it.copy(
                    streamInfo = it.streamInfo.copy(
                        audioCodec = codec,
                        audioChannels = format.channelCount.takeIf { c -> c > 0 } ?: it.streamInfo.audioChannels,
                    ),
                )
            }
        }
    }
}
