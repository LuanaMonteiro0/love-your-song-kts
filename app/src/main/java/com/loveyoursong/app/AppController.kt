package com.loveyoursong.app

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.loveyoursong.app.core.AlbumGroup
import com.loveyoursong.app.core.FilterMode
import com.loveyoursong.app.core.LrcParser
import com.loveyoursong.app.core.Lyrics
import com.loveyoursong.app.core.MAX_OFFSET_MS
import com.loveyoursong.app.core.MIN_OFFSET_MS
import com.loveyoursong.app.core.MetadataFields
import com.loveyoursong.app.core.MetadataWriteException
import com.loveyoursong.app.core.MetadataWriter
import com.loveyoursong.app.core.PathTools
import com.loveyoursong.app.core.Playlist
import com.loveyoursong.app.core.SortMode
import com.loveyoursong.app.core.Store
import com.loveyoursong.app.core.Track
import com.loveyoursong.app.core.compareNatural
import com.loveyoursong.app.core.filterTracks
import com.loveyoursong.app.core.findSameMusic
import com.loveyoursong.app.core.groupTracksByAlbum
import com.loveyoursong.app.core.isSupportedAudio
import com.loveyoursong.app.core.isUnknownArtist
import com.loveyoursong.app.core.sortTracks
import com.loveyoursong.app.core.splitArtistTitle
import com.loveyoursong.app.data.CoverRepository
import com.loveyoursong.app.data.FolderScanner
import com.loveyoursong.app.data.LyricsRepository
import com.loveyoursong.app.data.MetadataReader
import com.loveyoursong.app.data.ReplayGainReader
import com.loveyoursong.app.playback.EqualizerController
import com.loveyoursong.app.playback.PlaybackEngine
import com.loveyoursong.app.playback.PlaybackService
import com.loveyoursong.app.system.PlayerWidgets
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class NavSection { NOW_PLAYING, LIBRARY, ALBUMS, FAVORITES, FOLDER, PLAYLIST, RECENT, TOP_PLAYED }

data class NavTarget(
    val section: NavSection = NavSection.LIBRARY,
    val folder: String? = null,
    val playlistId: String? = null,
)

enum class AlbumViewMode { TRACKS, ALBUMS, DETAIL }

enum class ToastKind { INFO, SUCCESS, ERROR }

data class ToastMessage(val id: Long, val text: String, val kind: ToastKind)

/**
 * Controlador único do app (um por processo): armazenamento, biblioteca, filtros,
 * playlists, letras, favoritas e reprodução. A Activity e o PlaybackService
 * compartilham esta mesma instância.
 */
class AppController(val app: Application) {

    val store = Store(File(app.filesDir, "store.json"))
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val metadataReader = MetadataReader(app)
    private val scanner = FolderScanner(app)
    val lyricsRepo = LyricsRepository(app)
    val covers = CoverRepository(app)
    val engine = PlaybackEngine(app, scope)

    // Biblioteca
    val tracks = MutableStateFlow<List<Track>>(emptyList())
    private val libraryByKey = HashMap<String, Track>()
    private val externalByKey = HashMap<String, Track>()
    @Volatile
    private var sidecars: Map<String, FolderScanner.Sidecar> = emptyMap()
    private val kindCache = HashMap<String, String>()

    val scanning = MutableStateFlow(false)
    val scanProgress = MutableStateFlow(1f)
    val scanCounts = MutableStateFlow(0 to 0)
    val firstScanDone = MutableStateFlow(false)

    /** Chaves de faixas que têm letra: "synced" (com tempos) ou "plain" (só texto). */
    val lrcStates = MutableStateFlow<Map<String, String>>(emptyMap())
    val favorites = MutableStateFlow<Set<String>>(store.favoriteKeys.toSet())
    val folders = MutableStateFlow(store.folders)
    val playlists = MutableStateFlow(store.playlists)
    val recentKeys = MutableStateFlow(store.recentKeysView)
    val playCounts = MutableStateFlow(store.playCountsView)
    val sortMode = MutableStateFlow(SortMode.fromKey(store.sortMode))
    val eqPreset = MutableStateFlow(store.eqPreset)
    val replayGainEnabled = MutableStateFlow(store.replayGain)

    val equalizer = EqualizerController()
    private val rgCache = HashMap<String, Float?>()

    /** Timer para dormir: instante de término (relógio monotônico) ou pausa no fim da faixa. */
    val sleepTimerEndsAt = MutableStateFlow<Long?>(null)
    val sleepTimerAtTrackEnd = MutableStateFlow(false)
    private var sleepJob: Job? = null

    // Navegação e filtros
    val nav = MutableStateFlow(NavTarget())
    val filterMode = MutableStateFlow(FilterMode.ALL)
    val albumView = MutableStateFlow(AlbumViewMode.TRACKS)
    val selectedAlbumKey = MutableStateFlow<String?>(null)
    val searchQuery = MutableStateFlow("")

    /** Modo handsfree: mantém a tela acesa enquanto o app está em primeiro plano. */
    val handsFree = MutableStateFlow(store.handsFree)
    private var returnNav = NavTarget()

    // Letra da faixa atual
    val currentLyrics = MutableStateFlow<Lyrics?>(null)
    val currentLyricsKind = MutableStateFlow("none")
    val currentLrcSource = MutableStateFlow("")
    val currentLrcIsCustom = MutableStateFlow(false)
    val lyricsOffset = MutableStateFlow(0)

    private val _toasts = MutableSharedFlow<ToastMessage>(extraBufferCapacity = 32)
    val toasts: SharedFlow<ToastMessage> = _toasts
    private var toastSeq = 0L

    private var saveJob: Job? = null
    private var scanJob: Job? = null
    private var restoredLastTrack = false
    private var started = false

    init {
        engine.onSettingsChanged = {
            val st = engine.state.value
            store.volume = st.volume
            store.shuffle = st.shuffle
            store.repeat = st.repeat
            store.playbackSpeed = st.speed
            store.skipSilence = st.skipSilence
            saveSoon()
        }
        engine.applySettings(
            store.shuffle,
            store.repeat,
            store.volume,
            store.playbackSpeed,
            store.skipSilence,
        )

        scope.launch {
            engine.events.collect { event ->
                when (event) {
                    is PlaybackEngine.ErrorEvent -> toast("Não foi possível tocar esta música.", ToastKind.ERROR)
                    is PlaybackEngine.MissingEvent -> toast("Arquivo não encontrado: \"${event.name}\".", ToastKind.ERROR)
                    is PlaybackEngine.PlaybackStartedEvent -> {
                        ensurePlaybackService()
                        attachEqualizer()
                    }
                    is PlaybackEngine.TrackStartedEvent -> recordPlay(event.key)
                    is PlaybackEngine.SleepTimerFiredEvent -> {
                        if (event.atTrackEnd) {
                            sleepTimerAtTrackEnd.value = false
                            toast("Reprodução pausada no fim da faixa.", ToastKind.INFO)
                        }
                    }
                }
            }
        }

        scope.launch {
            var lastKey: String? = null
            var lastWidgetKey: String? = "unset"
            var lastWidgetPlaying: Boolean? = null
            engine.state.collect { st ->
                val track = st.track
                val key = track?.key
                if (key != lastKey) {
                    lastKey = key
                    if (track != null) {
                        store.lastTrack = track.path
                        saveSoon()
                    }
                    refreshCurrentLyrics()
                    applyReplayGainFor(track)
                }
                if (st.isPlaying) attachEqualizer()
                if (key != lastWidgetKey || st.isPlaying != lastWidgetPlaying) {
                    lastWidgetKey = key
                    lastWidgetPlaying = st.isPlaying
                    PlayerWidgets.requestUpdate(app, this@AppController)
                }
            }
        }
    }

    // -- mensagens -----------------------------------------------------------

    fun toast(text: String, kind: ToastKind = ToastKind.INFO) {
        _toasts.tryEmit(ToastMessage(toastSeq++, text, kind))
    }

    private fun ensurePlaybackService() {
        runCatching { app.startService(Intent(app, PlaybackService::class.java)) }
    }

    // -- inicialização e varredura -------------------------------------------

    fun start() {
        if (started) return
        started = true

        // 1) Mostra instantaneamente a biblioteca guardada no cache da última varredura.
        val cached = store.scanCacheView.values
            .filter { track -> isSupportedAudio(track.path) && store.folders.any { PathTools.isUnder(track.path, it) } }
            .let { sortTracks(it, SortMode.TITLE_ASC) }
        if (cached.isNotEmpty()) {
            applyTracks(cached)
            maybeRestoreLastTrack(scanFinished = false)
        }

        if (store.folders.isEmpty()) {
            firstScanDone.value = true
            return
        }
        startScan()
    }

    fun startScan() {
        if (scanJob?.isActive == true) return
        val folderList = store.folders
        if (folderList.isEmpty()) {
            applyTracks(emptyList())
            lrcStates.value = emptyMap()
            firstScanDone.value = true
            return
        }
        scanning.value = true
        scanProgress.value = 0f
        scanCounts.value = 0 to 0
        scanJob = scope.launch {
            var ok = false
            try {
                val oldCache = store.scanCacheView
                val result = scanner.scan(
                    folders = folderList,
                    oldCache = oldCache,
                    onProgress = { done, total ->
                        scanCounts.value = done to total
                        scanProgress.value = if (total > 0) done.toFloat() / total else 1f
                    },
                    onFolderError = { folder, _ ->
                        val name = PathTools.folderDisplayName(PathTools.folderKeyOfFolder(folder))
                        toast("Não foi possível ler a pasta \"$name\".", ToastKind.ERROR)
                    },
                )
                sidecars = result.sidecars
                covers.folderCovers = result.folderCovers
                store.setScanCache(result.cache)
                applyTracks(result.tracks)
                recomputeLyricsStates()
                refreshCurrentLyrics()
                maybeRestoreLastTrack(scanFinished = true)
                saveNow()
                toast("Biblioteca atualizada: ${result.tracks.size} músicas.", ToastKind.SUCCESS)
                ok = true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast("Não foi possível analisar a biblioteca: ${e.message ?: "erro desconhecido"}", ToastKind.ERROR)
            } finally {
                if (!ok) maybeRestoreLastTrack(scanFinished = true)
                scanning.value = false
                scanProgress.value = 1f
                firstScanDone.value = true
            }
        }
    }

    private fun maybeRestoreLastTrack(scanFinished: Boolean) {
        if (restoredLastTrack || engine.state.value.track != null) return
        val last = store.lastTrack
        if (last.isEmpty()) {
            restoredLastTrack = true
            return
        }
        val track = libraryByKey[PathTools.normalizeKey(last)]
        if (track != null) {
            engine.restorePrepared(track, store.shuffle, store.repeat, store.volume)
            restoredLastTrack = true
            refreshCurrentLyrics()
            return
        }
        if (scanFinished) restoredLastTrack = true
    }

    private fun applyTracks(list: List<Track>) {
        libraryByKey.clear()
        for (track in list) libraryByKey[track.key] = track
        tracks.value = list
        engine.register(list)

        // Reconcilia a faixa atual (externa → biblioteca, ou atualiza a versão da biblioteca).
        val current = engine.state.value.track ?: return
        val inLibrary = libraryByKey[current.key]
        if (inLibrary != null) {
            if (inLibrary != current) engine.adoptTrack(inLibrary)
            return
        }
        val match = findSameMusic(current, list)
        if (match != null) {
            externalByKey[current.key] = current
            engine.adoptTrack(match)
        }
    }

    // -- letras --------------------------------------------------------------

    private fun kindFor(uri: String, force: Boolean = false): String {
        if (!force) kindCache[uri]?.let { return it }
        val kind = lyricsRepo.kindOf(uri)
        kindCache[uri] = kind
        return kind
    }

    private fun recomputeLyricsStates() {
        val manual = store.lrcMapView
        val out = HashMap<String, String>()
        for (track in tracks.value) {
            val key = track.key
            var state = "none"
            val manualUri = manual[key]
            if (!manualUri.isNullOrEmpty()) state = kindFor(manualUri)
            if (state == "none") {
                val sidecar = sidecars[key]
                if (sidecar != null && sidecar.state != "none") state = sidecar.state
            }
            if (state != "none") out[key] = state
        }
        lrcStates.value = out
    }

    private fun refreshCurrentLyrics() {
        val track = engine.state.value.track
        if (track == null) {
            currentLyrics.value = null
            currentLyricsKind.value = "none"
            currentLrcSource.value = ""
            currentLrcIsCustom.value = false
            lyricsOffset.value = 0
            return
        }
        val manual = store.lrcFor(track.path)
        var lyrics: Lyrics? = null
        var source = ""
        var isCustom = false
        if (manual.isNotEmpty()) {
            val loaded = lyricsRepo.load(manual)
            if (loaded != null && !loaded.isEmpty) {
                lyrics = loaded
                source = manual
                isCustom = true
            }
        }
        if (source.isEmpty()) {
            val sidecar = sidecars[track.key]
            if (sidecar != null) {
                val loaded = lyricsRepo.load(sidecar.uri)
                if (loaded != null && !loaded.isEmpty) {
                    lyrics = loaded
                    source = sidecar.uri
                }
            }
        }
        currentLyrics.value = lyrics
        currentLrcSource.value = source
        currentLrcIsCustom.value = isCustom
        currentLyricsKind.value = if (lyrics == null) "none" else LrcParser.kind(lyrics)
        lyricsOffset.value = store.lyricsOffset(track.path)

        if (lyrics == null) {
            // Sem .lrc manual/lateral: tenta a letra embutida nas etiquetas do áudio (fora da thread principal).
            val wantedKey = track.key
            scope.launch {
                val embedded = withContext(Dispatchers.IO) { lyricsRepo.loadEmbedded(track.path) }
                if (engine.state.value.track?.key != wantedKey) return@launch
                if (currentLyrics.value != null) return@launch
                if (embedded != null && !embedded.isEmpty) {
                    currentLyrics.value = embedded
                    currentLrcSource.value = "tags"
                    currentLrcIsCustom.value = false
                    currentLyricsKind.value = LrcParser.kind(embedded)
                }
            }
        }
    }

    /** Trecho da letra para compartilhar como imagem: verso ativo (ou próximos) / primeiras linhas. */
    fun currentLyricSnippet(): String? {
        val lyrics = currentLyrics.value ?: return null
        if (lyrics.isEmpty) return null
        if (currentLyricsKind.value == "synced" && lyrics.timedCount > 0) {
            val pos = engine.position.value + lyricsOffset.value
            val idx = lyrics.activeIndex(pos)
            if (idx >= 0) {
                val lines = ArrayList<String>()
                val active = lyrics.lines.getOrNull(idx)?.text?.trim().orEmpty()
                if (active.isNotEmpty()) lines.add(active)
                for (i in idx + 1 until lyrics.lines.size) {
                    val line = lyrics.lines[i]
                    if (line.startMs == null) continue
                    val text = line.text.trim()
                    if (text.isEmpty()) continue
                    lines.add(text)
                    if (lines.size >= 3) break
                }
                if (lines.isNotEmpty()) return lines.joinToString("\n")
            }
            val first = lyrics.lines.firstOrNull { it.startMs != null && it.text.isNotBlank() }?.text?.trim()
            if (!first.isNullOrEmpty()) return first
        }
        val plain = lyrics.lines.asSequence()
            .map { it.text.trim() }
            .filter { it.isNotEmpty() }
            .take(5)
            .toList()
        return plain.joinToString("\n").ifBlank { null }
    }

    /** Associa um arquivo `.lrc` escolhido pelo usuário à faixa atual (tem prioridade sobre o lateral). */
    fun associateLrc(uri: String) {
        val track = engine.state.value.track ?: return
        runCatching {
            app.contentResolver.takePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val lyrics = lyricsRepo.load(uri)
        if (lyrics == null || lyrics.isEmpty) {
            toast("Não foi possível ler a letra selecionada.", ToastKind.ERROR)
            return
        }
        store.setLrc(track.path, uri)
        kindCache[PathTools.absolutePath(uri)] = LrcParser.kind(lyrics)
        recomputeLyricsStates()
        refreshCurrentLyrics()
        saveSoon()
        toast("Letra associada.", ToastKind.SUCCESS)
    }

    /** Remove a letra personalizada (volta a usar a `.lrc` da pasta, se houver). */
    fun clearLrc() {
        val track = engine.state.value.track ?: return
        if (!currentLrcIsCustom.value) return
        store.setLrc(track.path, null)
        store.setLyricsOffset(track.path, 0)
        recomputeLyricsStates()
        refreshCurrentLyrics()
        saveSoon()
        toast("Letra personalizada removida.", ToastKind.INFO)
    }

    fun adjustLyricsOffset(deltaMs: Int) {
        val track = engine.state.value.track ?: return
        val before = store.lyricsOffset(track.path)
        val after = (before + deltaMs).coerceIn(MIN_OFFSET_MS, MAX_OFFSET_MS)
        if (after == before) return
        store.setLyricsOffset(track.path, after)
        lyricsOffset.value = after
        saveSoon()
    }

    fun resetLyricsOffset() {
        val track = engine.state.value.track ?: return
        if (store.lyricsOffset(track.path) == 0) return
        store.setLyricsOffset(track.path, 0)
        lyricsOffset.value = 0
        saveSoon()
    }

    // -- navegação -----------------------------------------------------------

    private fun clearAlbumDetail() {
        selectedAlbumKey.value = null
    }

    fun goLibrary() {
        nav.value = NavTarget(NavSection.LIBRARY)
        filterMode.value = FilterMode.ALL
        albumView.value = AlbumViewMode.TRACKS
        clearAlbumDetail()
    }

    fun goAlbums() {
        nav.value = NavTarget(NavSection.ALBUMS)
        filterMode.value = FilterMode.ALL
        albumView.value = AlbumViewMode.ALBUMS
        clearAlbumDetail()
    }

    fun goFavorites() {
        nav.value = NavTarget(NavSection.FAVORITES)
        filterMode.value = FilterMode.FAVORITES
        albumView.value = AlbumViewMode.TRACKS
        clearAlbumDetail()
    }

    fun goRecent() {
        nav.value = NavTarget(NavSection.RECENT)
        filterMode.value = FilterMode.ALL
        albumView.value = AlbumViewMode.TRACKS
        clearAlbumDetail()
    }

    fun goTopPlayed() {
        nav.value = NavTarget(NavSection.TOP_PLAYED)
        filterMode.value = FilterMode.ALL
        albumView.value = AlbumViewMode.TRACKS
        clearAlbumDetail()
    }

    fun goFolder(folder: String) {
        nav.value = NavTarget(NavSection.FOLDER, folder = folder)
        albumView.value = AlbumViewMode.TRACKS
        clearAlbumDetail()
    }

    fun goPlaylist(playlistId: String) {
        nav.value = NavTarget(NavSection.PLAYLIST, playlistId = playlistId)
        albumView.value = AlbumViewMode.TRACKS
        clearAlbumDetail()
    }

    fun goNowPlaying() {
        if (engine.state.value.track == null) return
        if (nav.value.section != NavSection.NOW_PLAYING) {
            returnNav = nav.value
            nav.value = NavTarget(NavSection.NOW_PLAYING)
        }
    }

    fun closeNowPlaying() {
        if (nav.value.section == NavSection.NOW_PLAYING) nav.value = returnNav
    }

    fun setFilter(mode: FilterMode) {
        filterMode.value = mode
        when (nav.value.section) {
            NavSection.LIBRARY -> if (mode == FilterMode.FAVORITES) nav.value = NavTarget(NavSection.FAVORITES)
            NavSection.FAVORITES -> if (mode != FilterMode.FAVORITES) nav.value = NavTarget(NavSection.LIBRARY)
            else -> Unit
        }
    }

    fun setAlbumView(mode: AlbumViewMode) {
        if (albumView.value == mode) return
        selectedAlbumKey.value = null
        albumView.value = mode
    }

    fun toggleFolderAlbumView() {
        selectedAlbumKey.value = null
        albumView.value = if (albumView.value == AlbumViewMode.TRACKS) AlbumViewMode.ALBUMS else AlbumViewMode.TRACKS
    }

    fun openAlbum(key: String) {
        if (key.isEmpty()) return
        selectedAlbumKey.value = key
        albumView.value = AlbumViewMode.DETAIL
    }

    fun closeAlbum() {
        selectedAlbumKey.value = null
        albumView.value = AlbumViewMode.ALBUMS
    }

    // -- consultas e listas --------------------------------------------------

    fun activeFolder(): String? = if (nav.value.section == NavSection.FOLDER) nav.value.folder else null

    /** Faixas tocadas recentemente (mais recente primeiro), resolvidas para a biblioteca. */
    fun recentTracks(): List<Track> = recentKeys.value.mapNotNull { key -> libraryByKey[key] ?: externalByKey[key] }

    /** Faixas mais tocadas, da mais para a menos tocada. */
    fun mostPlayedTracks(): List<Track> = playCounts.value.entries
        .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
        .mapNotNull { entry -> libraryByKey[entry.key] ?: externalByKey[entry.key] }

    private fun recordPlay(key: String) {
        store.recordPlay(key)
        recentKeys.value = store.recentKeysView
        playCounts.value = store.playCountsView
        saveSoon()
    }

    fun visibleTracks(): List<Track> {
        return when (nav.value.section) {
            NavSection.RECENT -> filterTracks(
                tracks = recentTracks(),
                folder = null,
                filter = filterMode.value,
                favoriteKeys = favorites.value,
                lrcStates = lrcStates.value,
                query = searchQuery.value,
            )
            NavSection.TOP_PLAYED -> filterTracks(
                tracks = mostPlayedTracks(),
                folder = null,
                filter = filterMode.value,
                favoriteKeys = favorites.value,
                lrcStates = lrcStates.value,
                query = searchQuery.value,
            )
            NavSection.PLAYLIST -> filterTracks(
                tracks = tracks.value,
                folder = null,
                filter = filterMode.value,
                favoriteKeys = favorites.value,
                lrcStates = lrcStates.value,
                query = searchQuery.value,
            )
            else -> sortedLibraryTracks(activeFolder(), searchQuery.value)
        }
    }

    private var allAlbumsSource: List<Track>? = null
    private var allAlbumsCache: List<AlbumGroup> = emptyList()

    /** Álbuns da biblioteca inteira, em cache enquanto a lista de faixas não muda. */
    fun allAlbums(): List<AlbumGroup> {
        val source = tracks.value
        if (allAlbumsSource === source) return allAlbumsCache
        val result = groupTracksByAlbum(source)
        allAlbumsSource = source
        allAlbumsCache = result
        return result
    }

    private var scopedTracksSource: List<Track>? = null
    private var scopedTracksFolder: String? = null
    private var scopedTracksCache: List<Track> = emptyList()

    /** Faixas da pasta informada (ou da biblioteca inteira), em cache enquanto nada muda. */
    fun scopeTracksFor(folder: String?): List<Track> {
        val source = tracks.value
        if (scopedTracksSource === source && scopedTracksFolder == folder) return scopedTracksCache
        val parentKey = folder?.let { PathTools.folderKeyOfFolder(it) }
        val result = if (parentKey == null) source
        else source.filter { PathTools.folderContains(parentKey, it.folder) }
        scopedTracksSource = source
        scopedTracksFolder = folder
        scopedTracksCache = result
        return result
    }

    private var scopedAlbumsTracks: List<Track>? = null
    private var scopedAlbumsCache: List<AlbumGroup> = emptyList()

    /** Álbuns das faixas da pasta/escopo atual (reaproveita o cache global quando não há pasta). */
    fun scopeAlbumsFor(folder: String?): List<AlbumGroup> {
        if (folder == null) return allAlbums()
        val scoped = scopeTracksFor(folder)
        if (scopedAlbumsTracks === scoped) return scopedAlbumsCache
        val result = groupTracksByAlbum(scoped)
        scopedAlbumsTracks = scoped
        scopedAlbumsCache = result
        return result
    }

    private var libraryBaseSource: List<Track>? = null
    private var libraryBaseFolder: String? = null
    private var libraryBaseQuery: String? = null
    private var libraryBaseCache: List<Track> = emptyList()

    /** Faixas filtradas por pasta e busca, sem filtro de favoritas/letra nem ordenação. */
    fun libraryBaseTracks(folder: String?, query: String): List<Track> {
        val source = tracks.value
        if (libraryBaseSource === source && libraryBaseFolder == folder && libraryBaseQuery == query) {
            return libraryBaseCache
        }
        val result = filterTracks(source, folder, FilterMode.ALL, emptySet(), emptyMap(), query)
        libraryBaseSource = source
        libraryBaseFolder = folder
        libraryBaseQuery = query
        libraryBaseCache = result
        return result
    }

    private var sortedBaseSource: List<Track>? = null
    private var sortedFilter: FilterMode? = null
    private var sortedFavoritesSource: Set<String>? = null
    private var sortedLrcSource: Map<String, String>? = null
    private var sortedMode: SortMode? = null
    private var sortedLibraryCache: List<Track> = emptyList()

    /** Lista principal da biblioteca (pasta + filtro + busca + ordenação), com cache entre telas. */
    fun sortedLibraryTracks(folder: String?, query: String): List<Track> {
        val base = libraryBaseTracks(folder, query)
        val currentFilter = filterMode.value
        val currentFavorites = favorites.value
        val currentLrc = lrcStates.value
        val currentMode = sortMode.value
        val extraSame = when (currentFilter) {
            FilterMode.ALL -> true
            FilterMode.FAVORITES -> sortedFavoritesSource === currentFavorites
            FilterMode.WITH_LYRICS, FilterMode.WITHOUT_LYRICS -> sortedLrcSource === currentLrc
        }
        if (sortedBaseSource === base && sortedFilter == currentFilter && sortedMode == currentMode && extraSame) {
            return sortedLibraryCache
        }
        val filtered = when (currentFilter) {
            FilterMode.ALL -> base
            FilterMode.FAVORITES -> base.filter { it.key in currentFavorites }
            FilterMode.WITH_LYRICS -> base.filter { it.key in currentLrc }
            FilterMode.WITHOUT_LYRICS -> base.filter { it.key !in currentLrc }
        }
        val result = sortTracks(filtered, currentMode)
        sortedBaseSource = base
        sortedFilter = currentFilter
        sortedFavoritesSource = currentFavorites
        sortedLrcSource = currentLrc
        sortedMode = currentMode
        sortedLibraryCache = result
        return result
    }

    private var currentAlbumsTracks: List<Track>? = null
    private var currentAlbumsCache: List<AlbumGroup> = emptyList()

    fun albumsForTracks(source: List<Track>): List<AlbumGroup> {
        if (currentAlbumsTracks === source) return currentAlbumsCache
        val result = groupTracksByAlbum(source)
        currentAlbumsTracks = source
        currentAlbumsCache = result
        return result
    }

    fun currentAlbums(): List<AlbumGroup> {
        val section = nav.value.section
        return when (section) {
            NavSection.LIBRARY, NavSection.ALBUMS, NavSection.FAVORITES, NavSection.FOLDER -> {
                val folder = activeFolder()
                if (filterMode.value == FilterMode.ALL && searchQuery.value.isBlank() && section != NavSection.FAVORITES) {
                    scopeAlbumsFor(folder)
                } else {
                    albumsForTracks(sortedLibraryTracks(folder, searchQuery.value))
                }
            }
            else -> groupTracksByAlbum(visibleTracks())
        }
    }

    private var summaryTracksSource: List<Track>? = null
    private var summaryAlbumsSource: List<AlbumGroup>? = null
    private var summaryCache: String = ""

    /** Texto "N músicas · A artistas · B álbuns" da biblioteca ou de uma pasta. */
    fun librarySummary(folder: String?): String {
        val scoped = scopeTracksFor(folder)
        val albums = scopeAlbumsFor(folder)
        if (summaryTracksSource === scoped && summaryAlbumsSource === albums) return summaryCache
        val n = scoped.size
        val artists = scoped.asSequence()
            .map { it.artist.trim() }
            .filter { it.isNotEmpty() && !isUnknownArtist(it) }
            .map { it.lowercase() }
            .distinct()
            .count()
        val a = albums.size
        val text = buildString {
            append("$n ${if (n == 1) "música" else "músicas"}")
            if (artists > 0) append(" · $artists ${if (artists == 1) "artista" else "artistas"}")
            append(" · $a ${if (a == 1) "álbum" else "álbuns"}")
        }
        summaryTracksSource = scoped
        summaryAlbumsSource = albums
        summaryCache = text
        return text
    }

    fun currentAlbum(): AlbumGroup? {
        val key = selectedAlbumKey.value ?: return null
        return currentAlbums().firstOrNull { it.key == key }
    }

    fun favoriteCount(): Int = tracks.value.count { it.key in favorites.value }

    fun folderCount(folder: String): Int {
        val parentKey = PathTools.folderKeyOfFolder(folder)
        return tracks.value.count { PathTools.folderContains(parentKey, it.folder) }
    }

    fun playlistTracks(playlistId: String): Pair<List<Track>, Int> {
        val playlist = store.findPlaylist(playlistId) ?: return emptyList<Track>() to 0
        val resolved = ArrayList<Track>()
        var missing = 0
        for (stored in playlist.tracks) {
            val track = resolveStoredTrack(stored)
            if (track == null) missing++ else resolved.add(track)
        }
        return resolved to missing
    }

    private fun resolveStoredTrack(storedPath: String): Track? {
        val key = PathTools.normalizeKey(storedPath)
        libraryByKey[key]?.let { return it }
        externalByKey[key]?.let { return it }
        if (!PathTools.isContentUri(storedPath)) {
            val file = File(storedPath)
            if (file.isFile) {
                val track = metadataReader.read(PathTools.normalizeFsPath(file.absolutePath), file.name, file.length(), file.lastModified())
                externalByKey[track.key] = track
                return track
            }
        }
        return null
    }

    // -- reprodução ----------------------------------------------------------

    fun playFromLibrary(track: Track) {
        val context: List<Track> = when {
            albumView.value == AlbumViewMode.DETAIL -> currentAlbum()?.tracks ?: visibleTracks()
            else -> visibleTracks()
        }
        val list = if (context.any { it.key == track.key }) context else listOf(track)
        if (list.isEmpty()) return
        engine.playTracks(list, track.path)
    }

    fun playAlbum(album: AlbumGroup) {
        if (album.tracks.isEmpty()) return
        engine.playTracks(album.tracks, album.tracks.first().path)
    }

    fun playPlaylist(playlistId: String, startPath: String? = null) {
        val playlist = store.findPlaylist(playlistId)
        if (playlist == null) {
            toast("Playlist não encontrada.", ToastKind.ERROR)
            return
        }
        val (resolved, missing) = playlistTracks(playlistId)
        if (resolved.isEmpty()) {
            toast("Nenhuma música encontrada nesta playlist.", ToastKind.INFO)
            return
        }
        if (missing > 0) {
            toast(
                if (missing == 1) "1 música não foi encontrada e foi ignorada."
                else "$missing músicas não foram encontradas e foram ignoradas.",
                ToastKind.INFO,
            )
        }
        val wanted = startPath?.let { PathTools.normalizeKey(it) }
        val actualStart = resolved.firstOrNull { it.key == wanted } ?: resolved.first()
        engine.playTracks(resolved, actualStart.path)
    }

    // -- favoritas -----------------------------------------------------------

    // -- modo handsfree ------------------------------------------------------

    /**
     * Liga/desliga o modo handsfree. A preferência fica salva; a Activity só mantém
     * a tela acesa enquanto estiver em primeiro plano (fora do app nada muda).
     */
    fun toggleHandsFree() {
        val next = !handsFree.value
        handsFree.value = next
        store.handsFree = next
        saveSoon()
        if (next) {
            toast("Modo handsfree ativado: a tela fica sempre ativa enquanto o app estiver aberto.", ToastKind.SUCCESS)
        } else {
            toast("Modo handsfree desativado.")
        }
    }

    fun toggleFavorite(track: Track) {
        val nowFavorite = store.toggleFavorite(track.path)
        favorites.value = store.favoriteKeys.toSet()
        saveSoon()
        toast(
            if (nowFavorite) "Adicionada às favoritas." else "Removida das favoritas.",
            if (nowFavorite) ToastKind.SUCCESS else ToastKind.INFO,
        )
    }

    // -- pastas --------------------------------------------------------------

    fun addFolder(treeUri: String) {
        try {
            val doc = DocumentFile.fromTreeUri(app, Uri.parse(treeUri))
            if (doc == null || !doc.exists()) {
                toast("Pasta não encontrada.", ToastKind.ERROR)
                return
            }
        } catch (_: Exception) {
            toast("Pasta não encontrada.", ToastKind.ERROR)
            return
        }
        val uri = Uri.parse(treeUri)
        val readWrite = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        val persisted = runCatching { app.contentResolver.takePersistableUriPermission(uri, readWrite) }.isSuccess
        if (!persisted) {
            // Provedores somente leitura continuam funcionando; a edição avisa quando não há permissão.
            runCatching { app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
        if (store.addFolder(treeUri)) {
            folders.value = store.folders
            saveNow()
            startScan()
        } else {
            toast("Essa pasta já está na biblioteca.", ToastKind.INFO)
        }
    }

    fun removeFolder(folder: String) {
        if (!store.removeFolder(folder)) return
        folders.value = store.folders
        saveNow()
        toast("Pasta removida da biblioteca.", ToastKind.INFO)
        if (store.folders.isEmpty()) {
            applyTracks(emptyList())
            sidecars = emptyMap()
            covers.folderCovers = emptyMap()
            lrcStates.value = emptyMap()
            refreshCurrentLyrics()
        } else {
            startScan()
        }
    }

    // -- edição de metadados -------------------------------------------------

    /**
     * Pasta adicionada antes desta versão pode ter permissão persistente só de leitura.
     * Nesse caso o diálogo avisa antes de o usuário perder o que digitou.
     */
    fun canEditTrackMetadata(track: Track): Boolean {
        if (!PathTools.isContentUri(track.path)) return true
        return try {
            app.contentResolver.persistedUriPermissions.any { permission ->
                permission.isWritePermission && PathTools.isUnder(track.path, permission.uri.toString())
            }
        } catch (_: Exception) {
            true
        }
    }

    /** Grava título/artista/álbum/nº da faixa nas etiquetas do arquivo e atualiza a biblioteca. */
    fun updateTrackMetadata(track: Track, fields: MetadataFields, onFinished: (String?) -> Unit = {}) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    Result.success(saveTrackMetadata(track, fields))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Result.failure(e)
                }
            }
            result.onSuccess { updated ->
                applyEditedTrack(updated)
                toast("Metadados atualizados.", ToastKind.SUCCESS)
                onFinished(null)
            }.onFailure { error ->
                val message = when (error) {
                    is SecurityException ->
                        "Sem permissão para editar esta pasta. Remova a pasta da biblioteca e adicione novamente para conceder acesso de escrita."
                    is MetadataWriteException -> error.message ?: "Não foi possível salvar os metadados."
                    else -> "Não foi possível salvar os metadados: ${error.message ?: "erro desconhecido"}"
                }
                toast(message, ToastKind.ERROR)
                onFinished(message)
            }
        }
    }

    private fun saveTrackMetadata(track: Track, fields: MetadataFields): Track {
        val cacheDir = File(app.cacheDir, "metadata-edit").apply { mkdirs() }
        val stamp = "${System.nanoTime()}-${Thread.currentThread().id}"
        val isContent = PathTools.isContentUri(track.path)
        var inputTemp: File? = null
        var outputTemp: File? = null
        try {
            val sourceFile: File
            val destinationFile: File
            if (isContent) {
                val uri = Uri.parse(track.path)
                val copy = File(cacheDir, "in-$stamp.tmp").also { inputTemp = it }
                val stream = app.contentResolver.openInputStream(uri)
                    ?: throw IOException("Não foi possível abrir o arquivo.")
                stream.use { src -> copy.outputStream().use { dst -> src.copyTo(dst) } }
                sourceFile = copy
                destinationFile = File(cacheDir, "out-$stamp.tmp").also { outputTemp = it }
            } else {
                val local = localFileFor(track.path) ?: throw IOException("Arquivo não encontrado.")
                if (!local.isFile) throw IOException("Arquivo não encontrado.")
                sourceFile = local
                val parent = local.absoluteFile.parentFile ?: cacheDir
                destinationFile = File(parent, ".${local.name}.lys-$stamp.tmp").also { outputTemp = it }
            }

            MetadataWriter.write(sourceFile, destinationFile, fields, PathTools.extension(track.path))

            val finalSize: Long
            val finalMtime: Long
            if (isContent) {
                val uri = Uri.parse(track.path)
                writeFileToUri(uri, destinationFile)
                val doc = runCatching { DocumentFile.fromSingleUri(app, uri) }.getOrNull()
                finalSize = runCatching { doc?.length() }.getOrNull()?.takeIf { it > 0L } ?: destinationFile.length()
                finalMtime = runCatching { doc?.lastModified() }.getOrNull()?.takeIf { it > 0L } ?: System.currentTimeMillis()
            } else {
                val target = localFileFor(track.path) ?: throw IOException("Arquivo não encontrado.")
                if (!destinationFile.renameTo(target)) {
                    destinationFile.inputStream().use { src -> target.outputStream().use { dst -> src.copyTo(dst) } }
                }
                finalSize = target.length()
                finalMtime = target.lastModified()
            }

            val read = metadataReader.read(track.path, track.fileName, finalSize, finalMtime)
            val (fallbackTitle, fallbackArtist) = splitArtistTitle(track.stem)
            return Track(
                path = track.path,
                title = fields.title.trim().ifBlank { fallbackTitle }.ifBlank { track.stem },
                artist = fields.artist.trim().ifBlank { fallbackArtist }.trim(),
                album = fields.album.trim(),
                durationMs = read.durationMs.takeIf { it > 0L } ?: track.durationMs,
                trackNo = fields.trackNo.coerceAtLeast(0),
                format = read.format.ifBlank { track.format },
                sampleRate = read.sampleRate.takeIf { it > 0 } ?: track.sampleRate,
                bitsPerSample = read.bitsPerSample.takeIf { it > 0 } ?: track.bitsPerSample,
                bitrate = read.bitrate.takeIf { it > 0 } ?: track.bitrate,
                size = finalSize,
                mtime = finalMtime,
            )
        } finally {
            inputTemp?.delete()
            outputTemp?.delete()
        }
    }

    private fun localFileFor(path: String): File? {
        if (PathTools.isContentUri(path)) return null
        if (path.startsWith("file://", ignoreCase = true)) {
            return runCatching { Uri.parse(path).path?.let { File(it) } }.getOrNull()
        }
        return File(path)
    }

    private fun writeFileToUri(uri: Uri, source: File) {
        var lastError: Throwable? = null
        for (mode in listOf("rwt", "wt", "w")) {
            try {
                val stream = app.contentResolver.openOutputStream(uri, mode)
                    ?: throw IOException("O provedor de arquivos não abriu o arquivo para escrita.")
                stream.use { out -> source.inputStream().use { src -> src.copyTo(out) } }
                return
            } catch (e: SecurityException) {
                throw e
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IOException("Não foi possível gravar o arquivo.")
    }

    private fun applyEditedTrack(updated: Track) {
        covers.clearCaches()
        val cache = LinkedHashMap(store.scanCacheView)
        cache[updated.key] = updated
        store.setScanCache(cache)
        val mapped = tracks.value.map { if (it.key == updated.key) updated else it }
        applyTracks(sortTracks(mapped, sortMode.value))
        refreshCurrentLyrics()
        saveSoon()
    }

    // -- playlists -----------------------------------------------------------

    fun cleanPlaylistName(name: String): String {
        val joined = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        return if (joined.length > 80) joined.take(80) else joined
    }

    fun playlistNameError(name: String, ignoreId: String = ""): String? {
        val cleaned = cleanPlaylistName(name)
        if (cleaned.isEmpty()) return "Digite um nome para a playlist."
        if (store.playlistNameExists(cleaned, ignoreId)) return "Já existe uma playlist com esse nome."
        return null
    }

    fun createPlaylist(name: String): Playlist? {
        val error = playlistNameError(name)
        if (error != null) {
            toast(error, ToastKind.INFO)
            return null
        }
        val playlist = store.createPlaylist(cleanPlaylistName(name)) ?: return null
        playlists.value = store.playlists
        saveSoon()
        toast("Playlist \"${playlist.name}\" criada.", ToastKind.SUCCESS)
        return playlist
    }

    fun renamePlaylist(playlistId: String, name: String): Boolean {
        if (!store.renamePlaylist(playlistId, name)) return false
        playlists.value = store.playlists
        saveSoon()
        toast("Playlist renomeada.", ToastKind.SUCCESS)
        return true
    }

    fun deletePlaylist(playlistId: String) {
        val playlist = store.findPlaylist(playlistId) ?: return
        if (!store.deletePlaylist(playlistId)) return
        playlists.value = store.playlists
        if (nav.value.section == NavSection.PLAYLIST && nav.value.playlistId == playlistId) {
            goLibrary()
        }
        saveSoon()
        toast("Playlist \"${playlist.name}\" excluída.", ToastKind.INFO)
    }

    fun addToPlaylist(playlistId: String, track: Track) {
        val playlist = store.findPlaylist(playlistId) ?: return
        if (store.addToPlaylist(playlistId, track.path)) {
            playlists.value = store.playlists
            saveSoon()
            toast("Adicionada a \"${playlist.name}\".", ToastKind.SUCCESS)
        } else {
            toast("Essa música já está na playlist.", ToastKind.INFO)
        }
    }

    fun removeFromPlaylist(playlistId: String, track: Track) {
        if (store.removeFromPlaylist(playlistId, track.path)) {
            playlists.value = store.playlists
            saveSoon()
            toast("Removida da playlist.", ToastKind.INFO)
        }
    }

    fun movePlaylistTrack(playlistId: String, track: Track, delta: Int) {
        if (store.movePlaylistTrack(playlistId, track.path, delta)) {
            playlists.value = store.playlists
            saveSoon()
        }
    }

    // -- local do arquivo / abrir com ----------------------------------------

    /** Copia para a área de transferência o local do arquivo (caminho ou documento do SAF). */
    fun copyLocation(track: Track) {
        val text = if (PathTools.isContentUri(track.path)) {
            PathTools.documentId(track.path) ?: track.path
        } else {
            track.path
        }
        runCatching {
            val manager = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            manager.setPrimaryClip(ClipData.newPlainText("Love Your Song", text))
        }
        toast("Local do arquivo copiado.", ToastKind.SUCCESS)
    }

    // -- ordenação, equalizador, replaygain, timer, loop ---------------------

    fun setSortMode(mode: SortMode) {
        if (sortMode.value == mode) return
        sortMode.value = mode
        store.sortMode = mode.key
        saveSoon()
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun attachEqualizer() {
        val sessionId = runCatching { engine.player.audioSessionId }.getOrDefault(0)
        if (sessionId <= 0) return
        equalizer.ensureAttached(sessionId, store.eqPreset)
    }

    fun equalizerPresetNames(): List<String> {
        attachEqualizer()
        return equalizer.presetNames()
    }

    fun setEqPreset(index: Int) {
        store.eqPreset = index
        eqPreset.value = index
        saveSoon()
        if (index < 0) {
            attachEqualizer()
            equalizer.applyPreset(-1)
            toast("Equalizador desligado.", ToastKind.INFO)
            return
        }
        attachEqualizer()
        val ok = equalizer.isAttached() && equalizer.applyPreset(index)
        if (ok) {
            val name = equalizer.presetNames().getOrNull(index) ?: "preset $index"
            toast("Equalizador: $name.", ToastKind.SUCCESS)
        } else {
            toast("Equalizador não disponível neste aparelho.", ToastKind.INFO)
        }
    }

    private fun applyReplayGainFor(track: Track?) {
        if (track == null || !replayGainEnabled.value) {
            engine.setReplayGainDb(null)
            return
        }
        val key = track.key
        if (rgCache.containsKey(key)) {
            engine.setReplayGainDb(rgCache[key])
            return
        }
        engine.setReplayGainDb(null)
        scope.launch {
            val gain = withContext(Dispatchers.IO) { ReplayGainReader.read(app, track.path) }
            rgCache[key] = gain
            if (engine.state.value.track?.key == key && replayGainEnabled.value) {
                engine.setReplayGainDb(gain)
            }
        }
    }

    fun toggleReplayGain() {
        val next = !replayGainEnabled.value
        replayGainEnabled.value = next
        store.replayGain = next
        saveSoon()
        if (next) {
            applyReplayGainFor(engine.state.value.track)
            toast("Normalização de volume ativada (ReplayGain).", ToastKind.SUCCESS)
        } else {
            engine.setReplayGainDb(null)
            toast("Normalização de volume desativada.", ToastKind.INFO)
        }
    }

    fun setSleepTimerMinutes(minutes: Int) {
        if (minutes <= 0) return
        sleepJob?.cancel()
        engine.stopAtEndOnce = false
        sleepTimerAtTrackEnd.value = false
        val endAt = SystemClock.elapsedRealtime() + minutes * 60_000L
        sleepTimerEndsAt.value = endAt
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            if (sleepTimerEndsAt.value == endAt) {
                sleepTimerEndsAt.value = null
                engine.fadeOutAndPause {
                    toast("Timer concluído: reprodução pausada.", ToastKind.INFO)
                }
            }
        }
        toast("Timer para dormir: pausa em $minutes min.", ToastKind.SUCCESS)
    }

    fun setSleepTimerAtTrackEnd() {
        sleepJob?.cancel()
        sleepJob = null
        sleepTimerEndsAt.value = null
        engine.stopAtEndOnce = true
        sleepTimerAtTrackEnd.value = true
        toast("Timer para dormir: pausa ao fim desta faixa.", ToastKind.SUCCESS)
    }

    fun cancelSleepTimer() {
        if (sleepTimerEndsAt.value == null && !sleepTimerAtTrackEnd.value) return
        sleepJob?.cancel()
        sleepJob = null
        engine.stopAtEndOnce = false
        sleepTimerEndsAt.value = null
        sleepTimerAtTrackEnd.value = false
        toast("Timer para dormir desligado.", ToastKind.INFO)
    }

    /** Marca A, depois B, depois desliga o loop A–B (com avisos). */
    fun toggleLoopPoint() {
        val st = engine.state.value
        when {
            st.loopStartMs == null -> {
                engine.markLoopPointA()
                toast("Ponto A marcado.", ToastKind.SUCCESS)
            }
            st.loopEndMs == null -> {
                if (engine.markLoopPointB()) toast("Loop A–B ativado.", ToastKind.SUCCESS)
                else toast("Avance pelo menos 0,5 s depois do ponto A para marcar o B.", ToastKind.INFO)
            }
            else -> {
                engine.clearLoop()
                toast("Loop A–B desligado.", ToastKind.INFO)
            }
        }
    }

    // -- fila, seleção múltipla e atalhos ------------------------------------

    fun playNext(track: Track) {
        val st = engine.state.value
        if (st.track == null) {
            playFromLibrary(track)
            return
        }
        val n = engine.addToQueueNext(listOf(track))
        if (n > 0) toast("Tocará em seguida.", ToastKind.SUCCESS)
        else toast("Essa música já está tocando.", ToastKind.INFO)
    }

    fun playNextTracks(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        val n = engine.addToQueueNext(tracks)
        if (n > 0) {
            toast(
                if (n == 1) "1 música adicionada para tocar em seguida." else "$n músicas adicionadas para tocar em seguida.",
                ToastKind.SUCCESS,
            )
        } else {
            toast("Nada foi adicionado à fila.", ToastKind.INFO)
        }
    }

    fun addFavorites(tracks: List<Track>) {
        var added = 0
        for (track in tracks) {
            if (!store.isFavorite(track.path)) {
                store.setFavorite(track.path, true)
                added++
            }
        }
        favorites.value = store.favoriteKeys.toSet()
        saveSoon()
        toast(
            if (added > 0) {
                if (added == 1) "1 música adicionada às favoritas." else "$added músicas adicionadas às favoritas."
            } else "As músicas selecionadas já estão nas favoritas.",
            if (added > 0) ToastKind.SUCCESS else ToastKind.INFO,
        )
    }

    fun addTracksToPlaylist(playlistId: String, tracks: List<Track>) {
        val playlist = store.findPlaylist(playlistId) ?: return
        var added = 0
        for (track in tracks) {
            if (store.addToPlaylist(playlistId, track.path)) added++
        }
        if (added > 0) {
            playlists.value = store.playlists
            saveSoon()
            toast(
                if (added == 1) "1 música adicionada a \"${playlist.name}\"." else "$added músicas adicionadas a \"${playlist.name}\".",
                ToastKind.SUCCESS,
            )
        } else {
            toast("Essas músicas já estão em \"${playlist.name}\".", ToastKind.INFO)
        }
    }

    fun playShuffleAll() {
        val list = tracks.value
        if (list.isEmpty()) {
            toast("Adicione músicas à biblioteca para tocar no aleatório.", ToastKind.INFO)
            return
        }
        engine.setShuffle(true)
        val start = list.randomOrNull() ?: list.first()
        engine.playTracks(list, start.path)
        goNowPlaying()
    }

    fun openNowPlayingFromShortcut() {
        if (engine.state.value.track == null) {
            toast("Nada tocando no momento.", ToastKind.INFO)
            return
        }
        goNowPlaying()
    }

    /** Abre o player quando veio de um toque na notificação; sem aviso se nada estiver carregado. */
    fun openNowPlayingFromNotification() {
        if (engine.state.value.track != null) goNowPlaying()
    }

    // -- abrir com: áudio, .lrc, múltiplos áudios ----------------------------

    private fun queryNameAndSize(uri: Uri): Pair<String, Long> {
        var displayName = PathTools.fileName(uri.toString()).ifBlank { "música" }
        var size = 0L
        runCatching {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0 && !cursor.isNull(nameIndex)) displayName = cursor.getString(nameIndex) ?: displayName
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                }
            }
        }
        return displayName to size
    }

    private fun looksLikeAudio(uri: Uri, name: String): Boolean {
        return isSupportedAudio(name) ||
            runCatching { app.contentResolver.getType(uri)?.startsWith("audio/") == true }.getOrDefault(false) ||
            name.substringAfterLast('.', "").lowercase() in setOf("mp3", "flac", "wav", "ogg", "opus", "m4a", "mp4", "aac", "wma")
    }

    /** Música aberta por "Abrir com" em outro app: toca na hora, sem entrar na biblioteca. */
    fun handleOpenWith(uri: Uri) {
        val (name, size) = queryNameAndSize(uri)
        if (!looksLikeAudio(uri, name)) {
            toast("Formato de áudio não suportado: \"$name\".", ToastKind.ERROR)
            return
        }
        scope.launch {
            val track = withContext(Dispatchers.IO) {
                metadataReader.read(uri.toString(), name, size, 0L)
            }
            externalByKey[track.key] = track
            val match = libraryByKey[track.key] ?: findSameMusic(track, tracks.value)
            if (match != null) {
                // Reconhece uma cópia de música da biblioteca e adota a versão dela.
                val folderTracks = tracks.value
                    .filter { it.folder == match.folder }
                    .sortedWith(Comparator { a, b -> compareNatural(PathTools.fileName(a.path), PathTools.fileName(b.path)) })
                engine.playTracks(folderTracks.ifEmpty { listOf(match) }, match.path)
            } else {
                engine.playTracks(listOf(track), track.path)
            }
            goNowPlaying()
        }
    }

    /** Vários áudios abertos de uma vez ("Compartilhar" / "Abrir com" múltiplo): toca todos em fila. */
    fun handleOpenMultiple(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch {
            val resolved = withContext(Dispatchers.IO) {
                uris.take(60).mapNotNull { uri ->
                    val (name, size) = queryNameAndSize(uri)
                    if (!looksLikeAudio(uri, name)) return@mapNotNull null
                    val track = metadataReader.read(uri.toString(), name, size, 0L)
                    externalByKey[track.key] = track
                    track
                }
            }
            if (resolved.isEmpty()) {
                toast("Nenhum arquivo de áudio suportado foi encontrado.", ToastKind.ERROR)
                return@launch
            }
            val list = resolved.map { track ->
                libraryByKey[track.key] ?: findSameMusic(track, tracks.value) ?: track
            }.distinctBy { it.key }
            engine.playTracks(list, list.first().path)
            if (list.size == 1) toast("1 música aberta.", ToastKind.SUCCESS)
            else toast("${list.size} músicas adicionadas à fila.", ToastKind.SUCCESS)
            goNowPlaying()
        }
    }

    /** Arquivo `.lrc` aberto por "Abrir com": associa à faixa atual ou à de mesmo nome na biblioteca. */
    fun handleOpenLrc(uri: Uri) {
        val uriText = uri.toString()
        val lyrics = lyricsRepo.load(uriText)
        if (lyrics == null || lyrics.isEmpty) {
            toast("Não foi possível ler a letra .lrc.", ToastKind.ERROR)
            return
        }
        val (name, _) = queryNameAndSize(uri)
        val base = name.substringBeforeLast('.', name).trim().lowercase()
        val current = engine.state.value.track
        val matched = tracks.value.firstOrNull { PathTools.fileStem(it.path).lowercase() == base } ?: current
        if (matched == null) {
            toast("Toque uma música (ou tenha uma com o mesmo nome na biblioteca) para associar a letra.", ToastKind.INFO)
            return
        }
        runCatching {
            app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        store.setLrc(matched.path, uriText)
        val key = uriText
        kindCache[key] = LrcParser.kind(lyrics)
        recomputeLyricsStates()
        if (current?.key == matched.key) refreshCurrentLyrics()
        saveSoon()
        val title = matched.title.ifBlank { PathTools.fileStem(matched.path) }
        toast("Letra associada a \"$title\".", ToastKind.SUCCESS)
    }

    // -- backup --------------------------------------------------------------

    fun shareBackup() {
        scope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(app.cacheDir, "backup").apply { mkdirs() }
                    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
                    val out = File(dir, "love-your-song-backup-$stamp.json")
                    out.writeText(store.exportBackupJson(), Charsets.UTF_8)
                    out
                }.getOrNull()
            }
            if (file == null) {
                toast("Não foi possível gerar o backup.", ToastKind.ERROR)
                return@launch
            }
            runCatching {
                val uri = FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", file)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "Backup do Love Your Song")
                    clipData = ClipData.newRawUri("backup", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                app.startActivity(
                    Intent.createChooser(send, "Exportar backup").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }.onFailure { toast("Não foi possível compartilhar o backup.", ToastKind.ERROR) }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                }.getOrNull()
            }
            if (text == null) {
                toast("Não foi possível ler o arquivo de backup.", ToastKind.ERROR)
                return@launch
            }
            if (!store.importBackupJson(text)) {
                toast("Arquivo de backup inválido.", ToastKind.ERROR)
                return@launch
            }
            applyImportedState()
            saveNow()
            toast("Backup restaurado.", ToastKind.SUCCESS)
        }
    }

    private fun applyImportedState() {
        favorites.value = store.favoriteKeys.toSet()
        folders.value = store.folders
        playlists.value = store.playlists
        handsFree.value = store.handsFree
        sortMode.value = SortMode.fromKey(store.sortMode)
        recentKeys.value = store.recentKeysView
        playCounts.value = store.playCountsView
        eqPreset.value = store.eqPreset
        replayGainEnabled.value = store.replayGain
        sleepJob?.cancel()
        sleepJob = null
        sleepTimerEndsAt.value = null
        sleepTimerAtTrackEnd.value = false
        engine.stopAtEndOnce = false
        engine.applySettings(store.shuffle, store.repeat, store.volume, store.playbackSpeed, store.skipSilence)
        attachEqualizer()
        if (store.eqPreset >= 0) equalizer.applyPreset(store.eqPreset)
        recomputeLyricsStates()
        refreshCurrentLyrics()
        applyReplayGainFor(engine.state.value.track)
        PlayerWidgets.requestUpdate(app, this)
        startScan()
    }

    // -- persistência --------------------------------------------------------

    fun saveSoon() {
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(SAVE_DEBOUNCE_MS)
            if (!store.save()) toast("Não foi possível salvar as configurações.", ToastKind.ERROR)
        }
    }

    fun saveNow() {
        saveJob?.cancel()
        saveJob = null
        if (!store.save()) toast("Não foi possível salvar as configurações.", ToastKind.ERROR)
    }

    fun flush() {
        saveNow()
    }

    fun playlistFor(key: String?): Playlist? = key?.let { store.findPlaylist(it) }

    companion object {
        const val SAVE_DEBOUNCE_MS = 400L
    }
}
