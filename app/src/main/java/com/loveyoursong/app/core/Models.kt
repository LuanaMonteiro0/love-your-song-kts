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
    val key: String get() = PathTools.normalizeKey(path)
    val folder: String get() = PathTools.folderKey(path)
    val stem: String get() = PathTools.fileStem(path)

    val formatLabel: String
        get() {
            val parts = ArrayList<String>()
            val fmt = format.ifBlank { PathTools.extension(path).uppercase() }.ifBlank { "ÁUDIO" }
            parts.add(fmt)
            if (sampleRate > 0) parts.add(formatSampleRate(sampleRate))
            if (bitsPerSample > 0) parts.add("$bitsPerSample bits")
            return parts.joinToString(" · ")
        }

    fun searchBlob(): String = normalizeText("$title $artist $album ${PathTools.fileStem(path)}")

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

private fun summarizeArtist(tracks: List<Track>): String {
    val artists = LinkedHashMap<String, String>()
    for (track in tracks) {
        val name = track.artist.trim()
        if (isUnknownArtist(name)) continue
        artists.putIfAbsent(normalizeText(name), name)
    }
    if (artists.isEmpty()) return UNKNOWN_ARTIST
    if (artists.size == 1) return artists.values.first()
    return VARIOUS_ARTISTS
}

private val TRACK_ORDER: Comparator<Track> = Comparator { a, b ->
    val na = maxOf(0, a.trackNo)
    val nb = maxOf(0, b.trackNo)
    val aHas = if (na > 0) 0 else 1
    val bHas = if (nb > 0) 0 else 1
    if (aHas != bHas) return@Comparator aHas - bHas
    if (na != nb) return@Comparator na - nb
    var c = compareNatural(a.title.ifBlank { PathTools.fileStem(a.path) }, b.title.ifBlank { PathTools.fileStem(b.path) })
    if (c != 0) return@Comparator c
    c = compareNatural(PathTools.fileName(a.path), PathTools.fileName(b.path))
    c
}

/**
 * Agrupa as faixas por álbum, ordenando álbuns e faixas de forma natural.
 * Faixas sem a etiqueta `album` são agrupadas pela pasta onde estão. Se um
 * álbum tiver artistas diferentes, o subtítulo vira "Vários artistas".
 */
fun groupTracksByAlbum(tracks: List<Track>): List<AlbumGroup> {
    val buckets = LinkedHashMap<String, MutableList<Track>>()
    for (track in tracks) {
        buckets.getOrPut(albumKey(track)) { ArrayList() }.add(track)
    }
    val albums = ArrayList<AlbumGroup>(buckets.size)
    for ((key, grouped) in buckets) {
        val ordered = grouped.sortedWith(TRACK_ORDER)
        albums.add(
            AlbumGroup(
                key = key,
                title = albumTitle(ordered.first()),
                artist = summarizeArtist(ordered),
                tracks = ordered,
            )
        )
    }
    albums.sortWith(Comparator { a, b ->
        var c = compareNatural(a.title, b.title)
        if (c != 0) return@Comparator c
        c = compareNatural(a.artist, b.artist)
        if (c != 0) return@Comparator c
        a.key.compareTo(b.key)
    })
    return albums
}
