package com.loveyoursong.app.core

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

/**
 * Preferências do Love Your Song: pastas, playlists, favoritas, letras associadas e ajustes.
 * Tudo fica num único JSON local; a gravação é atômica (temporário + substituição).
 */
data class Playlist(
    val id: String,
    val name: String,
    val tracks: List<String> = emptyList(),
)

class Store(val path: File) {

    var lastError: String = ""
        private set

    var folders: List<String> = emptyList()
        private set
    var playlists: List<Playlist> = emptyList()
        private set

    private val lrcMap = LinkedHashMap<String, String>()
    private val lyricsOffsets = LinkedHashMap<String, Int>()
    private val favorites = ArrayList<String>()
    private val recentKeys = ArrayList<String>()
    private val playCounts = LinkedHashMap<String, Int>()
    private var scanCache = LinkedHashMap<String, Track>()

    var volume: Int = 85
        set(value) {
            field = value.coerceIn(0, 100)
        }

    var repeat: String = "off"
        set(value) {
            field = if (value in REPEAT_MODES) value else "off"
        }

    var shuffle: Boolean = false

    /** Modo handsfree: mantém a tela acesa enquanto o app está em primeiro plano. */
    var handsFree: Boolean = false

    /** Ordenação da biblioteca (chave de SortMode). */
    var sortMode: String = SortMode.DEFAULT.key
        set(value) {
            field = SortMode.fromKey(value).key
        }

    /** Velocidade de reprodução (0,5× a 2,0×). */
    var playbackSpeed: Float = 1f
        set(value) {
            field = if (value.isNaN()) 1f else value.coerceIn(0.5f, 2f)
        }

    var skipSilence: Boolean = false
    var eqPreset: Int = -1
        set(value) {
            field = value.coerceAtLeast(-1)
        }
    var replayGain: Boolean = false

    var lastTrack: String = ""
        set(value) {
            field = if (value.isBlank()) "" else PathTools.absolutePath(value)
        }

    init {
        load()
    }

    // -- leitura -----------------------------------------------------------
    private fun resetDefaults() {
        folders = emptyList()
        playlists = emptyList()
        lrcMap.clear()
        lyricsOffsets.clear()
        favorites.clear()
        recentKeys.clear()
        playCounts.clear()
        scanCache = LinkedHashMap()
        volume = 85
        repeat = "off"
        shuffle = false
        handsFree = false
        sortMode = SortMode.DEFAULT.key
        playbackSpeed = 1f
        skipSilence = false
        eqPreset = -1
        replayGain = false
        lastTrack = ""
    }

    fun load() {
        resetDefaults()
        val text = try {
            if (!path.isFile) return
            path.readText(Charsets.UTF_8)
        } catch (_: Exception) {
            return
        }
        val raw: JSONObject = try {
            JSONObject(text)
        } catch (_: Exception) {
            return
        }
        applyJson(raw, includeScanCache = true)
    }

    private fun applyJson(raw: JSONObject, includeScanCache: Boolean) {
        // Pastas
        val rawFolders = raw.opt("folders")
        if (rawFolders is JSONArray) {
            val list = ArrayList<String>()
            for (i in 0 until rawFolders.length()) {
                val item = rawFolders.opt(i)
                if (item is String) list.add(item)
            }
            folders = list
        }

        // Playlists
        playlists = cleanPlaylists(raw.opt("playlists"))

        // Letras associadas
        val rawLrc = raw.opt("lrc_map")
        if (rawLrc is JSONObject) {
            val it = rawLrc.keys()
            while (it.hasNext()) {
                val key = it.next()
                val value = rawLrc.opt(key)
                if (value is String && value.isNotEmpty()) lrcMap[key] = value
            }
        }

        // Favoritas
        val rawFavorites = raw.opt("favorites")
        if (rawFavorites is JSONArray) {
            for (i in 0 until rawFavorites.length()) {
                val item = rawFavorites.opt(i)
                if (item is String) favorites.add(item)
            }
        }

        // Ajustes de tempo da letra
        val rawOffsets = raw.opt("lyrics_offsets")
        if (rawOffsets is JSONObject) {
            val it = rawOffsets.keys()
            while (it.hasNext()) {
                val key = it.next()
                val value = rawOffsets.opt(key)
                if (value is Number) {
                    val offset = value.toInt()
                    if (offset != 0) lyricsOffsets[key] = offset
                }
            }
        }

        // Volume
        val rawVolume = raw.opt("volume")
        if (rawVolume is Number) {
            volume = rawVolume.toInt().coerceIn(0, 100)
        }

        // Repetição
        val rawRepeat = raw.opt("repeat")
        if (rawRepeat is String && rawRepeat in REPEAT_MODES) repeat = rawRepeat

        // Aleatório
        val rawShuffle = raw.opt("shuffle")
        if (rawShuffle is Boolean) shuffle = rawShuffle

        // Modo handsfree (tela sempre ativa)
        val rawHandsFree = raw.opt("handsfree")
        if (rawHandsFree is Boolean) handsFree = rawHandsFree

        // Ordenação da biblioteca
        val rawSort = raw.opt("sort")
        if (rawSort is String) sortMode = rawSort

        // Velocidade / silêncio / equalizador / normalização
        val rawSpeed = raw.opt("playback_speed")
        if (rawSpeed is Number) playbackSpeed = rawSpeed.toFloat()
        val rawSkip = raw.opt("skip_silence")
        if (rawSkip is Boolean) skipSilence = rawSkip
        val rawEq = raw.opt("eq_preset")
        if (rawEq is Number) eqPreset = rawEq.toInt()
        val rawRg = raw.opt("replay_gain")
        if (rawRg is Boolean) replayGain = rawRg

        // Tocadas recentemente / mais tocadas
        val rawRecent = raw.opt("recent")
        if (rawRecent is JSONArray) {
            for (i in 0 until rawRecent.length()) {
                val item = rawRecent.opt(i)
                if (item is String && item.isNotBlank()) {
                    val key = PathTools.normalizeKey(item)
                    if (key !in recentKeys) recentKeys.add(key)
                }
            }
        }
        val rawCounts = raw.opt("play_counts")
        if (rawCounts is JSONObject) {
            val it = rawCounts.keys()
            while (it.hasNext()) {
                val key = it.next()
                val value = rawCounts.opt(key)
                if (value is Number) {
                    val count = value.toInt()
                    if (count > 0) playCounts[PathTools.normalizeKey(key)] = count
                }
            }
        }

        // Última faixa
        val rawLast = raw.opt("last_track")
        if (rawLast is String) lastTrack = rawLast

        // Cache da varredura
        if (includeScanCache) {
            val rawCache = raw.opt("scan_cache")
            if (rawCache is JSONObject) {
                val it = rawCache.keys()
                while (it.hasNext()) {
                    val key = it.next()
                    val value = rawCache.opt(key)
                    if (value is JSONObject) {
                        val track = Track.fromJson(value)
                        if (track != null) scanCache[key] = track
                    }
                }
            }
        }
    }

    private fun cleanPlaylistName(name: String?): String {
        if (name == null) return ""
        val cleaned = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        return if (cleaned.length > 80) cleaned.take(80) else cleaned
    }

    private fun cleanPlaylists(raw: Any?): List<Playlist> {
        if (raw !is JSONArray) return emptyList()
        val result = ArrayList<Playlist>()
        val seenIds = HashSet<String>()
        for (i in 0 until raw.length()) {
            val item = raw.opt(i)
            if (item !is JSONObject) continue
            val playlistId = item.opt("id")
            val name = cleanPlaylistName(item.opt("name") as? String)
            if (playlistId !is String || playlistId.isEmpty() || playlistId in seenIds || name.isEmpty()) continue
            val tracks = ArrayList<String>()
            val seenTracks = HashSet<String>()
            val rawTracks = item.opt("tracks")
            if (rawTracks is JSONArray) {
                for (j in 0 until rawTracks.length()) {
                    val rawPath = rawTracks.opt(j)
                    if (rawPath !is String || rawPath.isBlank()) continue
                    val candidate = PathTools.absolutePath(rawPath)
                    val key = PathTools.normalizeKey(candidate)
                    if (!seenTracks.add(key)) continue
                    tracks.add(candidate)
                }
            }
            result.add(Playlist(playlistId, name, tracks))
            seenIds.add(playlistId)
        }
        return result
    }

    // -- gravação ----------------------------------------------------------
    fun toJson(): JSONObject {
        val root = JSONObject()
        root.put("version", 1)
        root.put("folders", JSONArray(folders))
        val plArray = JSONArray()
        for (p in playlists) {
            plArray.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("tracks", JSONArray(p.tracks))
            })
        }
        root.put("playlists", plArray)
        val lrcObject = JSONObject()
        for ((k, v) in lrcMap) lrcObject.put(k, v)
        root.put("lrc_map", lrcObject)
        root.put("favorites", JSONArray(favorites))
        val offsets = JSONObject()
        for ((k, v) in lyricsOffsets) offsets.put(k, v)
        root.put("lyrics_offsets", offsets)
        root.put("volume", volume)
        root.put("repeat", repeat)
        root.put("shuffle", shuffle)
        root.put("handsfree", handsFree)
        root.put("sort", sortMode)
        root.put("playback_speed", playbackSpeed.toDouble())
        root.put("skip_silence", skipSilence)
        root.put("eq_preset", eqPreset)
        root.put("replay_gain", replayGain)
        root.put("last_track", lastTrack)
        root.put("recent", JSONArray(recentKeys))
        val counts = JSONObject()
        for ((k, v) in playCounts) counts.put(k, v)
        root.put("play_counts", counts)
        val cache = JSONObject()
        for ((k, track) in scanCache) cache.put(k, track.toJson())
        root.put("scan_cache", cache)
        return root
    }

    // -- backup ------------------------------------------------------------

    /** Gera um JSON de backup com favoritas, playlists, letras, ajustes e históricos (sem cache de varredura). */
    fun exportBackupJson(): String {
        val root = toJson()
        root.remove("scan_cache")
        root.remove("last_track")
        root.put("app", "love-your-song-kts")
        root.put("backup", true)
        root.put("exported_at", System.currentTimeMillis())
        return root.toString(2)
    }

    /** Restaura um backup exportado pelo app; devolve false se o texto não for um backup válido. */
    fun importBackupJson(text: String): Boolean {
        val raw = try {
            JSONObject(text)
        } catch (_: Exception) {
            return false
        }
        val looksLikeBackup = raw.optBoolean("backup", false) || raw.optString("app") == "love-your-song-kts"
        val hasKnownData = raw.has("favorites") || raw.has("playlists") || raw.has("folders") || raw.has("lrc_map")
        if (!looksLikeBackup && !hasKnownData) return false
        if (!hasKnownData) return false
        val cache = scanCache
        resetDefaults()
        try {
            applyJson(raw, includeScanCache = false)
        } catch (_: Exception) {
            return false
        }
        scanCache = cache
        return true
    }

    // -- histórico local ---------------------------------------------------

    val recentKeysView: List<String> get() = recentKeys.toList()
    val playCountsView: Map<String, Int> get() = playCounts.toMap()

    fun playCount(audioPath: String): Int = playCounts[PathTools.normalizeKey(audioPath)] ?: 0

    /** Registra uma reprodução: entra no topo das recentes e incrementa o contador. */
    fun recordPlay(audioPath: String) {
        val key = PathTools.normalizeKey(audioPath)
        if (key.isEmpty()) return
        recentKeys.remove(key)
        recentKeys.add(0, key)
        while (recentKeys.size > 80) recentKeys.removeAt(recentKeys.size - 1)
        playCounts[key] = (playCounts[key] ?: 0) + 1
    }

    @Synchronized
    fun save(): Boolean {
        lastError = ""
        var tmpFile: File? = null
        return try {
            val parent = path.absoluteFile.parentFile
            if (parent != null && !parent.exists()) parent.mkdirs()
            val payload = toJson().toString(2)
            tmpFile = File.createTempFile(path.name + ".", ".tmp", parent)
            tmpFile.writeText(payload, Charsets.UTF_8)
            try {
                Files.move(
                    tmpFile.toPath(), path.toPath(),
                    StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmpFile.toPath(), path.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            true
        } catch (e: Exception) {
            lastError = e.message ?: e.toString()
            false
        } finally {
            try {
                if (tmpFile != null && tmpFile.exists()) tmpFile.delete()
            } catch (_: Exception) {
                // ignora
            }
        }
    }

    // -- pastas ------------------------------------------------------------
    private fun folderKeyFor(folder: String): String = PathTools.folderKeyOfFolder(folder)

    /** Adiciona uma pasta; ignora duplicadas e pastas já cobertas por outra. */
    fun addFolder(folder: String): Boolean {
        val candidate = PathTools.absolutePath(folder)
        if (candidate.isEmpty()) return false
        val key = folderKeyFor(candidate)
        val existing = folders.map { folderKeyFor(it) }
        if (key in existing) return false
        // Já dentro de uma pasta cadastrada?
        for (itemKey in existing) {
            if (PathTools.folderContains(itemKey, key)) return false
        }
        // Se a nova pasta contém pastas antigas, as antigas saem (evita varredura dupla).
        val kept = folders.filter { item -> !PathTools.folderContains(key, folderKeyFor(item)) }
        folders = kept + candidate
        return true
    }

    fun removeFolder(folder: String): Boolean {
        val key = folderKeyFor(folder)
        val before = folders.size
        folders = folders.filter { folderKeyFor(it) != key }
        return folders.size != before
    }

    fun clearFolders() {
        folders = emptyList()
    }

    // -- playlists ---------------------------------------------------------
    fun findPlaylist(playlistId: String): Playlist? = playlists.firstOrNull { it.id == playlistId }

    fun getPlaylist(playlistId: String): Playlist? = findPlaylist(playlistId)?.let { Playlist(it.id, it.name, it.tracks.toList()) }

    fun playlistNameExists(name: String, ignoreId: String = ""): Boolean {
        val key = normalizeText(cleanPlaylistName(name))
        if (key.isEmpty()) return false
        return playlists.any { it.id != ignoreId && normalizeText(it.name) == key }
    }

    fun createPlaylist(name: String): Playlist? {
        val cleaned = cleanPlaylistName(name)
        if (cleaned.isEmpty() || playlistNameExists(cleaned)) return null
        val playlist = Playlist(UUID.randomUUID().toString().replace("-", ""), cleaned, emptyList())
        playlists = playlists + playlist
        return playlist
    }

    fun renamePlaylist(playlistId: String, name: String): Boolean {
        val index = playlists.indexOfFirst { it.id == playlistId }
        if (index < 0) return false
        val cleaned = cleanPlaylistName(name)
        if (cleaned.isEmpty() || playlistNameExists(cleaned, ignoreId = playlistId)) return false
        playlists = playlists.toMutableList().also { it[index] = it[index].copy(name = cleaned) }
        return true
    }

    fun deletePlaylist(playlistId: String): Boolean {
        val before = playlists.size
        playlists = playlists.filter { it.id != playlistId }
        return playlists.size != before
    }

    private fun updatePlaylist(playlistId: String, transform: (Playlist) -> Playlist): Boolean {
        val index = playlists.indexOfFirst { it.id == playlistId }
        if (index < 0) return false
        val list = playlists.toMutableList()
        list[index] = transform(list[index])
        playlists = list
        return true
    }

    fun addToPlaylist(playlistId: String, audioPath: String): Boolean {
        val playlist = findPlaylist(playlistId) ?: return false
        val candidate = PathTools.absolutePath(audioPath)
        val key = PathTools.normalizeKey(candidate)
        if (playlist.tracks.any { PathTools.normalizeKey(it) == key }) return false
        return updatePlaylist(playlistId) { it.copy(tracks = it.tracks + candidate) }
    }

    fun removeFromPlaylist(playlistId: String, audioPath: String): Boolean {
        val playlist = findPlaylist(playlistId) ?: return false
        val key = PathTools.normalizeKey(audioPath)
        val kept = playlist.tracks.filter { PathTools.normalizeKey(it) != key }
        if (kept.size == playlist.tracks.size) return false
        return updatePlaylist(playlistId) { it.copy(tracks = kept) }
    }

    fun movePlaylistTrack(playlistId: String, audioPath: String, delta: Int): Boolean {
        val playlist = findPlaylist(playlistId) ?: return false
        if (playlist.tracks.isEmpty()) return false
        val key = PathTools.normalizeKey(audioPath)
        val index = playlist.tracks.indexOfFirst { PathTools.normalizeKey(it) == key }
        if (index < 0) return false
        val target = (index + delta).coerceIn(0, playlist.tracks.size - 1)
        if (target == index) return false
        return updatePlaylist(playlistId) { pl ->
            val mutable = pl.tracks.toMutableList()
            val track = mutable.removeAt(index)
            mutable.add(target, track)
            pl.copy(tracks = mutable)
        }
    }

    // -- letras ------------------------------------------------------------
    val lrcMapView: Map<String, String> get() = lrcMap.toMap()
    val lyricOffsets: Map<String, Int> get() = lyricsOffsets.toMap()

    fun lrcFor(audioPath: String): String = lrcMap[PathTools.normalizeKey(audioPath)] ?: ""

    fun setLrc(audioPath: String, lrcPath: String?) {
        val key = PathTools.normalizeKey(audioPath)
        if (lrcPath == null) {
            lrcMap.remove(key)
            return
        }
        lrcMap[key] = PathTools.absolutePath(lrcPath)
    }

    fun clearLrc(audioPath: String) {
        val key = PathTools.normalizeKey(audioPath)
        lrcMap.remove(key)
        lyricsOffsets.remove(key)
    }

    fun lyricsOffset(audioPath: String): Int = lyricsOffsets[PathTools.normalizeKey(audioPath)] ?: 0

    fun setLyricsOffset(audioPath: String, offsetMs: Int) {
        val key = PathTools.normalizeKey(audioPath)
        if (offsetMs == 0) lyricsOffsets.remove(key) else lyricsOffsets[key] = offsetMs
    }

    // -- favoritas ---------------------------------------------------------
    val favoriteKeys: List<String> get() = favorites.toList()

    fun isFavorite(audioPath: String): Boolean = PathTools.normalizeKey(audioPath) in favorites

    fun setFavorite(audioPath: String, favorite: Boolean): Boolean {
        val key = PathTools.normalizeKey(audioPath)
        val current = key in favorites
        if (favorite && !current) favorites.add(key)
        else if (!favorite && current) favorites.remove(key)
        return isFavorite(audioPath)
    }

    fun toggleFavorite(audioPath: String): Boolean = setFavorite(audioPath, !isFavorite(audioPath))

    // -- cache da varredura ------------------------------------------------
    val scanCacheView: Map<String, Track> get() = scanCache.toMap()

    fun setScanCache(cache: Map<String, Track>) {
        scanCache = LinkedHashMap(cache)
    }
}
