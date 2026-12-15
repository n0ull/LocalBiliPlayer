package app.n0ull140.localbiliplayer.player

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.n0ull140.localbiliplayer.model.VideoItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** 播放进度快照（用于续播落盘）。 */
data class PlaybackPosition(
    val positionMs: Long,
    val durationMs: Long,
    val ended: Boolean,
)

/** 播放器当前可选的一条音轨。 */
data class AudioTrackOption(
    val groupIndex: Int,
    val trackIndex: Int,
    val label: String,
    val selected: Boolean,
)

/** 播放器音轨选择状态。 */
data class AudioTracksState(
    val tracks: List<AudioTrackOption> = emptyList(),
    val isDisabled: Boolean = false,
    val canSelect: Boolean = false,
) {
    val showMenu: Boolean get() = canSelect && tracks.isNotEmpty()
    val summary: String
        get() = when {
            isDisabled -> "关闭"
            else -> tracks.firstOrNull { it.selected }?.label ?: DEFAULT_AUDIO_TRACK_LABEL
        }
}

/**
 * 封装 Media3：通过 [PlaybackService] 托管合并后的 video.m4s + audio.m4s 播放，
 * 并统一维护播放器连接与倍速、单集循环、音轨、续播起播及进度快照读取。
 */
@UnstableApi
class PlayerController internal constructor(
    private val createPlayer: suspend (VideoItem, Long) -> Player,
    private val releasePlayer: (Player) -> Unit = Player::release,
    private val onProgressCheckpoint: (PlaybackPosition) -> Unit = {},
) {
    constructor(
        context: Context,
        onProgressCheckpoint: (PlaybackPosition) -> Unit = {},
    ) : this(
        createPlayer = { video, startPositionMs ->
            connectAndPlayInService(context, video, startPositionMs)
        },
        releasePlayer = ::stopAndReleasePlayer,
        onProgressCheckpoint = onProgressCheckpoint,
    )

    private val _player = MutableStateFlow<Player?>(null)
    val player: StateFlow<Player?> = _player.asStateFlow()

    private val _playbackSpeed = MutableStateFlow(1f)
    val playbackSpeed: StateFlow<Float> = _playbackSpeed.asStateFlow()

    private val _repeatOne = MutableStateFlow(false)
    val repeatOne: StateFlow<Boolean> = _repeatOne.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _hasPlayerError = MutableStateFlow(false)
    val hasPlayerError: StateFlow<Boolean> = _hasPlayerError.asStateFlow()

    private val _positionDiscontinuityTick = MutableStateFlow(0)
    val positionDiscontinuityTick: StateFlow<Int> = _positionDiscontinuityTick.asStateFlow()

    private val _audioTracks = MutableStateFlow(AudioTracksState())
    val audioTracks: StateFlow<AudioTracksState> = _audioTracks.asStateFlow()

    private var pausedByBackground = false

    private val playerListener = object : Player.Listener {
        override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
            _playbackSpeed.value = playbackParameters.speed
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _repeatOne.value = repeatMode == Player.REPEAT_MODE_ONE
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            if (isPlaying) {
                pausedByBackground = false
            } else {
                currentPosition()?.let(onProgressCheckpoint)
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (playWhenReady) {
                pausedByBackground = false
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                currentPosition()?.let(onProgressCheckpoint)
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            _hasPlayerError.value = true
        }

        override fun onPlayerErrorChanged(error: PlaybackException?) {
            _hasPlayerError.value = error != null
        }

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int,
        ) {
            _positionDiscontinuityTick.value++
        }

        override fun onTracksChanged(tracks: Tracks) {
            refreshAudioTracks()
        }

        override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) {
            refreshAudioTracks()
        }

        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
            refreshAudioTracks()
        }
    }

    suspend fun play(video: VideoItem, startPositionMs: Long = 0L) {
        release()
        val nextPlayer = try {
            createPlayer(video, startPositionMs.coerceAtLeast(0L))
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            _hasPlayerError.value = true
            return
        }
        attachPlayer(nextPlayer)
    }

    internal fun attachPlayer(nextPlayer: Player) {
        release()
        applyParameters(nextPlayer)
        nextPlayer.addListener(playerListener)
        _isPlaying.value = nextPlayer.isPlaying
        _hasPlayerError.value = nextPlayer.playerError != null
        _player.value = nextPlayer
        refreshAudioTracks(nextPlayer)
        _positionDiscontinuityTick.value++
    }

    fun restart() {
        val current = _player.value ?: return
        current.seekTo(0L)
        current.playWhenReady = true
        _positionDiscontinuityTick.value++
    }

    /** 切到后台时按开关决定是否暂停；仅对本次自动暂停的活跃播放记住恢复标记。 */
    fun onEnterBackground(allowBackgroundPlayback: Boolean) {
        if (allowBackgroundPlayback) {
            pausedByBackground = false
            return
        }
        val current = _player.value
        val wasActive = current != null &&
            current.playWhenReady &&
            current.playbackState != Player.STATE_IDLE &&
            current.playbackState != Player.STATE_ENDED &&
            current.playerError == null
        if (!wasActive) {
            pausedByBackground = false
            return
        }
        pausedByBackground = true
        current.playWhenReady = false
    }

    /** 切回前台时恢复此前因切后台自动暂停的播放。 */
    fun onEnterForeground() {
        if (!pausedByBackground) return
        pausedByBackground = false
        val current = _player.value ?: return
        val canResume = current.playbackState != Player.STATE_IDLE &&
            current.playbackState != Player.STATE_ENDED &&
            current.playerError == null
        if (!canResume) return
        current.playWhenReady = true
    }

    fun currentPositionMs(): Long = _player.value?.currentPosition?.coerceAtLeast(0L) ?: 0L

    fun durationMs(fallbackDurationMs: Long = 0L): Long =
        effectiveDurationMs(_player.value?.duration ?: 0L, fallbackDurationMs)

    fun currentPosition(): PlaybackPosition? {
        val current = _player.value ?: return null
        if (current.playbackState == Player.STATE_IDLE || current.playerError != null) {
            return null
        }
        return PlaybackPosition(
            positionMs = current.currentPosition.coerceAtLeast(0L),
            durationMs = effectiveDurationMs(current.duration, 0L),
            ended = current.playbackState == Player.STATE_ENDED,
        )
    }

    fun seekTo(positionMs: Long): Boolean {
        val current = _player.value ?: return false
        if (current.playbackState == Player.STATE_IDLE || current.playerError != null) {
            return false
        }
        val rawDuration = effectiveDurationMs(current.duration, 0L)
        val clamped = if (rawDuration > 0L) positionMs.coerceIn(0L, rawDuration) else positionMs.coerceAtLeast(0L)
        current.seekTo(clamped)
        _positionDiscontinuityTick.value++
        onProgressCheckpoint(
            PlaybackPosition(
                positionMs = clamped,
                durationMs = rawDuration,
                ended = rawDuration > 0L && clamped >= rawDuration,
            ),
        )
        return true
    }

    fun setPlaybackSpeed(speed: Float) {
        if (!speed.isFinite() || speed <= 0f) return
        _playbackSpeed.value = speed
        val current = _player.value ?: return
        if (current.playbackParameters.speed != speed) {
            current.playbackParameters = current.playbackParameters.withSpeed(speed)
        }
    }

    fun setRepeatOne(enabled: Boolean) {
        _repeatOne.value = enabled
        val current = _player.value ?: return
        val targetMode = targetRepeatMode(enabled)
        if (current.repeatMode != targetMode) {
            current.repeatMode = targetMode
        }
    }

    fun disableAudioTrack() {
        val current = _player.value ?: return
        if (!canModifyAudioTracks(current)) return
        current.trackSelectionParameters = current.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .build()
        refreshAudioTracks(current)
    }

    fun selectAudioTrack(option: AudioTrackOption) {
        val current = _player.value ?: return
        if (!canModifyAudioTracks(current)) return
        val group = current.currentTracks.groups.getOrNull(option.groupIndex) ?: return
        val isValidAudioTrack = group.type == C.TRACK_TYPE_AUDIO &&
            option.trackIndex in 0 until group.length &&
            group.isTrackSupported(option.trackIndex)
        if (!isValidAudioTrack) return
        current.trackSelectionParameters = current.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, option.trackIndex))
            .build()
        refreshAudioTracks(current)
    }

    fun release() {
        pausedByBackground = false
        val current = _player.value ?: return
        _player.value = null
        _isPlaying.value = false
        _hasPlayerError.value = false
        _audioTracks.value = AudioTracksState()
        current.removeListener(playerListener)
        releasePlayer(current)
    }

    private fun refreshAudioTracks(target: Player? = _player.value) {
        if (target == null || !target.isCommandAvailable(Player.COMMAND_GET_TRACKS)) {
            _audioTracks.value = AudioTracksState()
            return
        }
        val canSelect = target.isCommandAvailable(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS)
        _audioTracks.value = extractAudioTracksState(
            tracks = target.currentTracks,
            parameters = target.trackSelectionParameters,
            canSelect = canSelect,
        )
    }

    private fun canModifyAudioTracks(player: Player): Boolean =
        player.isCommandAvailable(Player.COMMAND_GET_TRACKS) &&
            player.isCommandAvailable(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS)

    private fun applyParameters(target: Player) {
        val speed = _playbackSpeed.value
        if (target.playbackParameters.speed != speed) {
            target.playbackParameters = target.playbackParameters.withSpeed(speed)
        }
        val targetMode = targetRepeatMode(_repeatOne.value)
        if (target.repeatMode != targetMode) {
            target.repeatMode = targetMode
        }
    }

    private fun targetRepeatMode(repeatOne: Boolean): Int =
        if (repeatOne) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
}

@UnstableApi
private suspend fun connectAndPlayInService(
    context: Context,
    video: VideoItem,
    startPositionMs: Long,
): MediaController {
    val controller = connectMediaController(context)
    if (controller.isCommandAvailable(Player.COMMAND_SET_TRACK_SELECTION_PARAMETERS)) {
        controller.trackSelectionParameters = controller.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            .build()
    }
    val mediaItem = video.toPlaybackMediaItem()
    if (startPositionMs > 0L) {
        controller.setMediaItem(mediaItem, startPositionMs)
    } else {
        controller.setMediaItem(mediaItem)
    }
    controller.prepare()
    controller.playWhenReady = true
    return controller
}

@UnstableApi
private suspend fun connectMediaController(context: Context): MediaController {
    val appContext = context.applicationContext
    val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
    val future = MediaController.Builder(appContext, token).buildAsync()
    return suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation {
            MediaController.releaseFuture(future)
        }
        future.addListener(
            {
                try {
                    val controller = future.get()
                    if (continuation.isActive) {
                        continuation.resume(controller)
                    } else {
                        controller.release()
                    }
                } catch (error: CancellationException) {
                    continuation.cancel(error)
                } catch (error: Exception) {
                    if (continuation.isActive) {
                        continuation.resumeWithException(error)
                    }
                }
            },
            ContextCompat.getMainExecutor(appContext),
        )
    }
}

internal fun stopAndReleasePlayer(player: Player) {
    if (player.isCommandAvailable(Player.COMMAND_STOP)) {
        player.stop()
    }
    if (player.isCommandAvailable(Player.COMMAND_CHANGE_MEDIA_ITEMS)) {
        player.clearMediaItems()
    }
    player.release()
}

internal fun extractAudioTracksState(
    tracks: Tracks,
    parameters: TrackSelectionParameters,
    canSelect: Boolean,
): AudioTracksState {
    val isDisabled = C.TRACK_TYPE_AUDIO in parameters.disabledTrackTypes
    val hasAudioOverride = parameters.overrides.values.any { it.type == C.TRACK_TYPE_AUDIO }
    val rawOptions = buildList {
        tracks.groups.forEachIndexed { groupIndex, group ->
            if (group.type != C.TRACK_TYPE_AUDIO) return@forEachIndexed
            val override = parameters.overrides[group.mediaTrackGroup]
            for (trackIndex in 0 until group.length) {
                if (!group.isTrackSupported(trackIndex)) continue
                val format = group.getTrackFormat(trackIndex)
                val selected = when {
                    isDisabled -> false
                    hasAudioOverride -> override != null && trackIndex in override.trackIndices
                    else -> group.isTrackSelected(trackIndex)
                }
                add(
                    AudioTrackOption(
                        groupIndex = groupIndex,
                        trackIndex = trackIndex,
                        label = formatAudioTrackLabel(
                            label = format.label,
                            language = format.language,
                            channelCount = format.channelCount,
                            bitrate = format.bitrate,
                        ),
                        selected = selected,
                    ),
                )
            }
        }
    }
    return AudioTracksState(
        tracks = disambiguateAudioTrackLabels(rawOptions),
        isDisabled = isDisabled,
        canSelect = canSelect,
    )
}

internal fun formatAudioTrackLabel(
    label: String?,
    language: String?,
    channelCount: Int,
    bitrate: Int,
): String {
    val cleanLabel = label?.trim()?.ifEmpty { null }
    val languageLabel = resolveAudioLanguageLabel(language)
    val channelLabel = when {
        channelCount == 1 -> "单声道"
        channelCount == 2 -> "立体声"
        channelCount == 6 -> "5.1 声道"
        channelCount == 8 -> "7.1 声道"
        channelCount >= 3 -> "$channelCount 声道"
        else -> null
    }
    val bitrateLabel = if (bitrate > 0) "${(bitrate + 500) / 1000} kbps" else null
    val parts = buildList {
        if (cleanLabel != null) add(cleanLabel)
        if (languageLabel != null && cleanLabel?.contains(languageLabel, ignoreCase = true) != true) {
            add(languageLabel)
        }
        if (channelLabel != null) add(channelLabel)
        if (bitrateLabel != null) add(bitrateLabel)
    }
    return parts.joinToString(" · ").ifEmpty { DEFAULT_AUDIO_TRACK_LABEL }
}

internal fun disambiguateAudioTrackLabels(options: List<AudioTrackOption>): List<AudioTrackOption> {
    if (options.size <= 1) return options
    val totalByLabel = options.groupingBy(AudioTrackOption::label).eachCount()
    val seenByLabel = mutableMapOf<String, Int>()
    return options.map { option ->
        val count = totalByLabel[option.label] ?: 1
        if (count <= 1) {
            option
        } else {
            val index = (seenByLabel[option.label] ?: 0) + 1
            seenByLabel[option.label] = index
            option.copy(label = "${option.label} $index")
        }
    }
}

private fun resolveAudioLanguageLabel(language: String?): String? {
    val raw = language?.trim()?.ifEmpty { null } ?: return null
    if (raw.equals(C.LANGUAGE_UNDETERMINED, ignoreCase = true)) return null
    val tag = raw.replace('_', '-')
    val locale = Locale.forLanguageTag(tag)
    val primary = locale.language
    if (primary.isEmpty()) return raw
    val display = locale.getDisplayLanguage(Locale.SIMPLIFIED_CHINESE).trim()
    val sameAsCode = display.equals(primary, ignoreCase = true) || display.equals(tag, ignoreCase = true)
    return if (display.isEmpty() || sameAsCode) raw else display
}

private const val DEFAULT_AUDIO_TRACK_LABEL = "默认音轨"
