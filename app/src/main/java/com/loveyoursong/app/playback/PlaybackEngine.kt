package com.loveyoursong.app.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.loveyoursong.app.core.PlayQueue
import com.loveyoursong.app.core.PathTools
import com.loveyoursong.app.core.REPEAT_MODES
import com.loveyoursong.app.core.RESTART_THRESHOLD_MS
import com.loveyoursong.app.core.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import kotlin.random.Random

/** Estado observável do player (a posição fica num fluxo separado para não recompor tudo). */
data class PlaybackUiState(
    val track: Track? = null,
    val isPlaying: Boolean = false,
    val buffering: Boolean = false,
    val shuffle: Boolean = false,
    val repeat: String = "off",
    val volume: Int = 85,
    val muted: Boolean = false,
    val durationMs: Long = 0L,
    val hasNext: Boolean = false,
    val hasPrevious: Boolean = false,
    val queueCount: Int = 0,
)

/**
 * Motor de reprodução do app: um único ExoPlayer de processo, fila própria (PlayQueue)
 * com repetição/aleatório, avanço automático pulando músicas ausentes e estado exposto
 * por StateFlow. O PlaybackService (MediaSessionService) usa o mesmo player.
 */
class PlaybackEngine(context: Context, private val scope: CoroutineScope) {

    sealed interface Event
    data class ErrorEvent(val code: String) : Event
    data class MissingEvent(val name: String) : Event
    data class PlaybackStartedEvent(val autoplay: Boolean) : Event

    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                .build(),
            true // foco de áudio automático
        )
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_LOCAL)
        .build()

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state

    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position

    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 32)
    val events: SharedFlow<Event> = _events

    var onSettingsChanged: (() -> Unit)? = null

    private val knownTracks = HashMap<String, Track>()
    private var queue: PlayQueue? = null
    private var currentKey: String? = null
    private var currentTrack: Track? = null

    private var shuffleSetting = false
    private var repeatSetting = "off"
    private var volumeValue = 85
    private var muted = false
    private var knownDurationMs = 0L
    private val rng = Random.Default

    init {
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                when (playbackState) {
                    Player.STATE_READY -> {
                        val d = player.duration
                        if (d > 0 && d != C.TIME_UNSET) knownDurationMs = d
                    }
                    Player.STATE_ENDED -> handleEnded()
                    else -> Unit
                }
                publish()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                publish()
            }

            override fun onPlayerError(error: PlaybackException) {
                publish()
                _events.tryEmit(ErrorEvent(error.errorCodeName))
            }
        })

        scope.launch {
            while (isActive) {
                delay(100)
                if (player.isPlaying) {
                    val pos = player.currentPosition
                    if (pos >= 0 && pos != _position.value) _position.value = pos
                }
            }
        }
    }

    // -- registro de faixas ---------------------------------------------------

    /** Registra faixas conhecidas (biblioteca, playlists, externas) para a fila resolver caminhos. */
    fun register(tracks: Iterable<Track>) {
        for (track in tracks) knownTracks[track.key] = track
    }

    // -- controles de fila ----------------------------------------------------

    /** Toca uma lista de faixas (na ordem dada) começando por `startPath`. */
    fun playTracks(tracks: List<Track>, startPath: String?) {
        if (tracks.isEmpty()) return
        register(tracks)
        val keys = tracks.map { it.key }
        val wanted = startPath?.let { PathTools.normalizeKey(it) }
        val start = keys.indexOf(wanted).takeIf { it >= 0 } ?: 0
        queue = PlayQueue(keys, start, shuffle = shuffleSetting, repeat = repeatSetting, rng = rng)
        val key = queue?.current ?: return
        currentKey = key
        loadKey(key, autoplay = true)
        publish()
    }

    /** Prepara a última faixa sem tocar (restauração ao abrir o app). */
    fun restorePrepared(track: Track, shuffle: Boolean, repeat: String, volume: Int) {
        register(listOf(track))
        shuffleSetting = shuffle
        repeatSetting = if (repeat in REPEAT_MODES) repeat else "off"
        volumeValue = volume.coerceIn(0, 100)
        muted = false
        applyVolume()
        queue = PlayQueue(listOf(track.key), 0, shuffle = shuffleSetting, repeat = repeatSetting, rng = rng)
        currentKey = track.key
        loadKey(track.key, autoplay = false, announce = false)
        publish()
    }

    /** Aplica ajustes guardados sem tocar nada. */
    fun applySettings(shuffle: Boolean, repeat: String, volume: Int) {
        shuffleSetting = shuffle
        repeatSetting = if (repeat in REPEAT_MODES) repeat else "off"
        volumeValue = volume.coerceIn(0, 100)
        applyVolume()
        queue?.setShuffle(shuffleSetting)
        queue?.setRepeat(repeatSetting)
        publish()
    }

    /** Troca a faixa atual por outra equivalente (ex.: externa reconhecida na biblioteca). */
    fun adoptTrack(track: Track) {
        register(listOf(track))
        knownTracks[track.key] = track
        currentKey = track.key
        currentTrack = track
        if (track.durationMs > 0) knownDurationMs = maxOf(knownDurationMs, track.durationMs)
        publish()
    }

    val currentKeyOrNull: String? get() = currentKey

    fun hasNext(): Boolean = queue?.hasNext() ?: false
    fun hasPrevious(): Boolean = queue?.hasPrevious() ?: false

    fun togglePlayPause() {
        val key = currentKey ?: return
        if (player.playbackState == Player.STATE_IDLE) {
            loadKey(key, autoplay = true)
            return
        }
        if (player.playWhenReady && player.playbackState != Player.STATE_ENDED) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0)
                _position.value = 0
            }
            player.play()
            _events.tryEmit(PlaybackStartedEvent(autoplay = true))
        }
    }

    fun pause() {
        player.pause()
        publish()
    }

    fun stop() {
        stopInternal()
        publish()
    }

    private fun stopInternal() {
        player.pause()
        player.stop()
        _position.value = 0
    }

    /** Próxima; `manual = true` ignora a repetição de uma música. */
    fun next(manual: Boolean = true) {
        val q = queue ?: return
        val nextKey = q.next(manual = manual) ?: return
        if (nextKey == currentKey) {
            seekTo(0)
            player.play()
            return
        }
        currentKey = nextKey
        loadKey(nextKey, autoplay = true)
        publish()
    }

    fun previous() {
        val q = queue ?: return
        if (_position.value > RESTART_THRESHOLD_MS) {
            seekTo(0)
            return
        }
        val previousKey = q.previous()
        if (previousKey == null) {
            seekTo(0)
            return
        }
        currentKey = previousKey
        loadKey(previousKey, autoplay = player.playWhenReady || player.isPlaying)
        publish()
    }

    private fun handleEnded() {
        val q = queue ?: run {
            stopInternal()
            return
        }
        val nextKey = q.next(manual = false)
        if (nextKey == null) {
            // Fim da fila com repetição desligada: para no início da última música.
            _position.value = 0
            player.seekTo(0)
            player.playWhenReady = false
            return
        }
        if (nextKey == currentKey) {
            // Repetir uma música.
            _position.value = 0
            player.seekTo(0)
            player.play()
            return
        }
        currentKey = nextKey
        loadKey(nextKey, autoplay = true)
    }

    // -- posição, volume, modos ----------------------------------------------

    fun seekTo(positionMs: Long) {
        val duration = effectiveDuration()
        val max = if (duration > 0) duration else Long.MAX_VALUE
        val target = positionMs.coerceIn(0L, max)
        player.seekTo(target)
        _position.value = target
        publish()
    }

    fun seekBy(deltaMs: Long) {
        seekTo(_position.value + deltaMs)
    }

    fun setVolume(volume: Int) {
        val clamped = volume.coerceIn(0, 100)
        volumeValue = clamped
        if (clamped > 0) muted = false
        applyVolume()
        publish()
        onSettingsChanged?.invoke()
    }

    fun toggleMute() {
        muted = !muted
        applyVolume()
        publish()
    }

    fun cycleRepeat(): String {
        repeatSetting = when (repeatSetting) {
            "off" -> "all"
            "all" -> "one"
            else -> "off"
        }
        queue?.setRepeat(repeatSetting)
        publish()
        onSettingsChanged?.invoke()
        return repeatSetting
    }

    fun toggleShuffle(): Boolean {
        shuffleSetting = !shuffleSetting
        queue?.setShuffle(shuffleSetting)
        publish()
        onSettingsChanged?.invoke()
        return shuffleSetting
    }

    fun effectiveDuration(): Long {
        val d = player.duration
        if (d > 0 && d != C.TIME_UNSET) return d
        val trackDur = currentTrack?.durationMs ?: 0L
        return if (trackDur > 0) trackDur else knownDurationMs
    }

    private fun applyVolume() {
        player.volume = if (muted) 0f else volumeValue / 100f
    }

    // -- carregamento ---------------------------------------------------------

    private fun loadKey(key: String, autoplay: Boolean, announce: Boolean = true, depth: Int = 0) {
        val track = knownTracks[key]
        if (track == null) {
            _events.tryEmit(MissingEvent(PathTools.fileName(key)))
            if (autoplay && depth < 500) {
                val fallback = queue?.next(manual = true)
                if (fallback != null && fallback != key) {
                    currentKey = fallback
                    loadKey(fallback, autoplay = true, announce = announce, depth = depth + 1)
                } else {
                    currentKey = null
                    currentTrack = null
                    stopInternal()
                }
            } else {
                currentKey = null
                currentTrack = null
            }
            publish()
            return
        }

        currentKey = key
        currentTrack = track
        knownDurationMs = track.durationMs.coerceAtLeast(0L)
        _position.value = 0

        val uri = if (PathTools.isContentUri(track.path)) Uri.parse(track.path) else Uri.fromFile(File(track.path))
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist.ifBlank { null })
            .setAlbumTitle(track.album.ifBlank { null })
            .build()
        val item = MediaItem.Builder()
            .setUri(uri)
            .setMediaMetadata(metadata)
            .build()

        player.setMediaItem(item)
        player.prepare()
        player.playWhenReady = autoplay
        if (autoplay) _events.tryEmit(PlaybackStartedEvent(autoplay = true))
        publish()
    }

    private fun publish() {
        val q = queue
        val duration = effectiveDuration()
        if (duration > 0) knownDurationMs = duration
        _state.update {
            PlaybackUiState(
                track = currentTrack,
                isPlaying = player.isPlaying,
                buffering = player.playbackState == Player.STATE_BUFFERING,
                shuffle = shuffleSetting,
                repeat = repeatSetting,
                volume = volumeValue,
                muted = muted,
                durationMs = knownDurationMs,
                hasNext = q?.hasNext() ?: false,
                hasPrevious = q?.hasPrevious() ?: false,
                queueCount = q?.count ?: 0,
            )
        }
    }
}
