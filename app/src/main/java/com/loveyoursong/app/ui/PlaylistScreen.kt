package com.loveyoursong.app.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loveyoursong.app.core.formatTotalTime

@Composable
fun PlaylistPage(compact: Boolean, short: Boolean, onMenu: (() -> Unit)?) {
    val controller = LocalAppController.current
    val actions = LocalActions.current
    val nav by controller.nav.collectAsStateWithLifecycle()
    val playlists by controller.playlists.collectAsStateWithLifecycle()
    val libTracks by controller.tracks.collectAsStateWithLifecycle()
    val favorites by controller.favorites.collectAsStateWithLifecycle()
    val lrcStates by controller.lrcStates.collectAsStateWithLifecycle()
    val playbackState = controller.engine.state.collectAsStateWithLifecycle()
    val currentTrackKey by remember(playbackState) { derivedStateOf { playbackState.value.track?.key } }
    val isPlaying by remember(playbackState) { derivedStateOf { playbackState.value.isPlaying } }
    val hp = if (compact) 16.dp else 28.dp
    val dragThreshold = with(LocalDensity.current) { 64.dp.toPx() }

    val playlist = playlists.firstOrNull { it.id == nav.playlistId }
    if (playlist == null) {
        LaunchedEffect(nav.playlistId) { controller.goLibrary() }
        return
    }
    val (tracks, missing) = remember(playlist, libTracks) { controller.playlistTracks(playlist.id) }
    val n = tracks.size
    val subtitle = buildString {
        append("$n ${plural(n, "música", "músicas")}")
        if (tracks.isNotEmpty()) append(" · ${formatTotalTime(tracks.sumOf { maxOf(0L, it.durationMs) })}")
        if (missing > 0) append(" · $missing ${plural(missing, "ausente", "ausentes")}")
    }

    Column(Modifier.fillMaxSize().padding(horizontal = hp)) {
        PageHeader(title = playlist.name, subtitle = subtitle, compact = compact, onMenu = onMenu, short = short) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                AppButton(
                    text = "Tocar",
                    onClick = { controller.playPlaylist(playlist.id) },
                    icon = AppIcons.play,
                    enabled = tracks.isNotEmpty(),
                    compact = compact,
                )
                IconBtn(
                    AppIcons.edit,
                    "Renomear playlist",
                    { actions.showDialog(AppDialog.RenamePlaylist(playlist)) },
                    tint = C.Muted,
                    size = 38.dp,
                    iconSize = 18.dp,
                )
                IconBtn(
                    AppIcons.trash,
                    "Excluir playlist",
                    { actions.showDialog(AppDialog.DeletePlaylist(playlist)) },
                    tint = C.Muted,
                    size = 38.dp,
                    iconSize = 18.dp,
                )
            }
        }
        Spacer(Modifier.height(if (short) 6.dp else 10.dp))

        when {
            tracks.isEmpty() && playlist.tracks.isEmpty() -> EmptyState(
                icon = AppIcons.playlist,
                title = "Playlist vazia",
                message = "Adicione músicas da biblioteca pelo menu de cada faixa (⋯ → Adicionar à playlist).",
                actionText = "Ir para a biblioteca",
                actionIcon = AppIcons.library,
                onAction = {
                    controller.searchQuery.value = ""
                    controller.goLibrary()
                },
            )
            tracks.isEmpty() -> EmptyState(
                icon = AppIcons.alert,
                title = "Músicas não encontradas",
                message = "As ${playlist.tracks.size} músicas desta playlist não estão disponíveis agora. Verifique se as pastas continuam adicionadas à biblioteca.",
                actionText = "Ir para a biblioteca",
                actionIcon = AppIcons.library,
                onAction = {
                    controller.searchQuery.value = ""
                    controller.goLibrary()
                },
            )
            else -> {
                if (missing > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(AppIcons.alert, contentDescription = null, tint = C.Info, modifier = Modifier.size(15.dp))
                        Text(
                            if (missing == 1) "1 música não foi encontrada e foi ignorada." else "$missing músicas não foram encontradas e foram ignoradas.",
                            color = C.Muted,
                            fontSize = 12.5.sp,
                        )
                    }
                }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    itemsIndexed(tracks, key = { _, track -> track.key }) { index, track ->
                        TrackRow(
                            track = track,
                            isCurrent = currentTrackKey == track.key,
                            isPlaying = isPlaying,
                            isFavorite = track.key in favorites,
                            lrcKind = lrcStates[track.key],
                            onPlay = { controller.playPlaylist(playlist.id, track.path) },
                            number = index + 1,
                            showAlbum = true,
                            playlistId = playlist.id,
                            dragHandle = {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .pointerInput(track.key, playlist.id, dragThreshold) {
                                            var acc = 0f
                                            fun move(delta: Int): Boolean {
                                                val stored = controller.playlists.value
                                                    .firstOrNull { it.id == playlist.id }?.tracks ?: return false
                                                val pos = stored.indexOf(track.path)
                                                val target = pos + delta
                                                if (pos < 0 || target !in stored.indices) return false
                                                controller.movePlaylistTrack(playlist.id, track, delta)
                                                return true
                                            }
                                            detectDragGestures(
                                                onDragStart = { acc = 0f },
                                                onDrag = { change, drag ->
                                                    change.consume()
                                                    acc += drag.y
                                                    var guard = 0
                                                    while (acc >= dragThreshold && guard < 4) {
                                                        guard++
                                                        if (move(+1)) acc -= dragThreshold else { acc = 0f; break }
                                                    }
                                                    while (acc <= -dragThreshold && guard < 8) {
                                                        guard++
                                                        if (move(-1)) acc += dragThreshold else { acc = 0f; break }
                                                    }
                                                },
                                            )
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        AppIcons.grip,
                                        contentDescription = "Arrastar para reordenar",
                                        tint = C.Muted,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}
