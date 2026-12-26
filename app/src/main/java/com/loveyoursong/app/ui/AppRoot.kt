package com.loveyoursong.app.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loveyoursong.app.AlbumViewMode
import com.loveyoursong.app.AppController
import com.loveyoursong.app.NavSection
import kotlinx.coroutines.launch

/**
 * Raiz visual do app: barra lateral fixa + barra do player em telas largas (≥ 840 dp)
 * e gaveta + mini player + navegação inferior em telas compactas.
 */
@Composable
fun AppRoot(controller: AppController) {
    val nav by controller.nav.collectAsStateWithLifecycle()
    val albumView by controller.albumView.collectAsStateWithLifecycle()
    val playbackState = controller.engine.state.collectAsStateWithLifecycle()
    val hasTrack by remember(playbackState) { derivedStateOf { playbackState.value.track != null } }
    val folders by controller.folders.collectAsStateWithLifecycle()

    var dialog by remember { mutableStateOf<AppDialog?>(null) }
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) controller.addFolder(uri.toString())
    }
    val lrcLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) controller.associateLrc(uri.toString())
    }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) controller.importBackupFromUri(uri)
    }
    val actions = remember(folderLauncher, lrcLauncher, backupLauncher) {
        AppActions(
            pickFolder = { runCatching { folderLauncher.launch(null) } },
            pickLrc = { runCatching { lrcLauncher.launch(arrayOf("*/*")) } },
            pickBackup = { runCatching { backupLauncher.launch(arrayOf("application/json", "text/*", "*/*")) } },
            showDialog = { dialog = it },
            dismissDialog = { dialog = null },
        )
    }

    CompositionLocalProvider(LocalAppController provides controller, LocalActions provides actions) {
        BoxWithConstraints(Modifier.fillMaxSize().background(C.Bg)) {
            val wide = maxWidth >= 840.dp
            // Telas baixas (celular deitado, multijanela): o layout largo não cabe
            // verticalmente e a lista precisa de um topo condensado para rolar.
            val short = LocalConfiguration.current.screenHeightDp < 520

            BackHandler(enabled = !wide && !drawerState.isOpen && nav.section == NavSection.NOW_PLAYING) {
                controller.closeNowPlaying()
            }
            BackHandler(enabled = !wide && !drawerState.isOpen && nav.section == NavSection.PLAYLIST) {
                controller.goLibrary()
            }
            BackHandler(
                enabled = !wide && !drawerState.isOpen && nav.section != NavSection.NOW_PLAYING &&
                    nav.section != NavSection.PLAYLIST && albumView == AlbumViewMode.DETAIL,
            ) {
                controller.closeAlbum()
            }

            if (wide) {
                Column(Modifier.fillMaxSize()) {
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        SidebarContent(modifier = Modifier.width(258.dp).fillMaxHeight())
                        Box(Modifier.width(1.dp).fillMaxHeight().background(C.Border))
                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            PageContent(section = nav.section, compact = false, short = short, onMenu = null)
                        }
                    }
                    PlayerBar()
                }
            } else {
                ModalNavigationDrawer(
                    drawerState = drawerState,
                    drawerContent = {
                        ModalDrawerSheet(
                            drawerState = drawerState,
                            modifier = Modifier.width(288.dp),
                            drawerShape = RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp),
                            drawerContainerColor = C.Sidebar,
                            drawerContentColor = C.Text,
                        ) {
                            SidebarContent(onNavigate = { scope.launch { drawerState.close() } })
                        }
                    },
                ) {
                    Column(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            PageContent(
                                section = nav.section,
                                compact = true,
                                short = short,
                                onMenu = { scope.launch { drawerState.open() } },
                            )
                        }
                        if (nav.section != NavSection.NOW_PLAYING) {
                            if (hasTrack) MiniPlayer()
                            CompactBottomNav(
                                section = nav.section,
                                folderCount = folders.size,
                                onMenu = { scope.launch { drawerState.open() } },
                                onPickFolder = actions.pickFolder,
                            )
                        }
                    }
                }
                BackHandler(enabled = drawerState.isOpen) {
                    scope.launch { drawerState.close() }
                }
                // Qualquer navegação (inclusive criada por diálogo) fecha a gaveta.
                androidx.compose.runtime.LaunchedEffect(nav) {
                    if (drawerState.isOpen) drawerState.close()
                }
            }

            val toastBottom = when {
                wide -> 124.dp
                nav.section == NavSection.NOW_PLAYING -> 132.dp
                hasTrack -> 152.dp
                else -> 92.dp
            }
            ToastHost(bottomPadding = toastBottom)
        }
        AppDialogHost(dialog = dialog, onDismiss = { dialog = null })
    }
}

@Composable
private fun PageContent(section: NavSection, compact: Boolean, short: Boolean, onMenu: (() -> Unit)?) {
    when (section) {
        NavSection.NOW_PLAYING -> NowPlayingPage(compact = compact, short = short)
        NavSection.PLAYLIST -> PlaylistPage(compact = compact, short = short, onMenu = onMenu)
        else -> LibraryPage(compact = compact, short = short, onMenu = onMenu)
    }
}

@Composable
private fun CompactBottomNav(
    section: NavSection,
    folderCount: Int,
    onMenu: () -> Unit,
    onPickFolder: () -> Unit,
) {
    val controller = LocalAppController.current
    Column(Modifier.fillMaxWidth().background(C.Sidebar)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.Border))
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
            BottomNavItem(
                icon = AppIcons.library,
                label = "Biblioteca",
                selected = section == NavSection.LIBRARY || section == NavSection.PLAYLIST,
                modifier = Modifier.weight(1f),
            ) {
                controller.searchQuery.value = ""
                controller.goLibrary()
            }
            BottomNavItem(
                icon = AppIcons.disc,
                label = "Álbuns",
                selected = section == NavSection.ALBUMS,
                modifier = Modifier.weight(1f),
            ) {
                controller.searchQuery.value = ""
                controller.goAlbums()
            }
            BottomNavItem(
                icon = AppIcons.heart,
                label = "Favoritas",
                selected = section == NavSection.FAVORITES,
                modifier = Modifier.weight(1f),
            ) {
                controller.searchQuery.value = ""
                controller.goFavorites()
            }
            BottomNavItem(
                icon = AppIcons.folder,
                label = "Pastas",
                selected = section == NavSection.FOLDER,
                modifier = Modifier.weight(1f),
            ) {
                when {
                    folderCount == 0 -> onPickFolder()
                    folderCount == 1 -> controller.folders.value.firstOrNull()?.let { controller.goFolder(it) }
                    else -> onMenu()
                }
            }
        }
    }
}

@Composable
private fun BottomNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (selected) C.Accent else C.Muted, modifier = Modifier.size(21.dp))
        Spacer(Modifier.height(2.dp))
        Text(
            label,
            color = if (selected) C.Accent else C.Muted,
            fontSize = 10.5.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
