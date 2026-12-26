package com.loveyoursong.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loveyoursong.app.AlbumViewMode
import com.loveyoursong.app.AppController
import com.loveyoursong.app.NavSection
import com.loveyoursong.app.core.AlbumGroup
import com.loveyoursong.app.core.FilterMode
import com.loveyoursong.app.core.PathTools
import com.loveyoursong.app.core.SortMode
import com.loveyoursong.app.core.Track
import com.loveyoursong.app.core.filterTracks
import com.loveyoursong.app.core.formatTime
import com.loveyoursong.app.core.formatTotalTime

/** Página principal da biblioteca (também usada por Álbuns, Favoritas e Pasta). */
@Composable
fun LibraryPage(compact: Boolean, short: Boolean, onMenu: (() -> Unit)?) {
    val controller = LocalAppController.current
    val actions = LocalActions.current
    val nav by controller.nav.collectAsStateWithLifecycle()
    val allTracks by controller.tracks.collectAsStateWithLifecycle()
    val filter by controller.filterMode.collectAsStateWithLifecycle()
    val favorites by controller.favorites.collectAsStateWithLifecycle()
    val lrcStates by controller.lrcStates.collectAsStateWithLifecycle()
    val query by controller.searchQuery.collectAsStateWithLifecycle()
    val albumView by controller.albumView.collectAsStateWithLifecycle()
    val selectedAlbumKey by controller.selectedAlbumKey.collectAsStateWithLifecycle()
    val scanning by controller.scanning.collectAsStateWithLifecycle()
    val firstScanDone by controller.firstScanDone.collectAsStateWithLifecycle()
    val folders by controller.folders.collectAsStateWithLifecycle()
    val sortMode by controller.sortMode.collectAsStateWithLifecycle()
    val recentKeys by controller.recentKeys.collectAsStateWithLifecycle()
    val playCounts by controller.playCounts.collectAsStateWithLifecycle()
    var selectionMode by remember { mutableStateOf(false) }
    var selectedKeys by remember { mutableStateOf(emptySet<String>()) }
    var shortSearchOpen by remember { mutableStateOf(false) }

    val section = nav.section
    val folder = if (section == NavSection.FOLDER) nav.folder else null
    val hp = if (compact) 16.dp else 28.dp

    LaunchedEffect(section, folder) {
        selectionMode = false
        selectedKeys = emptySet()
    }

    val scopeTracks = remember(allTracks, folder) { controller.scopeTracksFor(folder) }
    // Lista base (pasta + busca) reaproveitada pelos chips e pelas abas de faixas/álbuns.
    val base = remember(allTracks, folder, query) { controller.libraryBaseTracks(folder, query) }
    val sortedLibrary = remember(allTracks, folder, filter, favorites, lrcStates, query, sortMode) {
        controller.sortedLibraryTracks(folder, query)
    }
    val visible = when (section) {
        NavSection.RECENT -> remember(allTracks, recentKeys, filter, favorites, lrcStates, query) {
            filterTracks(controller.recentTracks(), null, filter, favorites, lrcStates, query)
        }
        NavSection.TOP_PLAYED -> remember(allTracks, playCounts, filter, favorites, lrcStates, query) {
            filterTracks(controller.mostPlayedTracks(), null, filter, favorites, lrcStates, query)
        }
        NavSection.PLAYLIST -> emptyList()
        else -> sortedLibrary
    }
    val showAlbums = when (section) {
        NavSection.ALBUMS -> true
        NavSection.LIBRARY, NavSection.FOLDER -> albumView == AlbumViewMode.ALBUMS || albumView == AlbumViewMode.DETAIL
        else -> false
    }
    val albums = remember(visible, showAlbums, section, filter, query, folder) {
        if (showAlbums) controller.currentAlbums() else emptyList()
    }
    val detailAlbum = remember(albums, selectedAlbumKey, albumView) {
        if (albumView == AlbumViewMode.DETAIL) albums.firstOrNull { it.key == selectedAlbumKey } else null
    }
    val librarySubtitle = remember(allTracks, folder) { controller.librarySummary(folder) }

    val title: String
    val subtitle: String
    when (section) {
        NavSection.ALBUMS -> {
            val n = albums.size
            title = "Álbuns"
            subtitle = "$n ${plural(n, "álbum", "álbuns")} · ${visible.size} ${plural(visible.size, "música", "músicas")}"
        }
        NavSection.FAVORITES -> {
            val n = scopeTracks.count { it.key in favorites }
            title = "Favoritas"
            subtitle = if (n == 1) "1 música favorita" else "$n músicas favoritas"
        }
        NavSection.FOLDER -> {
            title = folder?.let { PathTools.folderDisplayName(PathTools.folderKeyOfFolder(it)) } ?: "Pasta"
            subtitle = librarySubtitle
        }
        NavSection.RECENT -> {
            val n = visible.size
            title = "Recentes"
            subtitle = if (n == 0) "As músicas que você ouvir aparecem aqui" else "$n ${plural(n, "música", "músicas")} · das mais recentes para as mais antigas"
        }
        NavSection.TOP_PLAYED -> {
            val n = visible.size
            title = "Mais tocadas"
            subtitle = if (n == 0) "Seu ranking de reprodução aparece aqui" else "$n ${plural(n, "música", "músicas")} · da mais tocada para a menos tocada"
        }
        else -> {
            title = "Biblioteca"
            subtitle = if (scopeTracks.isEmpty()) "Sua coleção de músicas" else librarySubtitle
        }
    }

    val hasLibrary = allTracks.isNotEmpty()
    val showSearch = hasLibrary && section != NavSection.FAVORITES
    val searchExpanded = showSearch && (!short || shortSearchOpen || query.isNotEmpty())
    val showViewToggle = hasLibrary &&
        (section == NavSection.LIBRARY || section == NavSection.FOLDER) &&
        detailAlbum == null && !selectionMode

    Column(Modifier.fillMaxSize().padding(horizontal = hp)) {
        PageHeader(title = title, subtitle = subtitle, compact = compact, onMenu = onMenu, short = short) {
            if (short && showSearch) {
                IconBtn(
                    icon = AppIcons.search,
                    contentDescription = if (searchExpanded) "Fechar busca" else "Buscar",
                    onClick = {
                        if (searchExpanded) {
                            shortSearchOpen = false
                            controller.searchQuery.value = ""
                        } else {
                            shortSearchOpen = true
                        }
                    },
                    tint = if (searchExpanded) C.Accent else C.Muted,
                    size = 38.dp,
                    iconSize = 18.dp,
                )
            }
            if (hasLibraryForSort(section, allTracks)) {
                IconBtn(
                    icon = AppIcons.sort,
                    contentDescription = "Ordenar biblioteca",
                    onClick = { actions.showDialog(AppDialog.SortPicker) },
                    tint = if (sortMode != SortMode.TITLE_ASC) C.Accent else C.Muted,
                    size = 38.dp,
                    iconSize = 18.dp,
                )
            }
            if (scanning) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = C.Accent, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                    if (!compact) {
                        Spacer(Modifier.width(8.dp))
                        Text("Analisando…", color = C.Muted, fontSize = 12.5.sp)
                    }
                }
            } else if (folders.isNotEmpty()) {
                IconBtn(AppIcons.repeat, "Atualizar biblioteca", { controller.startScan() }, tint = C.Muted, size = 38.dp, iconSize = 18.dp)
            }
        }

        if (searchExpanded) {
            Spacer(Modifier.height(if (short) 4.dp else 6.dp))
            AppTextField(
                value = query,
                onValueChange = { controller.searchQuery.value = it },
                modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth(),
                placeholder = "Buscar por título, artista ou álbum",
                leadingIcon = AppIcons.search,
                trailing = if (query.isNotEmpty()) {
                    {
                        IconBtn(AppIcons.x, "Limpar busca", { controller.searchQuery.value = "" }, tint = C.Muted, size = 30.dp, iconSize = 16.dp)
                    }
                } else null,
            )
        }

        if (hasLibrary && (section == NavSection.LIBRARY || section == NavSection.FOLDER)) {
            Spacer(Modifier.height(if (short) 6.dp else 10.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (folder != null) {
                    FilterChip(
                        label = PathTools.folderDisplayName(PathTools.folderKeyOfFolder(folder)),
                        selected = false,
                        onClick = { controller.goLibrary() },
                        icon = AppIcons.x,
                    )
                }
                FilterChip("Tudo", filter == FilterMode.ALL, { controller.setFilter(FilterMode.ALL) }, count = base.size)
                FilterChip("Favoritas", filter == FilterMode.FAVORITES, { controller.setFilter(FilterMode.FAVORITES) }, count = base.count { it.key in favorites }, icon = AppIcons.heart)
                FilterChip("Com letra", filter == FilterMode.WITH_LYRICS, { controller.setFilter(FilterMode.WITH_LYRICS) }, count = base.count { it.key in lrcStates }, icon = AppIcons.lyrics)
                FilterChip("Sem letra", filter == FilterMode.WITHOUT_LYRICS, { controller.setFilter(FilterMode.WITHOUT_LYRICS) }, count = base.count { it.key !in lrcStates })
                if (short && showViewToggle) {
                    ViewToggle(
                        albumsSelected = albumView == AlbumViewMode.ALBUMS,
                        onTracks = { controller.setAlbumView(AlbumViewMode.TRACKS) },
                        onAlbums = { controller.setAlbumView(AlbumViewMode.ALBUMS) },
                    )
                }
            }
        }

        val listSelectable = section != NavSection.ALBUMS && section != NavSection.PLAYLIST &&
            detailAlbum == null && !showAlbums
        if (selectionMode && listSelectable) {
            val selectedTracks = visible.filter { it.key in selectedKeys }
            val n = selectedTracks.size
            Spacer(Modifier.height(if (short) 4.dp else 8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBtn(AppIcons.x, "Cancelar seleção", {
                    selectionMode = false
                    selectedKeys = emptySet()
                }, tint = C.Text, size = 36.dp, iconSize = 18.dp)
                Spacer(Modifier.width(4.dp))
                Text(
                    "$n ${plural(n, "selecionada", "selecionadas")}",
                    color = C.Text,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    modifier = Modifier.weight(1f),
                )
                FilterChip(
                    label = "Favoritar",
                    selected = false,
                    onClick = {
                        controller.addFavorites(selectedTracks)
                        selectionMode = false
                        selectedKeys = emptySet()
                    },
                    icon = AppIcons.heart,
                )
            }
            Spacer(Modifier.height(if (short) 4.dp else 6.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilterChip(
                    label = "Tocar em seguida",
                    selected = false,
                    onClick = {
                        controller.playNextTracks(selectedTracks)
                        selectionMode = false
                        selectedKeys = emptySet()
                    },
                    icon = AppIcons.list,
                )
                FilterChip(
                    label = "Adicionar à playlist",
                    selected = false,
                    onClick = {
                        actions.showDialog(AppDialog.AddTracksToPlaylist(selectedTracks))
                        selectionMode = false
                        selectedKeys = emptySet()
                    },
                    icon = AppIcons.playlist,
                )
                FilterChip(
                    label = "Limpar seleção",
                    selected = false,
                    onClick = { selectedKeys = emptySet() },
                    icon = AppIcons.x,
                )
            }
        }

        if (showViewToggle && !short) {
            Spacer(Modifier.height(10.dp))
            ViewToggle(
                albumsSelected = albumView == AlbumViewMode.ALBUMS,
                onTracks = { controller.setAlbumView(AlbumViewMode.TRACKS) },
                onAlbums = { controller.setAlbumView(AlbumViewMode.ALBUMS) },
            )
        }

        Spacer(Modifier.height(if (short) 6.dp else 10.dp))

        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val albumCols = when {
                maxWidth >= 1120.dp -> 5
                maxWidth >= 860.dp -> 4
                maxWidth >= 600.dp -> 3
                else -> 2
            }
            val trackCols = if (maxWidth >= 980.dp) 2 else 1

            when {
                !firstScanDone && allTracks.isEmpty() -> ScanningState(hp = 0.dp)
                folders.isEmpty() -> EmptyState(
                    icon = AppIcons.folderPlus,
                    title = "Sua biblioteca está vazia",
                    message = "Adicione uma pasta com músicas para começar. O app lê MP3, FLAC, WAV, OGG, OPUS, M4A e AAC, e reconhece letras .lrc e capas da pasta automaticamente.",
                    actionText = "Adicionar pasta",
                    actionIcon = AppIcons.folderPlus,
                    onAction = actions.pickFolder,
                )
                allTracks.isEmpty() && scanning -> ScanningState(hp = 0.dp)
                allTracks.isEmpty() -> EmptyState(
                    icon = AppIcons.music,
                    title = "Nenhuma música encontrada",
                    message = "As pastas adicionadas não têm arquivos de áudio suportados. Confira se as músicas estão em pastas acessíveis ou adicione outra pasta.",
                    actionText = "Adicionar pasta",
                    actionIcon = AppIcons.folderPlus,
                    onAction = actions.pickFolder,
                )
                detailAlbum != null -> AlbumDetail(
                    album = detailAlbum,
                    compact = compact,
                    onPlayTrack = { controller.playFromLibrary(it) },
                )
                showAlbums -> {
                    if (albums.isEmpty()) {
                        FilterEmptyState(
                            query = query,
                            filter = if (section == NavSection.ALBUMS) FilterMode.ALL else filter,
                            controller = controller,
                        )
                    } else {
                        AlbumsGrid(albums = albums, cols = albumCols, onOpen = { controller.openAlbum(it.key) })
                    }
                }
                section == NavSection.RECENT && visible.isEmpty() && query.isBlank() && filter == FilterMode.ALL -> EmptyState(
                    icon = AppIcons.clock,
                    title = "Nada tocado ainda",
                    message = "As músicas que você ouvir aparecem aqui, das mais recentes para as mais antigas.",
                )
                section == NavSection.TOP_PLAYED && visible.isEmpty() && query.isBlank() && filter == FilterMode.ALL -> EmptyState(
                    icon = AppIcons.audioLines,
                    title = "Sem ranking ainda",
                    message = "Quanto mais você ouve uma música, mais alto ela fica nesta lista.",
                )
                visible.isEmpty() -> FilterEmptyState(query = query, filter = filter, controller = controller)
                else -> TrackList(
                    tracks = visible,
                    cols = trackCols,
                    onPlay = { controller.playFromLibrary(it) },
                    selectionMode = selectionMode && listSelectable,
                    selectedKeys = selectedKeys,
                    onLongClickTrack = { track ->
                        if (!selectionMode) {
                            selectionMode = true
                            selectedKeys = setOf(track.key)
                        } else {
                            selectedKeys = if (track.key in selectedKeys) selectedKeys - track.key else selectedKeys + track.key
                        }
                    },
                    onSelectTrack = { track ->
                        selectedKeys = if (track.key in selectedKeys) selectedKeys - track.key else selectedKeys + track.key
                    },
                )
            }
        }
    }
}

@Composable
fun PageHeader(
    title: String,
    subtitle: String,
    compact: Boolean,
    onMenu: (() -> Unit)?,
    short: Boolean = false,
    trailing: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(
            top = when {
                short -> 6.dp
                compact -> 10.dp
                else -> 22.dp
            },
            bottom = if (short) 2.dp else 4.dp,
        ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (compact && onMenu != null) {
            IconBtn(AppIcons.list, "Abrir menu", onMenu, tint = C.Text, size = 40.dp)
            Spacer(Modifier.width(6.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = if (short) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!short) {
                Spacer(Modifier.height(3.dp))
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = C.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(8.dp))
        trailing()
        Spacer(Modifier.width(4.dp))
        // Atalho global: manter a tela acesa enquanto o app estiver em primeiro plano.
        HandsfreeToggle(compact = compact || short)
    }
}

private fun hasLibraryForSort(section: NavSection, tracks: List<Track>): Boolean =
    tracks.isNotEmpty() && (section == NavSection.LIBRARY || section == NavSection.FOLDER || section == NavSection.FAVORITES)

@Composable
private fun ScanningState(hp: Dp) {
    val controller = LocalAppController.current
    val progress by controller.scanProgress.collectAsStateWithLifecycle()
    val counts by controller.scanCounts.collectAsStateWithLifecycle()
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = hp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CircularProgressIndicator(color = C.Accent, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
        Spacer(Modifier.height(18.dp))
        Text("Analisando sua biblioteca…", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            if (counts.second > 0) "Lendo metadados: ${counts.first} de ${counts.second} arquivos" else "Procurando arquivos de música…",
            color = C.Muted,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(16.dp))
        LinearProgressIndicator(
            progress = { progress.coerceIn(0f, 1f) },
            modifier = Modifier.width(260.dp).clip(RoundedCornerShape(50)).height(6.dp),
            color = C.Accent,
            trackColor = C.SurfaceHover,
        )
    }
}

@Composable
private fun FilterEmptyState(query: String, filter: FilterMode, controller: AppController) {
    val searching = query.isNotBlank()
    when {
        searching -> EmptyState(
            icon = AppIcons.search,
            title = "Nada encontrado",
            message = "Nenhuma música corresponde a \"${query.trim()}\". Tente outros termos ou limpe a busca.",
            actionText = "Limpar busca",
            onAction = { controller.searchQuery.value = "" },
        )
        filter == FilterMode.WITH_LYRICS -> EmptyState(
            icon = AppIcons.lyrics,
            title = "Nenhuma música com letra",
            message = "Nenhuma música deste filtro tem arquivo .lrc na pasta ou letra associada.",
            actionText = "Ver tudo",
            onAction = { controller.setFilter(FilterMode.ALL) },
        )
        filter == FilterMode.WITHOUT_LYRICS -> EmptyState(
            icon = AppIcons.lyrics,
            title = "Todas têm letra",
            message = "Todas as músicas deste filtro já têm letra sincronizada ou simples.",
            actionText = "Ver tudo",
            onAction = { controller.setFilter(FilterMode.ALL) },
        )
        filter == FilterMode.FAVORITES -> EmptyState(
            icon = AppIcons.heart,
            title = "Nenhuma favorita por aqui",
            message = "Toque no coração de uma música para guardá-la nas favoritas.",
            actionText = "Ver tudo",
            onAction = { controller.setFilter(FilterMode.ALL) },
        )
        else -> EmptyState(icon = AppIcons.music, title = "Nada para mostrar", message = "Nenhuma música corresponde a este filtro.")
    }
}

@Composable
private fun AlbumsGrid(albums: List<AlbumGroup>, cols: Int, onOpen: (AlbumGroup) -> Unit) {
    val rows = remember(albums, cols) { albums.chunked(cols) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        itemsIndexed(rows) { _, row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                row.forEach { album ->
                    AlbumCard(album, onClick = { onOpen(album) }, modifier = Modifier.weight(1f))
                }
                repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** Lista de faixas em uma ou duas colunas (reutilizada pela biblioteca e playlists). */
@Composable
fun TrackList(
    tracks: List<Track>,
    cols: Int,
    onPlay: (Track) -> Unit,
    modifier: Modifier = Modifier,
    numbered: Boolean = false,
    showAlbum: Boolean = true,
    playlistId: String? = null,
    selectionMode: Boolean = false,
    selectedKeys: Set<String> = emptySet(),
    onLongClickTrack: ((Track) -> Unit)? = null,
    onSelectTrack: ((Track) -> Unit)? = null,
) {
    val controller = LocalAppController.current
    val favorites by controller.favorites.collectAsStateWithLifecycle()
    val lrcStates by controller.lrcStates.collectAsStateWithLifecycle()
    val playbackState = controller.engine.state.collectAsStateWithLifecycle()
    val currentTrackKey by remember(playbackState) { derivedStateOf { playbackState.value.track?.key } }
    val isPlaying by remember(playbackState) { derivedStateOf { playbackState.value.isPlaying } }
    val effectiveCols = if (numbered) 1 else cols.coerceAtLeast(1)
    val rows = remember(tracks, effectiveCols) { tracks.chunked(effectiveCols) }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        itemsIndexed(rows) { rowIndex, row ->
            if (effectiveCols == 1) {
                val track = row[0]
                TrackRow(
                    track = track,
                    isCurrent = currentTrackKey == track.key,
                    isPlaying = isPlaying,
                    isFavorite = track.key in favorites,
                    lrcKind = lrcStates[track.key],
                    onPlay = { onPlay(track) },
                    number = if (numbered) rowIndex + 1 else null,
                    showAlbum = showAlbum,
                    playlistId = playlistId,
                    selected = track.key in selectedKeys,
                    selectionMode = selectionMode,
                    onLongClick = onLongClickTrack?.let { callback -> { callback(track) } },
                    onSelectClick = onSelectTrack?.let { callback -> { callback(track) } },
                )
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { track ->
                        TrackRow(
                            track = track,
                            isCurrent = currentTrackKey == track.key,
                            isPlaying = isPlaying,
                            isFavorite = track.key in favorites,
                            lrcKind = lrcStates[track.key],
                            onPlay = { onPlay(track) },
                            modifier = Modifier.weight(1f),
                            showAlbum = showAlbum,
                            playlistId = playlistId,
                            selected = track.key in selectedKeys,
                            selectionMode = selectionMode,
                            onLongClick = onLongClickTrack?.let { callback -> { callback(track) } },
                            onSelectClick = onSelectTrack?.let { callback -> { callback(track) } },
                        )
                    }
                    repeat(effectiveCols - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }
    }
}

@Composable
private fun AlbumDetail(album: AlbumGroup, compact: Boolean, onPlayTrack: (Track) -> Unit) {
    val controller = LocalAppController.current
    val favorites by controller.favorites.collectAsStateWithLifecycle()
    val lrcStates by controller.lrcStates.collectAsStateWithLifecycle()
    val playbackState = controller.engine.state.collectAsStateWithLifecycle()
    val currentTrackKey by remember(playbackState) { derivedStateOf { playbackState.value.track?.key } }
    val isPlaying by remember(playbackState) { derivedStateOf { playbackState.value.isPlaying } }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        item {
            Column(Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { controller.closeAlbum() }
                        .padding(horizontal = 6.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(AppIcons.arrowLeft, contentDescription = null, tint = C.Accent, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Álbuns", color = C.Accent, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                }
                Spacer(Modifier.height(8.dp))
                if (compact) {
                    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                        CoverImage(album.coverTrack, Modifier.size(170.dp), corner = 18.dp, px = 512)
                        Spacer(Modifier.height(14.dp))
                        AlbumInfo(album, centered = true, modifier = Modifier.fillMaxWidth())
                    }
                } else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                        CoverImage(album.coverTrack, Modifier.size(176.dp), corner = 18.dp, px = 512)
                        Spacer(Modifier.width(22.dp))
                        AlbumInfo(album, centered = false, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        itemsIndexed(album.tracks) { index, track ->
            TrackRow(
                track = track,
                isCurrent = currentTrackKey == track.key,
                isPlaying = isPlaying,
                isFavorite = track.key in favorites,
                lrcKind = lrcStates[track.key],
                onPlay = { onPlayTrack(track) },
                number = index + 1,
                showAlbum = false,
            )
        }
    }
}

@Composable
private fun AlbumInfo(album: AlbumGroup, centered: Boolean, modifier: Modifier = Modifier) {
    val controller = LocalAppController.current
    Column(
        modifier = modifier,
        horizontalAlignment = if (centered) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Text(
            album.title,
            style = MaterialTheme.typography.headlineMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = if (centered) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Start,
        )
        Spacer(Modifier.height(4.dp))
        Text(album.artist.ifBlank { "Artista desconhecido" }, color = C.TextSoft, fontSize = 14.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(4.dp))
        Text(
            "${album.count} ${plural(album.count, "música", "músicas")} · ${formatTotalTime(album.totalDurationMs)}",
            color = C.Muted,
            fontSize = 12.5.sp,
            maxLines = 1,
        )
        Spacer(Modifier.height(12.dp))
        AppButton("Tocar álbum", { controller.playAlbum(album) }, icon = AppIcons.play)
    }
}
