package com.loveyoursong.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loveyoursong.app.core.formatTime
import com.loveyoursong.app.playback.PlaybackUiState
import kotlin.math.roundToInt

@Composable
fun AppSlider(
    value: Float,
    onChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onFinished: (() -> Unit)? = null,
) {
    Slider(
        value = value.coerceIn(0f, 1f),
        onValueChange = onChange,
        onValueChangeFinished = onFinished,
        enabled = enabled,
        valueRange = 0f..1f,
        colors = SliderDefaults.colors(
            thumbColor = C.Accent,
            activeTrackColor = C.Accent,
            inactiveTrackColor = C.BorderStrong,
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent,
            disabledThumbColor = C.Faint,
            disabledActiveTrackColor = C.Border,
            disabledInactiveTrackColor = C.Border,
        ),
        modifier = modifier,
    )
}

/** Barra de progresso com tempos; arrastar atualiza a prévia e soltar busca a posição. */
@Composable
fun SeekBar(durationMs: Long, modifier: Modifier = Modifier, showTimes: Boolean = true) {
    val controller = LocalAppController.current
    val position by controller.engine.position.collectAsStateWithLifecycle()
    var drag by remember { mutableStateOf<Float?>(null) }
    val duration = durationMs.coerceAtLeast(0L)
    val fraction = when {
        drag != null -> drag!!
        duration > 0 -> (position.toFloat() / duration).coerceIn(0f, 1f)
        else -> 0f
    }
    val shownPosition = drag?.let { (it * duration).toLong() } ?: position.coerceAtLeast(0L)
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        if (showTimes) {
            Text(
                formatTime(shownPosition.coerceAtMost(if (duration > 0) duration else shownPosition)),
                color = C.Muted,
                fontSize = 11.5.sp,
                modifier = Modifier.width(44.dp),
            )
        }
        AppSlider(
            value = fraction,
            enabled = duration > 0,
            onChange = { if (drag != null || duration > 0) drag = it },
            onFinished = {
                val target = drag
                drag = null
                if (target != null && duration > 0) controller.engine.seekTo((target * duration).toLong())
            },
            modifier = Modifier.weight(1f),
        )
        if (showTimes) {
            Text(
                formatTime(duration),
                color = C.Muted,
                fontSize = 11.5.sp,
                textAlign = TextAlign.End,
                modifier = Modifier.width(44.dp),
            )
        }
    }
}

/** Controles de transporte (aleatório, anterior, tocar/pausar, próxima, repetir). */
@Composable
fun TransportControls(
    state: PlaybackUiState,
    modifier: Modifier = Modifier,
    playSize: Dp = 46.dp,
    iconSize: Dp = 20.dp,
    gap: Dp = 4.dp,
) {
    val controller = LocalAppController.current
    val hasTrack = state.track != null
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(gap, Alignment.CenterHorizontally),
    ) {
        IconBtn(
            icon = AppIcons.shuffle,
            contentDescription = if (state.shuffle) "Desligar aleatório" else "Ligar aleatório",
            onClick = { controller.engine.toggleShuffle() },
            tint = if (state.shuffle) C.Accent else C.Muted,
            size = 38.dp,
            iconSize = iconSize - 2.dp,
            enabled = hasTrack,
            background = if (state.shuffle) C.Accent.copy(alpha = 0.12f) else null,
        )
        IconBtn(
            icon = AppIcons.previous,
            contentDescription = "Anterior",
            onClick = { controller.engine.previous() },
            tint = C.Text,
            size = 40.dp,
            iconSize = iconSize + 2.dp,
            enabled = hasTrack,
        )
        Box(
            modifier = Modifier
                .size(playSize)
                .clip(CircleShape)
                .background(if (hasTrack) C.Accent else C.SurfaceHover)
                .clickable(enabled = hasTrack) { controller.engine.togglePlayPause() },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (state.isPlaying) AppIcons.pause else AppIcons.play,
                contentDescription = if (state.isPlaying) "Pausar" else "Tocar",
                tint = if (hasTrack) C.AccentInk else C.Faint,
                modifier = Modifier.size(iconSize + 4.dp),
            )
        }
        IconBtn(
            icon = AppIcons.next,
            contentDescription = "Próxima",
            onClick = { controller.engine.next(manual = true) },
            tint = C.Text,
            size = 40.dp,
            iconSize = iconSize + 2.dp,
            enabled = state.hasNext,
        )
        IconBtn(
            icon = if (state.repeat == "one") AppIcons.repeatOne else AppIcons.repeat,
            contentDescription = when (state.repeat) {
                "one" -> "Repetir uma música"
                "all" -> "Repetir tudo"
                else -> "Repetir desligado"
            },
            onClick = { controller.engine.cycleRepeat() },
            tint = if (state.repeat != "off") C.Accent else C.Muted,
            size = 38.dp,
            iconSize = iconSize - 2.dp,
            enabled = hasTrack,
            background = if (state.repeat != "off") C.Accent.copy(alpha = 0.12f) else null,
        )
    }
}

/** Volume com botão de mudo (o mudo vale só para a sessão). */
@Composable
fun VolumeControl(state: PlaybackUiState, modifier: Modifier = Modifier, sliderWidth: Dp = 104.dp) {
    val controller = LocalAppController.current
    val volumeIcon = when {
        state.muted || state.volume == 0 -> AppIcons.volumeMute
        state.volume < 55 -> AppIcons.volumeLow
        else -> AppIcons.volume
    }
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        IconBtn(
            icon = volumeIcon,
            contentDescription = if (state.muted) "Reativar som" else "Silenciar",
            onClick = { controller.engine.toggleMute() },
            tint = if (state.muted) C.Danger else C.TextSoft,
            size = 36.dp,
            iconSize = 19.dp,
        )
        AppSlider(
            value = if (state.muted) 0f else state.volume / 100f,
            onChange = { controller.engine.setVolume((it * 100f).roundToInt()) },
            modifier = Modifier.width(sliderWidth),
        )
    }
}

/** Barra fixa do player em telas largas (sempre visível, como no app de desktop). */
@Composable
fun PlayerBar(modifier: Modifier = Modifier) {
    val controller = LocalAppController.current
    val state by controller.engine.state.collectAsStateWithLifecycle()
    val favorites by controller.favorites.collectAsStateWithLifecycle()
    val track = state.track
    Column(modifier.fillMaxWidth().background(C.Sidebar)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(C.Border))
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Faixa atual
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (track != null) {
                    Row(
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                            .clickable { controller.goNowPlaying() },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CoverImage(track, Modifier.size(50.dp), corner = 10.dp, px = 160)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f, fill = false)) {
                            Text(
                                track.title.ifBlank { "Faixa sem título" },
                                color = C.Text,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                track.artist.ifBlank { "Artista desconhecido" },
                                color = C.Muted,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconBtn(
                        icon = if (track.key in favorites) AppIcons.heartFilled else AppIcons.heart,
                        contentDescription = if (track.key in favorites) "Remover das favoritas" else "Adicionar às favoritas",
                        onClick = { controller.toggleFavorite(track) },
                        tint = if (track.key in favorites) C.Accent else C.Muted,
                        size = 36.dp,
                        iconSize = 18.dp,
                    )
                } else {
                    Column(Modifier.padding(start = 4.dp)) {
                        Text("Nada tocando", color = C.TextSoft, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                        Spacer(Modifier.height(2.dp))
                        Text("Escolha uma música na biblioteca para começar", color = C.Muted, fontSize = 12.sp)
                    }
                }
            }

            Spacer(Modifier.width(20.dp))

            // Transporte + progresso
            Column(Modifier.weight(1.5f), horizontalAlignment = Alignment.CenterHorizontally) {
                TransportControls(state = state, iconSize = 20.dp, gap = 8.dp)
                SeekBar(durationMs = state.durationMs, modifier = Modifier.fillMaxWidth().padding(top = 2.dp))
            }

            Spacer(Modifier.width(20.dp))

            // Letra / tela cheia + volume
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.End,
            ) {
                AppButton(
                    text = "Letra",
                    onClick = { controller.goNowPlaying() },
                    primary = false,
                    icon = AppIcons.lyrics,
                    enabled = state.track != null,
                    compact = true,
                )
                Spacer(Modifier.width(10.dp))
                VolumeControl(state = state, sliderWidth = 96.dp)
            }
        }
    }
}

/** Mini player da barra inferior em telas compactas. */
@Composable
fun MiniPlayer(modifier: Modifier = Modifier) {
    val controller = LocalAppController.current
    val state by controller.engine.state.collectAsStateWithLifecycle()
    val track = state.track ?: return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(C.Sidebar)
            .clickable { controller.goNowPlaying() },
    ) {
        MiniProgress(durationMs = state.durationMs)
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CoverImage(track, Modifier.size(42.dp), corner = 9.dp, px = 160)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track.title.ifBlank { "Faixa sem título" },
                    color = C.Text,
                    fontSize = 13.5.sp,
                    fontWeight = FontWeight.SemiBold,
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
            IconBtn(
                icon = if (state.isPlaying) AppIcons.pause else AppIcons.play,
                contentDescription = if (state.isPlaying) "Pausar" else "Tocar",
                onClick = { controller.engine.togglePlayPause() },
                tint = C.AccentInk,
                size = 38.dp,
                iconSize = 20.dp,
                background = C.Accent,
            )
            Spacer(Modifier.width(4.dp))
            IconBtn(
                icon = AppIcons.next,
                contentDescription = "Próxima",
                onClick = { controller.engine.next(manual = true) },
                tint = if (state.hasNext) C.Text else C.Faint,
                size = 38.dp,
                iconSize = 22.dp,
                enabled = state.hasNext,
            )
        }
    }
}

/** Só o traço de progresso acompanha a posição, sem recompor o mini player inteiro. */
@Composable
private fun MiniProgress(durationMs: Long) {
    val controller = LocalAppController.current
    val position by controller.engine.position.collectAsStateWithLifecycle()
    val fraction = if (durationMs > 0) (position.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    Box(Modifier.fillMaxWidth().height(2.dp).background(C.Border)) {
        Box(Modifier.fillMaxWidth(fraction).height(2.dp).background(C.Accent))
    }
}
