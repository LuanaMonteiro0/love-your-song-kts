package com.loveyoursong.app

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import com.loveyoursong.app.core.AlbumGroup
import com.loveyoursong.app.core.FilterMode
import com.loveyoursong.app.core.LrcParser
import com.loveyoursong.app.core.Lyrics
import com.loveyoursong.app.core.MAX_OFFSET_MS
import com.loveyoursong.app.core.MIN_OFFSET_MS
import com.loveyoursong.app.core.PathTools
import com.loveyoursong.app.core.Playlist
import com.loveyoursong.app.core.Store
import com.loveyoursong.app.core.Track
import com.loveyoursong.app.core.compareNatural
import com.loveyoursong.app.core.filterTracks
import com.loveyoursong.app.core.findSameMusic
import com.loveyoursong.app.core.groupTracksByAlbum
import com.loveyoursong.app.core.isSupportedAudio
import com.loveyoursong.app.data.CoverRepository
import com.loveyoursong.app.data.FolderScanner
import com.loveyoursong.app.data.LyricsRepository
import com.loveyoursong.app.data.MetadataReader
import com.loveyoursong.app.playback.PlaybackEngine
import com.loveyoursong.app.playback.PlaybackService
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

enum class NavSection { NOW_PLAYING, LIBRARY, ALBUMS, FAVORITES, FOLDER, PLAYLIST }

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
            saveSoon()
        }
        engine.applySettings(store.shuffle, store.repeat, store.volume)

        scope.launch {
            engine.events.collect { event ->
                when (event) {
                    is PlaybackEngine.ErrorEvent -> toast("Não foi possível tocar esta música.", ToastKind.ERROR)
                    is PlaybackEngine.MissingEvent -> toast("Arquivo não encontrado: \"${event.name}\".", ToastKind.ERROR)
                    is PlaybackEngine.PlaybackStartedEvent -> ensurePlaybackService()
                }
            }
        }

        scope.launch {
            var lastKey: String? = null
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
            .sortedWith(Comparator { a, b ->
                compareNatural(a.title.ifBlank { PathTools.fileStem(a.path) }, b.title.ifBlank { PathTools.fileStem(b.path) })
            })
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
        val exists = currentAlbums().any { it.key == key }
        if (!exists) {
            toast("Álbum não encontrado.", ToastKind.INFO)
            return
        }
        selectedAlbumKey.value = key
        albumView.value = AlbumViewMode.DETAIL
    }

    fun closeAlbum() {
        selectedAlbumKey.value = null
        albumView.value = AlbumViewMode.ALBUMS
    }

    // -- consultas e listas --------------------------------------------------

    fun activeFolder(): String? = if (nav.value.section == NavSection.FOLDER) nav.value.folder else null

    fun visibleTracks(): List<Track> = filterTracks(
        tracks = tracks.value,
        folder = activeFolder(),
        filter = filterMode.value,
        favoriteKeys = favorites.value,
        lrcStates = lrcStates.value,
        query = searchQuery.value,
    )

    fun currentAlbums(): List<AlbumGroup> = groupTracksByAlbum(visibleTracks())

    fun currentAlbum(): AlbumGroup? {
        val key = selectedAlbumKey.value ?: return null
        return currentAlbums().firstOrNull { it.key == key }
    }

    fun favoriteCount(): Int = tracks.value.count { it.key in favorites.value }

    fun folderCount(folder: String): Int = tracks.value.count { PathTools.isUnder(it.path, folder) }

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
        runCatching {
            app.contentResolver.takePersistableUriPermission(Uri.parse(treeUri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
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

    /** Música aberta por "Abrir com" em outro app: toca na hora, sem entrar na biblioteca. */
    fun handleOpenWith(uri: Uri) {
        val resolver = app.contentResolver
        var displayName = PathTools.fileName(uri.toString()).ifBlank { "música" }
        var size = 0L
        runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (nameIndex >= 0 && !cursor.isNull(nameIndex)) displayName = cursor.getString(nameIndex) ?: displayName
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                }
            }
        }
        val name = displayName
        val looksLikeAudio = isSupportedAudio(name) ||
            runCatching { resolver.getType(uri)?.startsWith("audio/") == true }.getOrDefault(false) ||
            name.substringAfterLast('.', "").lowercase() in setOf("mp3", "flac", "wav", "ogg", "opus", "m4a", "mp4", "aac", "wma")
        if (!looksLikeAudio) {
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
