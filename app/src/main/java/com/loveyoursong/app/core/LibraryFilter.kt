package com.loveyoursong.app.core

/** Filtros da biblioteca: tudo, favoritas, com letra e sem letra. */
enum class FilterMode(val storageKey: String, val label: String) {
    ALL("all", "Tudo"),
    FAVORITES("favorites", "Favoritas"),
    WITH_LYRICS("with", "Com letra"),
    WITHOUT_LYRICS("without", "Sem letra");

    companion object {
        fun fromKey(key: String?): FilterMode = entries.firstOrNull { it.storageKey == key } ?: ALL
    }
}

/** Uma faixa aparece na lista se passa por pasta, filtro e busca (tokens com E lógico). */
fun trackMatches(
    track: Track,
    folder: String?,
    filter: FilterMode,
    favoriteKeys: Set<String>,
    lrcStates: Map<String, String>,
    query: String,
): Boolean {
    val key = track.key
    if (folder != null && !PathTools.isUnder(track.path, folder)) return false
    when (filter) {
        FilterMode.FAVORITES -> if (key !in favoriteKeys) return false
        FilterMode.WITH_LYRICS -> if (key !in lrcStates) return false
        FilterMode.WITHOUT_LYRICS -> if (key in lrcStates) return false
        FilterMode.ALL -> Unit
    }
    val normalizedQuery = normalizeText(query)
    if (normalizedQuery.isNotEmpty()) {
        val blob = track.searchBlob()
        for (token in normalizedQuery.split(' ')) {
            if (token.isNotEmpty() && token !in blob) return false
        }
    }
    return true
}

fun filterTracks(
    tracks: List<Track>,
    folder: String?,
    filter: FilterMode,
    favoriteKeys: Set<String>,
    lrcStates: Map<String, String>,
    query: String,
): List<Track> = tracks.filter { trackMatches(it, folder, filter, favoriteKeys, lrcStates, query) }
