package com.loveyoursong.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loveyoursong.app.core.PathTools
import com.loveyoursong.app.core.Track
import com.loveyoursong.app.core.formatTime
import com.loveyoursong.app.core.isUnknownArtist
import java.util.Locale

/** Renderiza o diálogo global ativo (folhas de ações, confirmações e seletores). */
@Composable
fun AppDialogHost(dialog: AppDialog?, onDismiss: () -> Unit) {
    val controller = LocalAppController.current
    val actions = LocalActions.current
    when (dialog) {
        null -> Unit

        is AppDialog.CreatePlaylist -> NameDialog(
            title = "Nova playlist",
            initial = "",
            confirmText = "Criar",
            placeholder = "Nome da playlist",
            hint = "Você poderá adicionar músicas pelo menu de cada faixa.",
            validate = { controller.playlistNameError(it) },
            onConfirm = { name ->
                val created = controller.createPlaylist(name)
                if (created != null) {
                    val pending = dialog.pendingTrack
                    if (pending != null) controller.addToPlaylist(created.id, pending)
                    controller.goPlaylist(created.id)
                }
            },
            onDismiss = onDismiss,
        )

        is AppDialog.RenamePlaylist -> NameDialog(
            title = "Renomear playlist",
            initial = dialog.playlist.name,
            confirmText = "Salvar",
            placeholder = "Nome da playlist",
            validate = { controller.playlistNameError(it, ignoreId = dialog.playlist.id) },
            onConfirm = { name -> controller.renamePlaylist(dialog.playlist.id, name) },
            onDismiss = onDismiss,
        )

        is AppDialog.DeletePlaylist -> ConfirmDialog(
            title = "Excluir playlist",
            message = "Excluir a playlist \"${dialog.playlist.name}\"? As músicas continuam na biblioteca e em outras playlists.",
            confirmText = "Excluir",
            onConfirm = { controller.deletePlaylist(dialog.playlist.id) },
            onDismiss = onDismiss,
            danger = true,
        )

        is AppDialog.AddToPlaylist -> AddToPlaylistDialog(track = dialog.track, onDismiss = onDismiss)

        is AppDialog.TrackActions -> TrackActionsDialog(dialog = dialog, onDismiss = onDismiss)

        is AppDialog.PlaylistActions -> PlaylistActionsDialog(dialog = dialog, onDismiss = onDismiss)

        is AppDialog.FolderActions -> FolderActionsDialog(dialog = dialog, onDismiss = onDismiss)

        is AppDialog.FolderRemoveConfirm -> {
            val name = PathTools.folderDisplayName(PathTools.folderKeyOfFolder(dialog.folder))
            ConfirmDialog(
                title = "Remover pasta",
                message = "Remover \"$name\" da biblioteca? Os arquivos no aparelho não são apagados.",
                confirmText = "Remover",
                onConfirm = { controller.removeFolder(dialog.folder) },
                onDismiss = onDismiss,
                danger = true,
            )
        }

        is AppDialog.TrackInfo -> TrackInfoDialog(track = dialog.track, onDismiss = onDismiss)
    }
}

@Composable
private fun AddToPlaylistDialog(track: Track, onDismiss: () -> Unit) {
    val controller = LocalAppController.current
    val actions = LocalActions.current
    val playlists by controller.playlists.collectAsStateWithLifecycle()
    val ordered = playlists.sortedBy { it.name.lowercase() }
    AppDialog("Adicionar à playlist", onDismiss) {
        Text(
            track.title.ifBlank { PathTools.fileStem(track.path) },
            color = C.Muted,
            fontSize = 13.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(12.dp))
        if (ordered.isEmpty()) {
            Text(
                "Você ainda não tem playlists. Crie a primeira e a música já entra nela.",
                color = C.TextSoft,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(vertical = 6.dp),
            )
        } else {
            Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                ordered.forEach { playlist ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                            .clickable {
                                controller.addToPlaylist(playlist.id, track)
                                onDismiss()
                            }
                            .padding(horizontal = 8.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(AppIcons.playlist, contentDescription = null, tint = C.Accent, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(playlist.name, color = C.Text, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val n = playlist.tracks.size
                            Text("$n ${plural(n, "música", "músicas")}", color = C.Muted, fontSize = 12.sp)
                        }
                        Icon(AppIcons.plus, contentDescription = null, tint = C.Muted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        AppButton(
            text = "Nova playlist",
            onClick = {
                // Fecha este diálogo e abre a criação já guardando a música escolhida.
                actions.showDialog(AppDialog.CreatePlaylist(pendingTrack = track))
            },
            primary = false,
            icon = AppIcons.plus,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun TrackActionsDialog(dialog: AppDialog.TrackActions, onDismiss: () -> Unit) {
    val controller = LocalAppController.current
    val actions = LocalActions.current
    val context = LocalContext.current
    val favorites by controller.favorites.collectAsStateWithLifecycle()
    val playlists by controller.playlists.collectAsStateWithLifecycle()
    val track = dialog.track
    val playlistId = dialog.playlistId
    val isFavorite = track.key in favorites
    val playlist = playlistId?.let { id -> playlists.firstOrNull { it.id == id } }
    val storedIndex = playlist?.tracks?.indexOfFirst { PathTools.normalizeKey(it) == track.key } ?: -1

    AppDialog("Opções da música", onDismiss) {
        Text(
            track.title.ifBlank { PathTools.fileStem(track.path) },
            color = C.TextSoft,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(8.dp))
        Column(Modifier.heightIn(max = 430.dp).verticalScroll(rememberScrollState())) {
            ActionRow(AppIcons.play, "Tocar", {
                if (playlistId != null) controller.playPlaylist(playlistId, track.path) else controller.playFromLibrary(track)
                onDismiss()
            })
            ActionRow(AppIcons.plus, "Adicionar à playlist", {
                actions.showDialog(AppDialog.AddToPlaylist(track))
            })
            ActionRow(
                icon = if (isFavorite) AppIcons.heartFilled else AppIcons.heart,
                label = if (isFavorite) "Remover das favoritas" else "Adicionar às favoritas",
                onClick = {
                    controller.toggleFavorite(track)
                    onDismiss()
                },
                iconTint = if (isFavorite) C.Accent else C.Muted,
            )
            if (playlistId != null) {
                ActionRow(
                    icon = AppIcons.chevronUp,
                    label = "Mover para cima",
                    onClick = {
                        controller.movePlaylistTrack(playlistId, track, -1)
                        onDismiss()
                    },
                    enabled = storedIndex > 0,
                )
                ActionRow(
                    icon = AppIcons.chevronDown,
                    label = "Mover para baixo",
                    onClick = {
                        controller.movePlaylistTrack(playlistId, track, +1)
                        onDismiss()
                    },
                    enabled = storedIndex >= 0 && playlist != null && storedIndex < playlist.tracks.size - 1,
                )
                ActionRow(
                    icon = AppIcons.trash,
                    label = "Remover da playlist",
                    onClick = {
                        controller.removeFromPlaylist(playlistId, track)
                        onDismiss()
                    },
                    tint = C.Danger,
                    iconTint = C.Danger,
                )
            }
            ActionRow(AppIcons.copy, "Copiar local do arquivo", {
                controller.copyLocation(track)
                onDismiss()
            })
            ActionRow(AppIcons.external, "Compartilhar", {
                shareTrack(context, track)
                onDismiss()
            })
            ActionRow(AppIcons.alert, "Informações da música", {
                actions.showDialog(AppDialog.TrackInfo(track))
            })
        }
    }
}

@Composable
private fun PlaylistActionsDialog(dialog: AppDialog.PlaylistActions, onDismiss: () -> Unit) {
    val controller = LocalAppController.current
    val actions = LocalActions.current
    val playlists by controller.playlists.collectAsStateWithLifecycle()
    val playlist = dialog.playlist
    val current = playlists.firstOrNull { it.id == playlist.id } ?: playlist
    AppDialog("Playlist", onDismiss) {
        Text(
            current.name,
            color = C.TextSoft,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(8.dp))
        ActionRow(AppIcons.play, "Tocar playlist", {
            controller.playPlaylist(current.id)
            onDismiss()
        })
        ActionRow(AppIcons.edit, "Renomear playlist", {
            actions.showDialog(AppDialog.RenamePlaylist(current))
        })
        ActionRow(
            icon = AppIcons.trash,
            label = "Excluir playlist",
            onClick = { actions.showDialog(AppDialog.DeletePlaylist(current)) },
            tint = C.Danger,
            iconTint = C.Danger,
        )
    }
}

@Composable
private fun FolderActionsDialog(dialog: AppDialog.FolderActions, onDismiss: () -> Unit) {
    val controller = LocalAppController.current
    val actions = LocalActions.current
    val folder = dialog.folder
    val name = PathTools.folderDisplayName(PathTools.folderKeyOfFolder(folder))
    AppDialog("Pasta", onDismiss) {
        Text(name, color = C.TextSoft, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(8.dp))
        ActionRow(AppIcons.folder, "Abrir pasta", {
            controller.goFolder(folder)
            onDismiss()
        })
        ActionRow(
            icon = AppIcons.trash,
            label = "Remover pasta da biblioteca",
            onClick = { actions.showDialog(AppDialog.FolderRemoveConfirm(folder)) },
            tint = C.Danger,
            iconTint = C.Danger,
        )
    }
}

@Composable
private fun TrackInfoDialog(track: Track, onDismiss: () -> Unit) {
    AppDialog("Informações da música", onDismiss) {
        Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            InfoRow("Título", track.title.ifBlank { PathTools.fileStem(track.path) })
            InfoRow("Artista", track.artist.ifBlank { "Artista desconhecido" })
            if (track.album.isNotBlank() && !isUnknownArtist(track.album)) InfoRow("Álbum", track.album)
            if (track.trackNo > 0) InfoRow("Faixa", track.trackNo.toString())
            if (track.durationMs > 0) InfoRow("Duração", formatTime(track.durationMs, showHours = true))
            if (track.formatLabel.isNotBlank()) InfoRow("Formato", track.formatLabel)
            if (track.size > 0) InfoRow("Tamanho", formatBytes(track.size))
            InfoRow("Pasta", PathTools.folderDisplayName(track.folder))
            val location = if (PathTools.isContentUri(track.path)) (PathTools.documentId(track.path) ?: track.path) else track.path
            InfoRow("Local", location)
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Text(label, color = C.Muted, fontSize = 12.sp, modifier = Modifier.width(78.dp).padding(top = 1.dp))
        Spacer(Modifier.width(10.dp))
        Text(value, color = C.Text, fontSize = 13.5.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
    }
}

private fun formatBytes(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return if (mb >= 1.0) String.format(Locale.ROOT, "%.1f MB", mb).replace('.', ',')
    else String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0)
}
