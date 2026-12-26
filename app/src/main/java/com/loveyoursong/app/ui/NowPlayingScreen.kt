package com.loveyoursong.app.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loveyoursong.app.core.PathTools
import com.loveyoursong.app.core.Track
import com.loveyoursong.app.core.isUnknownArtist
import com.loveyoursong.app.playback.PlaybackUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

@Composable
fun NowPlayingPage(compact: Boolean, short: Boolean) {
    val controller = LocalAppController.current
    val state by controller.engine.state.collectAsStateWithLifecycle()
    val track = state.track
    var stageMode by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = stageMode) { stageMode = false }
    if (track == null) {
        Column(
            modifier = Modifier.fillMaxSize().background(C.Bg).padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            EmptyState(
                icon = AppIcons.music,
                title = "Nada tocando",
                message = "Escolha uma música na biblioteca para começar.",
                actionText = "Ir para a biblioteca",
                actionIcon = AppIcons.library,
                onAction = { controller.goLibrary() },
            )
        }
        return
    }

    Box(Modifier.fillMaxSize().background(C.Bg)) {
        Backdrop(track)
        // Em tela baixa e larga (celular deitado), o player em duas colunas
        // aproveita melhor o espaço do que a versão compacta empilhada.
        val useWideLayout = !compact || (short && LocalConfiguration.current.screenWidthDp >= 600)
        if (stageMode) {
            StageMode(track = track, onExit = { stageMode = false })
        } else if (!useWideLayout) {
            CompactNowPlaying(track = track, state = state, short = short, onStage = { stageMode = true })
        } else {
            WideNowPlaying(track = track, state = state, short = short, onStage = { stageMode = true })
        }
    }
}

/** Modo palco: letra em tela cheia, sem capa nem controles; sair pelo topo ou botão Voltar. */
@Composable
private fun StageMode(track: Track, onExit: () -> Unit) {
    val controller = LocalAppController.current
    val actions = LocalActions.current
    val lyrics by controller.currentLyrics.collectAsStateWithLifecycle()
    val kind by controller.currentLyricsKind.collectAsStateWithLifecycle()
    val offset by controller.lyricsOffset.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBtn(AppIcons.chevronDown, "Sair do modo palco", onExit, tint = C.Text, size = 42.dp, iconSize = 22.dp)
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(
                    track.title.ifBlank { PathTools.fileStem(track.path) },
                    color = C.Text,
                    fontFamily = SerifFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    track.artist.ifBlank { "Artista desconhecido" },
                    color = C.Muted,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            SleepTimerButton(compact = true, buttonSize = 42.dp, iconSize = 20.dp)
            HandsfreeToggle(compact = true, buttonSize = 42.dp, iconSize = 21.dp)
        }
        val current = lyrics
        if (kind == "none" || current == null || current.isEmpty) {
            Column(
                modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(AppIcons.lyrics, contentDescription = null, tint = C.Faint, modifier = Modifier.size(42.dp))
                Spacer(Modifier.height(12.dp))
                Text("Sem letra para esta música", color = C.TextSoft, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Associe um arquivo .lrc ou adicione uma letra embutida nas etiquetas do áudio.",
                    color = C.Muted,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.widthIn(max = 380.dp),
                )
                Spacer(Modifier.height(16.dp))
                FilterChip(
                    label = "Associar letra .lrc",
                    selected = false,
                    onClick = { actions.pickLrc() },
                    icon = AppIcons.link,
                )
            }
        } else {
            LyricsView(
                lyrics = current,
                offsetMs = if (kind == "synced") offset else 0,
                onSeek = { controller.engine.seekTo(it) },
                large = true,
                modifier = Modifier.fillMaxWidth().weight(1f),
            )
        }
    }
}

@Composable
private fun Backdrop(track: Track) {
    val controller = LocalAppController.current
    val folderCover = controller.covers.folderCovers[track.folder]
    val bitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = listOf(track.path, track.mtime, track.size, folderCover),
    ) {
        value = withContext(Dispatchers.IO) { controller.covers.backdrop(track).asImageBitmap() }
    }
    Box(Modifier.fillMaxSize()) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.92f,
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(
            Modifier.fillMaxSize().background(
                Brush.verticalGradient(
                    colors = listOf(
                        C.BgDeep.copy(alpha = 0.58f),
                        C.Bg.copy(alpha = 0.84f),
                        C.Bg.copy(alpha = 0.96f),
                    ),
                ),
            ),
        )
        Box(
            Modifier.fillMaxSize().background(
                Brush.horizontalGradient(
                    colors = listOf(C.BgDeep.copy(alpha = 0.30f), Color.Transparent, C.Bg.copy(alpha = 0.28f)),
                ),
            ),
        )
    }
}

@Composable
private fun WideNowPlaying(track: Track, state: PlaybackUiState, short: Boolean, onStage: () -> Unit) {
    val controller = LocalAppController.current
    val actions = LocalActions.current
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(
                top = if (short) 6.dp else 22.dp,
                bottom = if (short) 2.dp else 8.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                "Tocando agora",
                style = if (short) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
            )
            FilterChip(
                label = if (state.queueCount > 0) "Fila (${state.queueCount})" else "Fila",
                selected = false,
                onClick = { actions.showDialog(AppDialog.Queue) },
                icon = AppIcons.list,
            )
            SleepTimerButton(compact = false)
            HandsfreeToggle(compact = false)
        }
        Row(Modifier.weight(1f).fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .weight(0.92f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                    .padding(end = 24.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Spacer(Modifier.height(if (short) 2.dp else 6.dp))
                CoverImage(track, Modifier.size(if (short) 156.dp else 300.dp), corner = 24.dp, px = 640)
                Spacer(Modifier.height(if (short) 10.dp else 22.dp))
                Text(
                    track.title.ifBlank { PathTools.fileStem(track.path) },
                    style = MaterialTheme.typography.headlineLarge,
                    textAlign = TextAlign.Center,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    track.artist.ifBlank { "Artista desconhecido" },
                    color = C.TextSoft,
                    fontSize = 15.5.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (track.album.isNotBlank() && !isUnknownArtist(track.album)) {
                    Spacer(Modifier.height(3.dp))
                    Text(
                        track.album,
                        color = C.Muted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(12.dp))
                TrackMetaPills(track)
                Spacer(Modifier.height(18.dp))
                TrackActionChips(track)
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(C.Border.copy(alpha = 0.7f)))
            Column(Modifier.weight(1.08f).fillMaxHeight().padding(start = 24.dp)) {
                LyricsSection(track = track, compact = false, short = short, modifier = Modifier.weight(1f), onStage = onStage)
            }
        }
    }
}

@Composable
private fun CompactNowPlaying(track: Track, state: PlaybackUiState, short: Boolean, onStage: () -> Unit) {
    val controller = LocalAppController.current
    val actions = LocalActions.current
    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = if (short) 2.dp else 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBtn(AppIcons.chevronDown, "Fechar player", { controller.closeNowPlaying() }, tint = C.Text, size = 42.dp, iconSize = 22.dp)
            Text(
                "Tocando agora",
                color = C.Text,
                fontFamily = SerifFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f),
            )
            IconBtn(AppIcons.list, "Fila de reprodução", { actions.showDialog(AppDialog.Queue) }, tint = C.TextSoft, size = 42.dp, iconSize = 20.dp)
            SleepTimerButton(compact = true, buttonSize = 42.dp, iconSize = 20.dp)
            HandsfreeToggle(compact = true, buttonSize = 42.dp, iconSize = 21.dp)
        }
        Column(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CoverImage(track, Modifier.size(104.dp), corner = 16.dp, px = 360)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        track.title.ifBlank { PathTools.fileStem(track.path) },
                        color = C.Text,
                        fontFamily = SerifFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 21.sp,
                        lineHeight = 25.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        track.artist.ifBlank { "Artista desconhecido" },
                        color = C.TextSoft,
                        fontSize = 14.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (track.album.isNotBlank() && !isUnknownArtist(track.album)) {
                        Text(
                            track.album,
                            color = C.Muted,
                            fontSize = 12.5.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    TrackMetaPills(track)
                }
            }
            Spacer(Modifier.height(8.dp))
            TrackActionChips(track)
            Spacer(Modifier.height(4.dp))
            LyricsSection(track = track, compact = true, short = short, modifier = Modifier.weight(1f), onStage = onStage)
        }
        CompactBottomControls(state)
    }
}

@Composable
private fun TrackMetaPills(track: Track) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        if (track.format.isNotBlank()) {
            Pill(
                text = track.formatLabel,
                color = C.TextSoft,
                background = C.Surface.copy(alpha = 0.75f),
                leading = AppIcons.audioLines,
            )
        }
        if (track.trackNo > 0) {
            Pill(
                text = "Faixa ${track.trackNo}",
                color = C.TextSoft,
                background = C.Surface.copy(alpha = 0.75f),
            )
        }
    }
}

@Composable
private fun TrackActionChips(track: Track) {
    val controller = LocalAppController.current
    val actions = LocalActions.current
    val context = LocalContext.current
    val favorites by controller.favorites.collectAsStateWithLifecycle()
    val playback by controller.engine.state.collectAsStateWithLifecycle()
    val eqPreset by controller.eqPreset.collectAsStateWithLifecycle()
    val replayGain by controller.replayGainEnabled.collectAsStateWithLifecycle()
    val isFavorite = track.key in favorites
    val audioActive = kotlin.math.abs(playback.speed - 1f) > 0.01f ||
        playback.loopStartMs != null || playback.skipSilence || eqPreset >= 0 || replayGain
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterChip(
            label = if (isFavorite) "Favorita" else "Favoritar",
            selected = isFavorite,
            onClick = { controller.toggleFavorite(track) },
            icon = if (isFavorite) AppIcons.heartFilled else AppIcons.heart,
        )
        FilterChip(
            label = "Playlist",
            selected = false,
            onClick = { actions.showDialog(AppDialog.AddToPlaylist(track)) },
            icon = AppIcons.playlist,
        )
        FilterChip(
            label = "Editar metadados",
            selected = false,
            onClick = { actions.showDialog(AppDialog.EditMetadata(track)) },
            icon = AppIcons.edit,
        )
        FilterChip(
            label = "Tocar em seguida",
            selected = false,
            onClick = { controller.playNext(track) },
            icon = AppIcons.list,
        )
        FilterChip(
            label = "Áudio",
            selected = audioActive,
            onClick = {
                controller.attachEqualizer()
                actions.showDialog(AppDialog.AudioTools)
            },
            icon = AppIcons.audioLines,
        )
        FilterChip(
            label = "Compartilhar",
            selected = false,
            onClick = { shareTrack(context, track) },
            icon = AppIcons.external,
        )
        FilterChip(
            label = "Copiar local",
            selected = false,
            onClick = { controller.copyLocation(track) },
            icon = AppIcons.copy,
        )
    }
}

@Composable
private fun LyricsSection(
    track: Track,
    compact: Boolean,
    modifier: Modifier = Modifier,
    onStage: (() -> Unit)? = null,
    short: Boolean = false,
) {
    val controller = LocalAppController.current
    val actions = LocalActions.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lyrics by controller.currentLyrics.collectAsStateWithLifecycle()
    val kind by controller.currentLyricsKind.collectAsStateWithLifecycle()
    val isCustom by controller.currentLrcIsCustom.collectAsStateWithLifecycle()
    val offset by controller.lyricsOffset.collectAsStateWithLifecycle()

    Column(modifier.fillMaxWidth()) {
        if (!compact) Spacer(Modifier.height(if (short) 4.dp else 16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(AppIcons.lyrics, contentDescription = null, tint = C.Accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                "Letra",
                color = C.Text,
                fontFamily = SerifFamily,
                fontWeight = FontWeight.Bold,
                fontSize = if (compact) 17.sp else 19.sp,
                modifier = Modifier.weight(1f),
            )
            when (kind) {
                "synced" -> Pill("Letra sincronizada", color = C.Mint, background = C.Mint.copy(alpha = 0.14f), leading = AppIcons.sparkle)
                "plain" -> Pill("Letra simples", color = C.Info, background = C.Info.copy(alpha = 0.14f))
                else -> Pill("Sem letra", color = C.Muted, background = C.SurfaceHover)
            }
            if (onStage != null) {
                IconBtn(
                    AppIcons.maximize,
                    "Modo palco (letra em tela cheia)",
                    onStage,
                    tint = C.TextSoft,
                    size = 34.dp,
                    iconSize = 17.dp,
                    borderColor = C.Border,
                )
            }
        }
        Spacer(Modifier.height(if (short) 4.dp else 8.dp))
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (kind == "synced") {
                IconBtn(
                    AppIcons.minus,
                    "Atrasar letra em 0,1 s",
                    { controller.adjustLyricsOffset(-100) },
                    tint = C.TextSoft,
                    size = 34.dp,
                    iconSize = 17.dp,
                    borderColor = C.Border,
                )
                Text(
                    formatOffset(offset),
                    color = if (offset == 0) C.TextSoft else C.Accent,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.width(64.dp),
                )
                IconBtn(
                    AppIcons.plus,
                    "Adiantar letra em 0,1 s",
                    { controller.adjustLyricsOffset(100) },
                    tint = C.TextSoft,
                    size = 34.dp,
                    iconSize = 17.dp,
                    borderColor = C.Border,
                )
                if (offset != 0) {
                    FilterChip("Zerar", selected = false, onClick = { controller.resetLyricsOffset() })
                }
                Spacer(Modifier.width(6.dp))
            }
            FilterChip(
                label = if (kind == "none") "Associar letra .lrc" else "Trocar .lrc",
                selected = false,
                onClick = { actions.pickLrc() },
                icon = AppIcons.link,
            )
            if (kind != "none") {
                FilterChip(
                    label = "Compartilhar letra",
                    selected = false,
                    onClick = { scope.launch { shareLyricPoster(context, controller, track) } },
                    icon = AppIcons.external,
                )
            }
            if (isCustom) {
                IconBtn(
                    AppIcons.trash,
                    "Remover letra personalizada",
                    { controller.clearLrc() },
                    tint = C.Danger,
                    size = 34.dp,
                    iconSize = 17.dp,
                    borderColor = C.Danger.copy(alpha = 0.4f),
                )
            }
        }
        Spacer(Modifier.height(if (short) 2.dp else 4.dp))
        val current = lyrics
        when {
            kind == "none" || current == null || current.isEmpty -> {
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = compact).padding(horizontal = 12.dp, vertical = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(AppIcons.lyrics, contentDescription = null, tint = C.Faint, modifier = Modifier.size(34.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("Sem letra para esta música", color = C.TextSoft, fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Coloque um arquivo .lrc com o mesmo nome na pasta da música ou toque em \"Associar letra .lrc\".",
                        color = C.Muted,
                        fontSize = 12.5.sp,
                        lineHeight = 18.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 340.dp),
                    )
                }
            }
            else -> {
                LyricsView(
                    lyrics = current,
                    offsetMs = if (kind == "synced") offset else 0,
                    onSeek = { controller.engine.seekTo(it) },
                    modifier = Modifier.fillMaxWidth().weight(1f),
                )
            }
        }
    }
}

@Composable
private fun CompactBottomControls(state: PlaybackUiState) {
    val controller = LocalAppController.current
    val volumeIcon = when {
        state.muted || state.volume == 0 -> AppIcons.volumeMute
        state.volume < 55 -> AppIcons.volumeLow
        else -> AppIcons.volume
    }
    Column(Modifier.fillMaxWidth().background(C.Sidebar)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.Border))
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
            SeekBar(durationMs = state.durationMs, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                TransportControls(
                    state = state,
                    modifier = Modifier.weight(1f),
                    playSize = 52.dp,
                    iconSize = 23.dp,
                    gap = 12.dp,
                )
                IconBtn(
                    icon = volumeIcon,
                    contentDescription = if (state.muted) "Reativar som" else "Silenciar",
                    onClick = { controller.engine.toggleMute() },
                    tint = if (state.muted) C.Danger else C.TextSoft,
                    size = 40.dp,
                    iconSize = 20.dp,
                )
            }
        }
    }
}

private fun formatOffset(offsetMs: Int): String {
    if (offsetMs == 0) return "0,0 s"
    return String.format(Locale.ROOT, "%+.1f s", offsetMs / 1000f).replace('.', ',')
}

/** Compartilha o arquivo de áudio (quando acessível por URI) ou o nome da faixa. */
fun shareTrack(context: Context, track: Track) {
    val title = track.title.ifBlank { PathTools.fileStem(track.path) }
    val artist = track.artist.ifBlank { "Artista desconhecido" }
    val send = Intent(Intent.ACTION_SEND).apply {
        if (PathTools.isContentUri(track.path)) {
            type = "audio/*"
            putExtra(Intent.EXTRA_STREAM, Uri.parse(track.path))
            clipData = android.content.ClipData.newRawUri(title, Uri.parse(track.path))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } else {
            val file = File(track.path)
            if (file.isFile) {
                type = "audio/*"
                putExtra(Intent.EXTRA_STREAM, Uri.fromFile(file))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, "$title — $artist")
            }
        }
        putExtra(Intent.EXTRA_SUBJECT, title)
    }
    runCatching { context.startActivity(Intent.createChooser(send, "Compartilhar música")) }
}
