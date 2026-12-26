package com.loveyoursong.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loveyoursong.app.AlbumViewMode
import com.loveyoursong.app.NavSection
import com.loveyoursong.app.core.PathTools

/** Conteúdo da barra lateral (fixa em telas largas, gaveta em telas compactas). */
@Composable
fun SidebarContent(modifier: Modifier = Modifier, onNavigate: () -> Unit = {}) {
    val controller = LocalAppController.current
    val actions = LocalActions.current
    val nav by controller.nav.collectAsStateWithLifecycle()
    val tracks by controller.tracks.collectAsStateWithLifecycle()
    val favorites by controller.favorites.collectAsStateWithLifecycle()
    val folders by controller.folders.collectAsStateWithLifecycle()
    val playlists by controller.playlists.collectAsStateWithLifecycle()
    val albumCount = remember(tracks) { controller.allAlbums().size }
    val trackKeys = remember(tracks) { tracks.map { it.key }.toSet() }
    val favoriteCount = remember(favorites, trackKeys) { favorites.count { it in trackKeys } }
    val folderCounts = remember(tracks, folders) {
        folders.associateWith { folder ->
            val parentKey = PathTools.folderKeyOfFolder(folder)
            tracks.count { PathTools.folderContains(parentKey, it.folder) }
        }
    }

    Column(modifier.fillMaxHeight().background(C.Sidebar)) {
        // Marca
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 18.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LogoMark(size = 40.dp)
            Spacer(Modifier.width(11.dp))
            Column {
                Text(
                    "Love Your Song",
                    color = C.Text,
                    fontFamily = SerifFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    maxLines = 1,
                )
                Text("sua música, suas letras", color = C.Muted, fontSize = 11.sp, maxLines = 1)
            }
        }

        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
            SidebarItem(
                icon = AppIcons.library,
                label = "Biblioteca",
                count = tracks.size,
                selected = nav.section == NavSection.LIBRARY,
                onClick = {
                    controller.searchQuery.value = ""
                    controller.goLibrary()
                    onNavigate()
                },
            )
            SidebarItem(
                icon = AppIcons.disc,
                label = "Álbuns",
                count = albumCount,
                selected = nav.section == NavSection.ALBUMS,
                onClick = {
                    controller.searchQuery.value = ""
                    controller.goAlbums()
                    onNavigate()
                },
            )
            SidebarItem(
                icon = AppIcons.heart,
                label = "Favoritas",
                count = favoriteCount,
                selected = nav.section == NavSection.FAVORITES,
                onClick = {
                    controller.searchQuery.value = ""
                    controller.goFavorites()
                    onNavigate()
                },
            )
            SidebarItem(
                icon = AppIcons.clock,
                label = "Recentes",
                count = null,
                selected = nav.section == NavSection.RECENT,
                onClick = {
                    controller.searchQuery.value = ""
                    controller.goRecent()
                    onNavigate()
                },
            )
            SidebarItem(
                icon = AppIcons.audioLines,
                label = "Mais tocadas",
                count = null,
                selected = nav.section == NavSection.TOP_PLAYED,
                onClick = {
                    controller.searchQuery.value = ""
                    controller.goTopPlayed()
                    onNavigate()
                },
            )

            Spacer(Modifier.height(14.dp))
            SidebarSectionHeader(
                title = "PASTAS",
                onAdd = {
                    actions.pickFolder()
                    onNavigate()
                },
                addDescription = "Adicionar pasta",
            )
            if (folders.isEmpty()) {
                Text(
                    "Nenhuma pasta adicionada",
                    color = C.Faint,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            } else {
                folders.forEach { folder ->
                    val name = PathTools.folderDisplayName(PathTools.folderKeyOfFolder(folder))
                    SidebarItem(
                        icon = AppIcons.folder,
                        label = name,
                        count = folderCounts[folder] ?: 0,
                        selected = nav.section == NavSection.FOLDER && nav.folder == folder,
                        onClick = {
                            controller.goFolder(folder)
                            onNavigate()
                        },
                        onMore = { actions.showDialog(AppDialog.FolderActions(folder)) },
                        moreDescription = "Opções da pasta $name",
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            SidebarSectionHeader(
                title = "PLAYLISTS",
                onAdd = { actions.showDialog(AppDialog.CreatePlaylist()) },
                addDescription = "Criar playlist",
            )
            if (playlists.isEmpty()) {
                Text(
                    "Nenhuma playlist ainda",
                    color = C.Faint,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            } else {
                playlists.sortedBy { it.name.lowercase() }.forEach { playlist ->
                    SidebarItem(
                        icon = AppIcons.playlist,
                        label = playlist.name,
                        count = playlist.tracks.size,
                        selected = nav.section == NavSection.PLAYLIST && nav.playlistId == playlist.id,
                        onClick = {
                            controller.goPlaylist(playlist.id)
                            onNavigate()
                        },
                        onMore = { actions.showDialog(AppDialog.PlaylistActions(playlist)) },
                        moreDescription = "Opções da playlist ${playlist.name}",
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Música • Letras .lrc • Capas",
                color = C.Faint,
                fontSize = 11.sp,
                modifier = Modifier.weight(1f),
            )
            IconBtn(
                icon = AppIcons.download,
                contentDescription = "Exportar backup",
                onClick = { controller.shareBackup() },
                tint = C.Muted,
                size = 34.dp,
                iconSize = 17.dp,
            )
            IconBtn(
                icon = AppIcons.upload,
                contentDescription = "Importar backup",
                onClick = {
                    actions.pickBackup()
                    onNavigate()
                },
                tint = C.Muted,
                size = 34.dp,
                iconSize = 17.dp,
            )
        }
    }
}

@Composable
private fun SidebarSectionHeader(title: String, onAdd: () -> Unit, addDescription: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title,
            color = C.Faint,
            fontSize = 10.5.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            modifier = Modifier.weight(1f),
        )
        IconBtn(AppIcons.plus, addDescription, onAdd, tint = C.Muted, size = 28.dp, iconSize = 15.dp)
    }
}

@Composable
private fun SidebarItem(
    icon: ImageVector,
    label: String,
    count: Int?,
    selected: Boolean,
    onClick: () -> Unit,
    onMore: (() -> Unit)? = null,
    moreDescription: String = "Mais opções",
) {
    val shape = RoundedCornerShape(11.dp)
    val fg = if (selected) C.Text else C.TextSoft
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1.dp)
            .clip(shape)
            .background(if (selected) C.SurfaceHover else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(start = 11.dp, end = if (onMore != null) 2.dp else 10.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) C.Accent else C.Muted, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(11.dp))
        Text(
            label,
            color = fg,
            fontSize = 13.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (count != null && count > 0) {
            Text(
                count.toString(),
                color = if (selected) C.Accent else C.Faint,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
        if (onMore != null) {
            IconBtn(AppIcons.more, moreDescription, onMore, tint = C.Faint, size = 30.dp, iconSize = 16.dp)
        }
    }
}
