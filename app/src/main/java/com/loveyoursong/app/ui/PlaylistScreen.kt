package com.loveyoursong.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loveyoursong.app.core.formatTotalTime

@Composable
fun PlaylistPage(compact: Boolean, onMenu: (() -> Unit)?) {
    val controller = LocalAppController.current
    val actions = LocalActions.current
    val nav by controller.nav.collectAsStateWithLifecycle()
    val playlists by controller.playlists.collectAsStateWithLifecycle()
    val libTracks by controller.tracks.collectAsStateWithLifecycle()
    val hp = if (compact) 16.dp else 28.dp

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
        PageHeader(title = playlist.name, subtitle = subtitle, compact = compact, onMenu = onMenu) {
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
        Spacer(Modifier.height(10.dp))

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
                TrackList(
                    tracks = tracks,
                    cols = 1,
                    numbered = true,
                    playlistId = playlist.id,
                    onPlay = { controller.playPlaylist(playlist.id, it.path) },
                )
            }
        }
    }
}
