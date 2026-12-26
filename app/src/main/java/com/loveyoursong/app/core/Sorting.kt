package com.loveyoursong.app.core

/** Modos de ordenação da biblioteca (persistidos pelo Store). */
enum class SortMode(val key: String, val label: String) {
    TITLE_ASC("title_asc", "Título (A–Z)"),
    TITLE_DESC("title_desc", "Título (Z–A)"),
    ARTIST_ASC("artist_asc", "Artista (A–Z)"),
    ARTIST_DESC("artist_desc", "Artista (Z–A)"),
    ALBUM_ASC("album_asc", "Álbum (A–Z)"),
    ALBUM_DESC("album_desc", "Álbum (Z–A)"),
    DURATION_DESC("duration_desc", "Duração (maior primeiro)"),
    DURATION_ASC("duration_asc", "Duração (menor primeiro)"),
    RECENT("recent", "Arquivo mais recente"),
    ;

    companion object {
        val DEFAULT: SortMode = TITLE_ASC

        fun fromKey(key: String?): SortMode = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

private class SortEntry(val track: Track) {
    val titleKey = naturalKey(track.title.ifBlank { track.stem })
    val artistKey = naturalKey(track.artist.ifBlank { UNKNOWN_ARTIST })
    val albumKey = naturalKey(track.album.trim().ifBlank { UNKNOWN_ALBUM })
    val pathKey = track.key
}

/**
 * Ordena uma lista de faixas de acordo com o modo escolhido (ordem natural e estável).
 * As chaves normalizadas são preparadas uma única vez por faixa, evitando normalizar
 * e criar expressões regulares em cada comparação da ordenação.
 */
fun sortTracks(tracks: List<Track>, mode: SortMode): List<Track> {
    if (tracks.size < 2) return tracks.toList()
    val entries = tracks.mapTo(ArrayList(tracks.size)) { SortEntry(it) }
    entries.sortWith(Comparator { a, b ->
        val primary = when (mode) {
            SortMode.TITLE_ASC -> compareNaturalKeys(a.titleKey, b.titleKey)
            SortMode.TITLE_DESC -> compareNaturalKeys(b.titleKey, a.titleKey)
            SortMode.ARTIST_ASC -> compareNaturalKeys(a.artistKey, b.artistKey)
                .takeIf { it != 0 } ?: compareNaturalKeys(a.titleKey, b.titleKey)
            SortMode.ARTIST_DESC -> compareNaturalKeys(b.artistKey, a.artistKey)
                .takeIf { it != 0 } ?: compareNaturalKeys(a.titleKey, b.titleKey)
            SortMode.ALBUM_ASC -> compareNaturalKeys(a.albumKey, b.albumKey)
                .takeIf { it != 0 } ?: compareNaturalKeys(a.titleKey, b.titleKey)
            SortMode.ALBUM_DESC -> compareNaturalKeys(b.albumKey, a.albumKey)
                .takeIf { it != 0 } ?: compareNaturalKeys(a.titleKey, b.titleKey)
            SortMode.DURATION_DESC -> b.track.durationMs.compareTo(a.track.durationMs)
                .takeIf { it != 0 } ?: compareNaturalKeys(a.titleKey, b.titleKey)
            SortMode.DURATION_ASC -> a.track.durationMs.compareTo(b.track.durationMs)
                .takeIf { it != 0 } ?: compareNaturalKeys(a.titleKey, b.titleKey)
            SortMode.RECENT -> b.track.mtime.compareTo(a.track.mtime)
                .takeIf { it != 0 } ?: compareNaturalKeys(a.titleKey, b.titleKey)
        }
        if (primary != 0) return@Comparator primary
        val title = compareNaturalKeys(a.titleKey, b.titleKey)
        if (title != 0) return@Comparator title
        a.pathKey.compareTo(b.pathKey)
    })
    return entries.map { it.track }
}
