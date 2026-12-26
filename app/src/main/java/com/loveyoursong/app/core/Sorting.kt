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

private fun titleOf(track: Track): String = track.title.ifBlank { PathTools.fileStem(track.path) }

private fun albumOf(track: Track): String = track.album.trim().ifBlank { UNKNOWN_ALBUM }

/** Ordena uma lista de faixas de acordo com o modo escolhido (ordem natural e estável). */
fun sortTracks(tracks: List<Track>, mode: SortMode): List<Track> {
    if (tracks.size < 2) return tracks.toList()
    val comparator = when (mode) {
        SortMode.TITLE_ASC -> Comparator<Track> { a, b -> compareNatural(titleOf(a), titleOf(b)) }
        SortMode.TITLE_DESC -> Comparator<Track> { a, b -> compareNatural(titleOf(b), titleOf(a)) }
        SortMode.ARTIST_ASC -> Comparator<Track> { a, b ->
            var c = compareNatural(a.artist.ifBlank { UNKNOWN_ARTIST }, b.artist.ifBlank { UNKNOWN_ARTIST })
            if (c == 0) c = compareNatural(titleOf(a), titleOf(b))
            c
        }
        SortMode.ARTIST_DESC -> Comparator<Track> { a, b ->
            var c = compareNatural(b.artist.ifBlank { UNKNOWN_ARTIST }, a.artist.ifBlank { UNKNOWN_ARTIST })
            if (c == 0) c = compareNatural(titleOf(a), titleOf(b))
            c
        }
        SortMode.ALBUM_ASC -> Comparator<Track> { a, b ->
            var c = compareNatural(albumOf(a), albumOf(b))
            if (c == 0) c = compareNatural(titleOf(a), titleOf(b))
            c
        }
        SortMode.ALBUM_DESC -> Comparator<Track> { a, b ->
            var c = compareNatural(albumOf(b), albumOf(a))
            if (c == 0) c = compareNatural(titleOf(a), titleOf(b))
            c
        }
        SortMode.DURATION_DESC -> Comparator<Track> { a, b ->
            var c = b.durationMs.compareTo(a.durationMs)
            if (c == 0) c = compareNatural(titleOf(a), titleOf(b))
            c
        }
        SortMode.DURATION_ASC -> Comparator<Track> { a, b ->
            var c = a.durationMs.compareTo(b.durationMs)
            if (c == 0) c = compareNatural(titleOf(a), titleOf(b))
            c
        }
        SortMode.RECENT -> Comparator<Track> { a, b ->
            var c = b.mtime.compareTo(a.mtime)
            if (c == 0) c = compareNatural(titleOf(a), titleOf(b))
            c
        }
    }
    return tracks.sortedWith(comparator.thenByNaturalTitle())
}

private fun Comparator<Track>.thenByNaturalTitle(): Comparator<Track> =
    Comparator { a, b ->
        val first = compare(a, b)
        if (first != 0) first
        else compareNatural(titleOf(a), titleOf(b)).let { second ->
            if (second != 0) second else PathTools.normalizeKey(a.path).compareTo(PathTools.normalizeKey(b.path))
        }
    }
