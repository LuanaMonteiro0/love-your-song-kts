package com.loveyoursong.app.core

import org.json.JSONObject

/** Extensões e constantes compartilhadas pelo núcleo. */
val AUDIO_EXTENSIONS: List<String> = listOf(
    ".mp3", ".flac", ".wav", ".ogg", ".opus", ".m4a", ".mp4", ".aac", ".wma"
)

val FOLDER_COVER_NAMES: List<String> = listOf("cover", "folder", "front", "album", "capa")
val FOLDER_COVER_EXTENSIONS: List<String> = listOf(".jpg", ".jpeg", ".png", ".webp")
val REPEAT_MODES: List<String> = listOf("off", "all", "one")

const val MIN_OFFSET_MS: Int = -30_000
const val MAX_OFFSET_MS: Int = 30_000
const val SEEK_STEP_MS: Long = 5_000
const val RESTART_THRESHOLD_MS: Long = 3_000

fun isSupportedAudio(path: String): Boolean = (".${PathTools.extension(path)}") in AUDIO_EXTENSIONS

/** Uma faixa de áudio da biblioteca. `path` é uma URI de documento do SAF (ou um caminho comum). */
data class Track(
    val path: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val durationMs: Long = 0L,
    val trackNo: Int = 0,
    val format: String = "",
    val sampleRate: Int = 0,
    val bitsPerSample: Int = 0,
    val bitrate: Int = 0,
    val size: Long = 0L,
    val mtime: Long = 0L,
) {
    val key: String by lazy { PathTools.normalizeKey(path) }
    val folder: String by lazy { PathTools.folderKey(path) }
    val fileName: String by lazy { PathTools.fileName(path) }
    val stem: String by lazy {
        val dot = fileName.lastIndexOf('.')
        if (dot > 0) fileName.substring(0, dot) else fileName
    }

    private val searchBlobCache: String by lazy {
        normalizeText("$title $artist $album $stem")
    }

    val formatLabel: String
        get() {
            val parts = ArrayList<String>()
            val fmt = format.ifBlank { PathTools.extension(path).uppercase() }.ifBlank { "ÁUDIO" }
            parts.add(fmt)
            if (sampleRate > 0) parts.add(formatSampleRate(sampleRate))
            if (bitsPerSample > 0) parts.add("$bitsPerSample bits")
            return parts.joinToString(" · ")
        }

    fun searchBlob(): String = searchBlobCache

    fun toJson(): JSONObject = JSONObject().apply {
        put("path", path)
        put("title", title)
        put("artist", artist)
        put("album", album)
        put("duration_ms", durationMs)
        put("track_no", trackNo)
        put("format", format)
        put("sample_rate", sampleRate)
        put("bits_per_sample", bitsPerSample)
        put("bitrate", bitrate)
        put("size", size)
        put("mtime", mtime)
    }

    companion object {
        fun fromJson(obj: JSONObject): Track? {
            val path = obj.optString("path", "")
            if (path.isEmpty()) return null
            val title = obj.optString("title", "")
            return Track(
                path = path,
                title = title.ifEmpty { PathTools.fileStem(path) },
                artist = obj.optString("artist", ""),
                album = obj.optString("album", ""),
                durationMs = obj.optLong("duration_ms", 0L).coerceAtLeast(0L),
                trackNo = obj.optInt("track_no", 0),
                format = obj.optString("format", ""),
                sampleRate = obj.optInt("sample_rate", 0),
                bitsPerSample = obj.optInt("bits_per_sample", 0),
                bitrate = obj.optInt("bitrate", 0),
                size = obj.optLong("size", 0L),
                mtime = obj.optLong("mtime", 0L),
            )
        }
    }
}

/**
 * Reconhece a mesma música em cópias diferentes (caminhos/URIs diferentes),
 * comparando título, artista e duração normalizados.
 */
fun sameMusic(first: Track, second: Track): Boolean {
    if (PathTools.normalizeKey(first.path) == PathTools.normalizeKey(second.path)) return true
    val titleA = normalizeText(first.title)
    val titleB = normalizeText(second.title)
    if (titleA.isEmpty() || titleA != titleB) return false
    if (normalizeText(first.artist) != normalizeText(second.artist)) return false
    if (first.durationMs > 0 && second.durationMs > 0) {
        return kotlin.math.abs(first.durationMs - second.durationMs) <= 1500
    }
    val albumA = normalizeText(first.album)
    val albumB = normalizeText(second.album)
    return albumA.isNotEmpty() && albumA == albumB
}

/** Procura em `candidates` a faixa que representa a mesma música de `track`. */
fun findSameMusic(track: Track, candidates: Iterable<Track>): Track? {
    var best: Track? = null
    var bestScore: Int? = null
    val albumNorm = normalizeText(track.album)
    val stem = PathTools.fileStem(track.path).lowercase()
    for (candidate in candidates) {
        if (!sameMusic(track, candidate)) continue
        if (PathTools.normalizeKey(track.path) == PathTools.normalizeKey(candidate.path)) return candidate
        var score = 0
        if (albumNorm.isNotEmpty() && albumNorm == normalizeText(candidate.album)) score += 4
        if (track.size > 0L && track.size == candidate.size) score += 2
        if (PathTools.fileStem(candidate.path).lowercase() == stem) score += 1
        if (bestScore == null || score > bestScore) {
            best = candidate
            bestScore = score
        }
    }
    return best
}

const val UNKNOWN_ARTIST = "Artista desconhecido"
const val VARIOUS_ARTISTS = "Vários artistas"
const val UNKNOWN_ALBUM = "Sem álbum"

/** Um conjunto de faixas que pertencem ao mesmo álbum. */
data class AlbumGroup(
    val key: String,
    val title: String,
    val artist: String,
    val tracks: List<Track>,
) {
    val count: Int get() = tracks.size
    val totalDurationMs: Long get() = tracks.sumOf { maxOf(0L, it.durationMs) }
    val coverTrack: Track get() = tracks.first()
}

private fun albumTitle(track: Track): String {
    val album = track.album.trim()
    if (album.isNotEmpty()) return album
    val folderName = PathTools.fileName(track.folder)
    return folderName.ifBlank { UNKNOWN_ALBUM }
}

/** Chave estável: etiqueta de álbum normalizada ou, sem etiqueta, a pasta. */
fun albumKey(track: Track): String {
    val album = normalizeText(track.album)
    if (album.isNotEmpty()) return "album:$album"
    return "folder:${PathTools.normalizeKey(track.folder)}"
}

private val UNKNOWN_ARTIST_KEYS = setOf("", "artista desconhecido", "unknown artist")

private fun summarizeArtist(tracks: List<Track>): String {
    val artists = LinkedHashMap<String, String>()
    for (track in tracks) {
        val name = track.artist.trim()
        if (name.isEmpty()) continue
        val norm = normalizeText(name)
        if (norm in UNKNOWN_ARTIST_KEYS) continue
        artists.putIfAbsent(norm, name)
    }
    if (artists.isEmpty()) return UNKNOWN_ARTIST
    if (artists.size == 1) return artists.values.first()
    return VARIOUS_ARTISTS
}

private class AlbumTrackEntry(val track: Track) {
    val number = maxOf(0, track.trackNo)
    val numberRank = if (number > 0) 0 else 1
    val titleKey = naturalKey(track.title.ifBlank { track.stem })
    val fileNameKey = naturalKey(track.fileName)
}

private val ALBUM_TRACK_ORDER = Comparator<AlbumTrackEntry> { a, b ->
    var c = a.numberRank - b.numberRank
    if (c != 0) return@Comparator c
    c = a.number.compareTo(b.number)
    if (c != 0) return@Comparator c
    c = compareNaturalKeys(a.titleKey, b.titleKey)
    if (c != 0) return@Comparator c
    compareNaturalKeys(a.fileNameKey, b.fileNameKey)
}

private data class AlbumSortEntry(
    val album: AlbumGroup,
    val titleKey: List<NaturalPart>,
    val artistKey: List<NaturalPart>,
)

private val ALBUM_ORDER = Comparator<AlbumSortEntry> { a, b ->
    var c = compareNaturalKeys(a.titleKey, b.titleKey)
    if (c != 0) return@Comparator c
    c = compareNaturalKeys(a.artistKey, b.artistKey)
    if (c != 0) return@Comparator c
    a.album.key.compareTo(b.album.key)
}

/**
 * Agrupa as faixas por álbum, ordenando álbuns e faixas de forma natural.
 * Faixas sem a etiqueta `album` são agrupadas pela pasta onde estão. Se um
 * álbum tiver artistas diferentes, o subtítulo vira "Vários artistas".
 *
 * As chaves naturais são calculadas uma vez por faixa/álbum (antes eram
 * recalculadas em cada comparação), mantendo a navegação fluida em bibliotecas grandes.
 */
fun groupTracksByAlbum(tracks: List<Track>): List<AlbumGroup> {
    val buckets = LinkedHashMap<String, MutableList<Track>>()
    for (track in tracks) {
        buckets.getOrPut(albumKey(track)) { ArrayList() }.add(track)
    }
    val sortedAlbums = ArrayList<AlbumSortEntry>(buckets.size)
    for ((key, grouped) in buckets) {
        val entries = grouped.mapTo(ArrayList(grouped.size)) { AlbumTrackEntry(it) }
        entries.sortWith(ALBUM_TRACK_ORDER)
        val ordered = entries.map { it.track }
        val album = AlbumGroup(
            key = key,
            title = albumTitle(ordered.first()),
            artist = summarizeArtist(ordered),
            tracks = ordered,
        )
        sortedAlbums.add(AlbumSortEntry(album, naturalKey(album.title), naturalKey(album.artist)))
    }
    sortedAlbums.sortWith(ALBUM_ORDER)
    return sortedAlbums.map { it.album }
}
