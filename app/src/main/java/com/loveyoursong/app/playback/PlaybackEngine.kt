package com.loveyoursong.app.playback

import android.content.Context
import android.net.Uri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.loveyoursong.app.core.PlayQueue
import com.loveyoursong.app.core.PathTools
import com.loveyoursong.app.core.REPEAT_MODES
import com.loveyoursong.app.core.RESTART_THRESHOLD_MS
import com.loveyoursong.app.core.Track
import com.loveyoursong.app.core.replayGainFactor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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
    val speed: Float = 1f,
    val skipSilence: Boolean = false,
    val loopStartMs: Long? = null,
    val loopEndMs: Long? = null,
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
    data class TrackStartedEvent(val key: String) : Event
    data class SleepTimerFiredEvent(val atTrackEnd: Boolean) : Event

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

    /** Ferramentas de áudio: velocidade, pular silêncio e repetição A–B. */
    private val _effects = MutableStateFlow(EffectsState())
    val effects: StateFlow<EffectsState> = _effects

    /** Fila efetiva de reprodução, já resolvida em faixas (para a tela da fila). */
    private val _queue = MutableStateFlow<List<Track>>(emptyList())
    val queue: StateFlow<List<Track>> = _queue

    private val _events = MutableSharedFlow<Event>(extraBufferCapacity = 32)
    val events: SharedFlow<Event> = _events

    var onSettingsChanged: (() -> Unit)? = null

    /** Quando true, pausa ao terminar a faixa atual em vez de avançar (timer "fim da faixa"). */
    var stopAtEndOnce: Boolean = false

    private val knownTracks = HashMap<String, Track>()
    private var playQueue: PlayQueue? = null
    private var currentKey: String? = null
    private var currentTrack: Track? = null

    private var shuffleSetting = false
    private var repeatSetting = "off"
    private var volumeValue = 85
    private var muted = false
    private var speedSetting = 1f
    private var skipSilenceSetting = false
    private var loopStartMs: Long? = null
    private var loopEndMs: Long? = null
    private var trackGainFactor = 1f
    private var fadeMultiplier = 1f
    private var fadeJob: Job? = null
    private var pauseRequested = false
    private var knownDurationMs = 0L
    private val rng = Random.Default

    data class EffectsState(
        val speed: Float = 1f,
        val skipSilence: Boolean = false,
        val loopStartMs: Long? = null,
        val loopEndMs: Long? = null,
    )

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
                    val end = loopEndMs
                    val start = loopStartMs
                    if (end != null && start != null && pos >= end) {
                        player.seekTo(start)
                        _position.value = start
                    } else if (pos >= 0 && pos != _position.value) {
                        _position.value = pos
                    }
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
        playQueue = PlayQueue(keys, start, shuffle = shuffleSetting, repeat = repeatSetting, rng = rng)
        resetLoop()
        val key = playQueue?.current ?: return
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
        playQueue = PlayQueue(listOf(track.key), 0, shuffle = shuffleSetting, repeat = repeatSetting, rng = rng)
        currentKey = track.key
        resetLoop()
        loadKey(track.key, autoplay = false, announce = false)
        publish()
    }

    /** Aplica ajustes guardados sem tocar nada. */
    @androidx.annotation.OptIn(UnstableApi::class)
    fun applySettings(shuffle: Boolean, repeat: String, volume: Int, speed: Float = 1f, skipSilence: Boolean = false) {
        shuffleSetting = shuffle
        repeatSetting = if (repeat in REPEAT_MODES) repeat else "off"
        volumeValue = volume.coerceIn(0, 100)
        speedSetting = if (speed.isNaN()) 1f else speed.coerceIn(0.5f, 2f)
        skipSilenceSetting = skipSilence
        runCatching { player.setPlaybackSpeed(speedSetting) }
        runCatching { player.setSkipSilenceEnabled(skipSilenceSetting) }
        applyVolume()
        playQueue?.setShuffle(shuffleSetting)
        playQueue?.setRepeat(repeatSetting)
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

    fun hasNext(): Boolean = playQueue?.hasNext() ?: false
    fun hasPrevious(): Boolean = playQueue?.hasPrevious() ?: false

    fun togglePlayPause() {
        val key = currentKey ?: return
        if (player.playbackState == Player.STATE_IDLE) {
            loadKey(key, autoplay = true)
            return
        }
        if (player.playWhenReady && !pauseRequested && player.playbackState != Player.STATE_ENDED) {
            pauseWithFade()
        } else {
            pauseRequested = false
            if (player.playbackState == Player.STATE_ENDED) {
                player.seekTo(0)
                _position.value = 0
            }
            fadeJob?.cancel()
            fadeMultiplier = 0f
            applyVolume()
            player.play()
            _events.tryEmit(PlaybackStartedEvent(autoplay = true))
            fadeTo(1f, 200L)
        }
    }

    fun pause() {
        fadeJob?.cancel()
        pauseRequested = false
        fadeMultiplier = 1f
        applyVolume()
        player.pause()
        publish()
    }

    /** Fade-out suave seguido de pausa (usado pelo timer para dormir). */
    fun fadeOutAndPause(durationMs: Long = 2200L, onFaded: (() -> Unit)? = null) {
        fadeJob?.cancel()
        pauseRequested = true
        fadeJob = scope.launch {
            val start = fadeMultiplier.coerceAtLeast(0.01f)
            val steps = 22
            for (i in 1..steps) {
                fadeMultiplier = (start * (1f - i.toFloat() / steps)).coerceIn(0f, 1f)
                applyVolume()
                delay((durationMs / steps).coerceAtLeast(10L))
            }
            player.pause()
            player.playWhenReady = false
            pauseRequested = false
            fadeMultiplier = 1f
            applyVolume()
            publish()
            onFaded?.invoke()
        }
    }

    private fun pauseWithFade() {
        fadeJob?.cancel()
        pauseRequested = true
        fadeJob = scope.launch {
            val start = fadeMultiplier.coerceAtLeast(0.01f)
            val steps = 6
            for (i in 1..steps) {
                fadeMultiplier = (start * (1f - i.toFloat() / steps)).coerceIn(0f, 1f)
                applyVolume()
                delay(22)
            }
            if (!pauseRequested) return@launch
            player.pause()
            pauseRequested = false
            fadeMultiplier = 1f
            applyVolume()
            publish()
        }
    }

    private fun fadeTo(target: Float, durationMs: Long) {
        fadeJob?.cancel()
        fadeJob = scope.launch {
            if (target < 1f) return@launch
            val start = fadeMultiplier
            val steps = 8
            for (i in 1..steps) {
                fadeMultiplier = start + (target - start) * (i.toFloat() / steps)
                applyVolume()
                delay((durationMs / steps).coerceAtLeast(10L))
            }
            fadeMultiplier = target
            applyVolume()
            if (target >= 1f) publish()
        }
    }

    fun stop() {
        fadeJob?.cancel()
        fadeMultiplier = 1f
        applyVolume()
        stopInternal()
        publish()
    }

    private fun stopInternal() {
        player.pause()
        player.stop()
        _position.value = 0
        resetLoop()
    }

    /** Próxima; `manual = true` ignora a repetição de uma música. */
    fun next(manual: Boolean = true) {
        val q = playQueue ?: return
        val nextKey = q.next(manual = manual) ?: return
        if (nextKey == currentKey) {
            seekTo(0)
            player.play()
            return
        }
        currentKey = nextKey
        resetLoop()
        loadKey(nextKey, autoplay = true)
        publish()
    }

    fun previous() {
        val q = playQueue ?: return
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
        resetLoop()
        loadKey(previousKey, autoplay = player.playWhenReady || player.isPlaying)
        publish()
    }

    // -- edição da fila -------------------------------------------------------

    /** Toca imediatamente a faixa escolhida na fila. */
    fun jumpToQueueKey(key: String) {
        val q = playQueue ?: return
        if (!q.select(key)) return
        val track = knownTracks[key] ?: return
        if (key == currentKey) {
            if (player.playbackState == Player.STATE_ENDED) seekTo(0)
            pauseRequested = false
            fadeJob?.cancel()
            fadeMultiplier = 0f
            applyVolume()
            player.play()
            fadeTo(1f, 200L)
            publish()
            return
        }
        register(listOf(track))
        currentKey = key
        resetLoop()
        loadKey(key, autoplay = true)
        publish()
    }

    /** Move uma faixa na fila (delta -1 sobe, +1 desce). */
    fun moveQueueItem(key: String, delta: Int): Boolean {
        val q = playQueue ?: return false
        val moved = q.moveKeyBy(key, delta)
        if (moved) publish()
        return moved
    }

    /** Remove uma faixa da fila (a faixa atual não pode ser removida). */
    fun removeQueueItem(key: String): Boolean {
        val q = playQueue ?: return false
        if (key == currentKey) return false
        val removed = q.removeKey(key)
        if (removed) publish()
        return removed
    }

    /** Enfileira faixas logo depois da atual. Devolve quantas foram adicionadas. */
    fun addToQueueNext(tracks: List<Track>): Int {
        if (tracks.isEmpty()) return 0
        register(tracks)
        val q = playQueue
        if (q == null || currentKey == null) {
            playTracks(tracks, tracks.first().path)
            return tracks.size
        }
        var added = 0
        for (track in tracks.asReversed()) {
            if (q.addNext(track.key)) added++
        }
        if (added > 0) publish()
        return added
    }

    private fun handleEnded() {
        if (stopAtEndOnce) {
            stopAtEndOnce = false
            player.pause()
            player.playWhenReady = false
            _events.tryEmit(SleepTimerFiredEvent(atTrackEnd = true))
            publish()
            return
        }
        val q = playQueue ?: run {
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
        resetLoop()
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
        playQueue?.setRepeat(repeatSetting)
        publish()
        onSettingsChanged?.invoke()
        return repeatSetting
    }

    fun toggleShuffle(): Boolean {
        shuffleSetting = !shuffleSetting
        playQueue?.setShuffle(shuffleSetting)
        publish()
        onSettingsChanged?.invoke()
        return shuffleSetting
    }

    fun setShuffle(enabled: Boolean) {
        if (shuffleSetting != enabled) toggleShuffle()
    }

    /** Velocidade de reprodução (0,5× a 2,0×). */
    fun setPlaybackSpeed(speed: Float) {
        val clamped = if (speed.isNaN()) 1f else speed.coerceIn(0.5f, 2f)
        if (clamped == speedSetting) return
        speedSetting = clamped
        runCatching { player.setPlaybackSpeed(clamped) }
        publish()
        onSettingsChanged?.invoke()
    }

    /** Pula trechos de silêncio (quando o formato/decodificador permite). */
    @androidx.annotation.OptIn(UnstableApi::class)
    fun setSkipSilence(enabled: Boolean) {
        if (skipSilenceSetting == enabled) return
        skipSilenceSetting = enabled
        runCatching { player.setSkipSilenceEnabled(enabled) }
        publish()
        onSettingsChanged?.invoke()
    }

    // -- repetição A–B --------------------------------------------------------

    /** Marca o ponto A (posição atual) e limpa o B. */
    fun markLoopPointA() {
        loopStartMs = _position.value.coerceAtLeast(0L)
        loopEndMs = null
        publishEffects()
    }

    /** Marca o ponto B; precisa estar pelo menos 0,5 s depois de A. */
    fun markLoopPointB(): Boolean {
        val start = loopStartMs ?: return false
        val pos = _position.value.coerceAtLeast(0L)
        if (pos <= start + 500L) return false
        loopEndMs = pos
        if (_position.value > pos) seekTo(start)
        publishEffects()
        if (player.isPlaying && _position.value < start) seekTo(start)
        return true
    }

    fun clearLoop() {
        if (loopStartMs == null && loopEndMs == null) return
        resetLoop()
        publishEffects()
    }

    private fun resetLoop() {
        loopStartMs = null
        loopEndMs = null
    }

    private fun publishEffects() {
        _effects.value = EffectsState(speedSetting, skipSilenceSetting, loopStartMs, loopEndMs)
        publish()
    }

    /** Aplica um ganho ReplayGain em dB (null desliga; ganhos positivos são limitados a 0 dB). */
    fun setReplayGainDb(gainDb: Float?) {
        trackGainFactor = replayGainFactor(gainDb)
        applyVolume()
    }

    fun effectiveDuration(): Long {
        val d = player.duration
        if (d > 0 && d != C.TIME_UNSET) return d
        val trackDur = currentTrack?.durationMs ?: 0L
        return if (trackDur > 0) trackDur else knownDurationMs
    }

    private fun applyVolume() {
        val base = if (muted) 0f else (volumeValue / 100f) * trackGainFactor * fadeMultiplier.coerceIn(0f, 1f)
        player.volume = base.coerceIn(0f, 1f)
    }

    // -- carregamento ---------------------------------------------------------

    private fun loadKey(key: String, autoplay: Boolean, announce: Boolean = true, depth: Int = 0) {
        val track = knownTracks[key]
        if (track == null) {
            _events.tryEmit(MissingEvent(PathTools.fileName(key)))
            if (autoplay && depth < 500) {
                val fallback = playQueue?.next(manual = true)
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
        fadeJob?.cancel()
        pauseRequested = false
        fadeMultiplier = 1f
        applyVolume()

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
        player.setPlaybackSpeed(speedSetting)
        player.playWhenReady = autoplay
        if (autoplay) {
            _events.tryEmit(PlaybackStartedEvent(autoplay = true))
            _events.tryEmit(TrackStartedEvent(key))
        }
        publish()
    }

    private fun publish() {
        val q = playQueue
        val duration = effectiveDuration()
        if (duration > 0) knownDurationMs = duration
        val queueItems = q?.orderedItems()?.mapNotNull { knownTracks[it] } ?: emptyList()
        _queue.value = queueItems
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
                speed = speedSetting,
                skipSilence = skipSilenceSetting,
                loopStartMs = loopStartMs,
                loopEndMs = loopEndMs,
            )
        }
        _effects.value = EffectsState(speedSetting, skipSilenceSetting, loopStartMs, loopEndMs)
    }
}
