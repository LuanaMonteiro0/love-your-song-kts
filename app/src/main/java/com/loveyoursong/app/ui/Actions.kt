package com.loveyoursong.app.ui

import androidx.compose.runtime.staticCompositionLocalOf
import com.loveyoursong.app.AppController
import com.loveyoursong.app.core.Playlist
import com.loveyoursong.app.core.Track

/** Diálogos globais do app (folhas/listas de ações e confirmações). */
sealed interface AppDialog {
    data class CreatePlaylist(
        val pendingTrack: Track? = null,
        val pendingTracks: List<Track> = emptyList(),
    ) : AppDialog
    data class RenamePlaylist(val playlist: Playlist) : AppDialog
    data class DeletePlaylist(val playlist: Playlist) : AppDialog
    data class AddToPlaylist(val track: Track) : AppDialog
    data class AddTracksToPlaylist(val tracks: List<Track>) : AppDialog
    data class TrackActions(val track: Track, val playlistId: String? = null) : AppDialog
    data class PlaylistActions(val playlist: Playlist) : AppDialog
    data class FolderActions(val folder: String) : AppDialog
    data class FolderRemoveConfirm(val folder: String) : AppDialog
    data class TrackInfo(val track: Track) : AppDialog
    data class EditMetadata(val track: Track) : AppDialog
    data object SleepTimer : AppDialog
    data object AudioTools : AppDialog
    data object Queue : AppDialog
    data object SortPicker : AppDialog
}

/** Ações de UI compartilhadas: seletores do sistema e abertura de diálogos. */
class AppActions(
    val pickFolder: () -> Unit,
    val pickLrc: () -> Unit,
    val pickBackup: () -> Unit,
    val showDialog: (AppDialog) -> Unit,
    val dismissDialog: () -> Unit,
)

val LocalAppController = staticCompositionLocalOf<AppController> { error("AppController não fornecido") }
val LocalActions = staticCompositionLocalOf<AppActions> { error("AppActions não fornecido") }
