package com.loveyoursong.app.ui

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loveyoursong.app.core.MetadataFields
import com.loveyoursong.app.core.PathTools
import com.loveyoursong.app.core.SortMode
import com.loveyoursong.app.core.Track
import com.loveyoursong.app.core.formatTime
import com.loveyoursong.app.core.isUnknownArtist
import java.util.Locale
import kotlin.math.roundToInt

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
                    val pending = buildList {
                        dialog.pendingTrack?.let { add(it) }
                        addAll(dialog.pendingTracks)
                    }
                    if (pending.isNotEmpty()) controller.addTracksToPlaylist(created.id, pending)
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

        is AppDialog.AddTracksToPlaylist -> AddTracksToPlaylistDialog(tracks = dialog.tracks, onDismiss = onDismiss)

        AppDialog.SleepTimer -> SleepTimerDialog(onDismiss = onDismiss)

        AppDialog.AudioTools -> AudioToolsDialog(onDismiss = onDismiss)

        AppDialog.Queue -> QueueSheet(onDismiss = onDismiss)

        AppDialog.SortPicker -> SortPickerDialog(onDismiss = onDismiss)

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

        is AppDialog.EditMetadata -> EditMetadataDialog(track = dialog.track, onDismiss = onDismiss)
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
            ActionRow(AppIcons.list, "Tocar em seguida", {
                controller.playNext(track)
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
            ActionRow(AppIcons.edit, "Editar metadados", {
                actions.showDialog(AppDialog.EditMetadata(track))
            })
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
private fun AddTracksToPlaylistDialog(tracks: List<Track>, onDismiss: () -> Unit) {
    val controller = LocalAppController.current
    val actions = LocalActions.current
    val playlists by controller.playlists.collectAsStateWithLifecycle()
    val ordered = playlists.sortedBy { it.name.lowercase() }
    val n = tracks.size
    AppDialog("Adicionar à playlist", onDismiss) {
        Text(
            "$n ${plural(n, "música selecionada", "músicas selecionadas")}",
            color = C.Muted,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(12.dp))
        if (ordered.isNotEmpty()) {
            Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                ordered.forEach { playlist ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
                            .clickable {
                                controller.addTracksToPlaylist(playlist.id, tracks)
                                onDismiss()
                            }
                            .padding(horizontal = 8.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(AppIcons.playlist, contentDescription = null, tint = C.Accent, modifier = Modifier.size(19.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(playlist.name, color = C.Text, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val total = playlist.tracks.size
                            Text("$total ${plural(total, "música", "músicas")}", color = C.Muted, fontSize = 12.sp)
                        }
                        Icon(AppIcons.plus, contentDescription = null, tint = C.Muted, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        } else {
            Text(
                "Você ainda não tem playlists. Crie a primeira e as músicas selecionadas já entram nela.",
                color = C.TextSoft,
                fontSize = 13.5.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(vertical = 6.dp),
            )
            Spacer(Modifier.height(10.dp))
        }
        AppButton(
            text = "Nova playlist",
            onClick = { actions.showDialog(AppDialog.CreatePlaylist(pendingTracks = tracks)) },
            primary = false,
            icon = AppIcons.plus,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun SleepTimerDialog(onDismiss: () -> Unit) {
    val controller = LocalAppController.current
    val endsAt by controller.sleepTimerEndsAt.collectAsStateWithLifecycle()
    val atTrackEnd by controller.sleepTimerAtTrackEnd.collectAsStateWithLifecycle()
    val active = endsAt != null || atTrackEnd
    val minutes = listOf(5, 10, 15, 30, 45, 60)
    AppDialog("Timer para dormir", onDismiss) {
        val status = when {
            atTrackEnd -> "Ativo: pausa ao terminar a faixa atual."
            endsAt != null -> {
                val remaining = ((endsAt!! - SystemClock.elapsedRealtime()) / 60_000f).coerceAtLeast(0f)
                "Ativo: pausa em cerca de ${remaining.roundToInt().coerceAtLeast(1)} min."
            }
            else -> "Escolha quando a música deve pausar. O volume diminui suavemente antes de parar."
        }
        Text(status, color = if (active) C.Accent else C.TextSoft, fontSize = 13.5.sp, lineHeight = 19.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
        Spacer(Modifier.height(14.dp))
        Text("Pausar em", color = C.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(7.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            minutes.forEach { m ->
                FilterChip(
                    label = "$m min",
                    selected = endsAt != null && kotlin.math.abs((endsAt!! - SystemClock.elapsedRealtime()) / 60_000f - m) < 0.05f,
                    onClick = {
                        controller.setSleepTimerMinutes(m)
                        onDismiss()
                    },
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            AppButton(
                text = "Pausar no fim desta faixa",
                onClick = {
                    controller.setSleepTimerAtTrackEnd()
                    onDismiss()
                },
                primary = false,
                icon = AppIcons.audioLines,
                modifier = Modifier.fillMaxWidth(),
            )
            if (active) {
                AppButton(
                    text = "Desligar timer",
                    onClick = {
                        controller.cancelSleepTimer()
                        onDismiss()
                    },
                    primary = false,
                    danger = true,
                    icon = AppIcons.x,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun SortPickerDialog(onDismiss: () -> Unit) {
    val controller = LocalAppController.current
    val current by controller.sortMode.collectAsStateWithLifecycle()
    AppDialog("Ordenar biblioteca", onDismiss) {
        Text("A ordenação vale para Biblioteca, Pasta, Favoritas, Recentes e Mais tocadas.", color = C.Muted, fontSize = 12.5.sp, lineHeight = 18.sp)
        Spacer(Modifier.height(8.dp))
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            SortMode.entries.forEach { mode ->
                ActionRow(
                    icon = if (mode == current) AppIcons.check else AppIcons.sort,
                    label = mode.label,
                    onClick = {
                        controller.setSortMode(mode)
                        onDismiss()
                    },
                    tint = if (mode == current) C.Accent else C.Text,
                    iconTint = if (mode == current) C.Accent else C.Muted,
                )
            }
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
    val actions = LocalActions.current
    AppDialog("Informações da música", onDismiss) {
        Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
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
        Spacer(Modifier.height(12.dp))
        AppButton(
            text = "Editar metadados",
            onClick = { actions.showDialog(AppDialog.EditMetadata(track)) },
            primary = false,
            icon = AppIcons.edit,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun EditMetadataDialog(track: Track, onDismiss: () -> Unit) {
    val controller = LocalAppController.current
    val configuration = LocalConfiguration.current
    var title by remember(track.key) {
        mutableStateOf(track.title.ifBlank { PathTools.fileStem(track.path) })
    }
    var artist by remember(track.key) { mutableStateOf(track.artist) }
    var album by remember(track.key) { mutableStateOf(track.album) }
    var trackNo by remember(track.key) { mutableStateOf(if (track.trackNo > 0) track.trackNo.toString() else "") }
    var error by remember(track.key) { mutableStateOf<String?>(null) }
    var saving by remember(track.key) { mutableStateOf(false) }
    val canWrite = remember(track.key) { controller.canEditTrackMetadata(track) }
    val readOnlyMessage = "Esta pasta está como somente leitura. Remova-a da biblioteca e adicione novamente para liberar a edição."

    val save: () -> Unit = {
        if (!saving) {
            val cleanTitle = title.trim()
            val number = if (trackNo.isBlank()) 0 else trackNo.trim().toIntOrNull()
            if (cleanTitle.isEmpty()) {
                error = "Digite um título para a música."
            } else if (number == null || number < 0 || number > 999) {
                error = "Número da faixa inválido (use de 1 a 999)."
            } else {
                saving = true
                error = null
                controller.updateTrackMetadata(
                    track,
                    MetadataFields(
                        title = cleanTitle,
                        artist = artist.trim(),
                        album = album.trim(),
                        trackNo = number,
                    ),
                ) { message ->
                    saving = false
                    if (message == null) onDismiss() else error = message
                }
            }
        }
    }

    AppDialog("Editar metadados", onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = if (configuration.screenHeightDp < 520) 185.dp else 330.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            MetadataField("Título") {
                AppTextField(
                    value = title,
                    onValueChange = {
                        title = it
                        error = null
                    },
                    placeholder = "Título da música",
                    modifier = Modifier.fillMaxWidth(),
                    onDone = save,
                )
            }
            MetadataField("Artista") {
                AppTextField(
                    value = artist,
                    onValueChange = {
                        artist = it
                        error = null
                    },
                    placeholder = "Artista ou banda",
                    modifier = Modifier.fillMaxWidth(),
                    onDone = save,
                )
            }
            MetadataField("Álbum") {
                AppTextField(
                    value = album,
                    onValueChange = {
                        album = it
                        error = null
                    },
                    placeholder = "Álbum",
                    modifier = Modifier.fillMaxWidth(),
                    onDone = save,
                )
            }
            MetadataField("Nº da faixa") {
                AppTextField(
                    value = trackNo,
                    onValueChange = { value ->
                        trackNo = value.filter { it.isDigit() }.take(3)
                        error = null
                    },
                    placeholder = "Ex.: 3",
                    modifier = Modifier.fillMaxWidth(),
                    onDone = save,
                )
            }
        }
        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(error!!, color = C.Danger, fontSize = 12.5.sp)
        }
        if (!canWrite && error == null) {
            Spacer(Modifier.height(8.dp))
            Text(readOnlyMessage, color = C.Danger, fontSize = 12.sp, lineHeight = 16.sp)
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "As alterações são gravadas nas etiquetas do próprio arquivo de áudio. Formatos suportados: MP3, FLAC, M4A/MP4, OGG e OPUS.",
            color = C.Muted,
            fontSize = 11.5.sp,
            lineHeight = 16.sp,
        )
        Spacer(Modifier.height(14.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End)) {
            AppButton("Cancelar", onDismiss, primary = false, enabled = !saving)
            AppButton(if (saving) "Salvando..." else "Salvar", save, icon = AppIcons.check, enabled = !saving)
        }
    }
}

@Composable
private fun MetadataField(label: String, field: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, color = C.Muted, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
        field()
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
