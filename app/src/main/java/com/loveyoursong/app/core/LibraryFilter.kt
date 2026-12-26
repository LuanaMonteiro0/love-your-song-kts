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

private fun queryTokens(query: String): List<String> {
    val normalized = normalizeText(query)
    if (normalized.isEmpty()) return emptyList()
    return normalized.split(' ').filter { it.isNotEmpty() }
}

private fun matches(
    track: Track,
    parentFolderKey: String?,
    filter: FilterMode,
    favoriteKeys: Set<String>,
    lrcStates: Map<String, String>,
    tokens: List<String>,
): Boolean {
    val key = track.key
    if (parentFolderKey != null && !PathTools.folderContains(parentFolderKey, track.folder)) return false
    when (filter) {
        FilterMode.FAVORITES -> if (key !in favoriteKeys) return false
        FilterMode.WITH_LYRICS -> if (key !in lrcStates) return false
        FilterMode.WITHOUT_LYRICS -> if (key in lrcStates) return false
        FilterMode.ALL -> Unit
    }
    if (tokens.isNotEmpty()) {
        val blob = track.searchBlob()
        for (token in tokens) {
            if (token !in blob) return false
        }
    }
    return true
}

/** Uma faixa aparece na lista se passa por pasta, filtro e busca (tokens com E lógico). */
fun trackMatches(
    track: Track,
    folder: String?,
    filter: FilterMode,
    favoriteKeys: Set<String>,
    lrcStates: Map<String, String>,
    query: String,
): Boolean = matches(
    track = track,
    parentFolderKey = folder?.let { PathTools.folderKeyOfFolder(it) },
    filter = filter,
    favoriteKeys = favoriteKeys,
    lrcStates = lrcStates,
    tokens = queryTokens(query),
)

fun filterTracks(
    tracks: List<Track>,
    folder: String?,
    filter: FilterMode,
    favoriteKeys: Set<String>,
    lrcStates: Map<String, String>,
    query: String,
): List<Track> {
    val parentFolderKey = folder?.let { PathTools.folderKeyOfFolder(it) }
    val tokens = queryTokens(query)
    val out = ArrayList<Track>(tracks.size)
    for (track in tracks) {
        if (matches(track, parentFolderKey, filter, favoriteKeys, lrcStates, tokens)) out.add(track)
    }
    return out
}
