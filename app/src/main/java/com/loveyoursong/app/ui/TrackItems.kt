package com.loveyoursong.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.loveyoursong.app.core.AlbumGroup
import com.loveyoursong.app.core.PathTools
import com.loveyoursong.app.core.Track
import com.loveyoursong.app.core.formatTime
import com.loveyoursong.app.core.formatTotalTime
import com.loveyoursong.app.core.isUnknownArtist

fun plural(count: Int, singular: String, plural: String): String = if (count == 1) singular else plural

/** Linha de música: capa, título, artista/álbum/duração, selo de letra, favorito e menu. */
@Composable
fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    isPlaying: Boolean,
    isFavorite: Boolean,
    lrcKind: String?,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
    number: Int? = null,
    showAlbum: Boolean = true,
    playlistId: String? = null,
) {
    val controller = LocalAppController.current
    val actions = LocalActions.current
    val title = track.title.ifBlank { PathTools.fileStem(track.path) }
    val artist = track.artist.ifBlank { "Artista desconhecido" }
    val subtitleParts = ArrayList<String>(3)
    subtitleParts.add(artist)
    if (showAlbum && track.album.isNotBlank() && !isUnknownArtist(track.album)) subtitleParts.add(track.album)
    subtitleParts.add(formatTime(track.durationMs))
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (isCurrent) C.SurfaceSoft else Color.Transparent)
            .clickable(onClick = onPlay)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null) {
            Box(Modifier.width(30.dp), contentAlignment = Alignment.Center) {
                if (isCurrent) {
                    Icon(
                        if (isPlaying) AppIcons.audioLines else AppIcons.play,
                        contentDescription = null,
                        tint = C.Accent,
                        modifier = Modifier.size(16.dp),
                    )
                } else {
                    Text(number.toString(), color = C.Muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                }
            }
            Spacer(Modifier.width(4.dp))
        }
        CoverImage(track, Modifier.size(46.dp), corner = 10.dp, px = 160)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = if (isCurrent) C.Accent else C.Text,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitleParts.joinToString(" · "),
                color = C.Muted,
                fontSize = 12.5.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (lrcKind != null) {
            Spacer(Modifier.width(6.dp))
            val synced = lrcKind == "synced"
            val tint = if (synced) C.Mint else C.Info
            Pill(
                text = "LRC",
                color = tint,
                background = tint.copy(alpha = 0.13f),
                leading = AppIcons.lyrics,
                iconSize = 11.dp,
            )
            Spacer(Modifier.width(2.dp))
        }
        IconBtn(
            icon = if (isFavorite) AppIcons.heartFilled else AppIcons.heart,
            contentDescription = if (isFavorite) "Remover das favoritas" else "Adicionar às favoritas",
            onClick = { controller.toggleFavorite(track) },
            tint = if (isFavorite) C.Accent else C.Muted,
            size = 36.dp,
            iconSize = 18.dp,
        )
        IconBtn(
            icon = AppIcons.more,
            contentDescription = "Mais opções",
            onClick = { actions.showDialog(AppDialog.TrackActions(track, playlistId)) },
            tint = C.Muted,
            size = 36.dp,
            iconSize = 18.dp,
        )
    }
}

/** Cartão de álbum para a grade de álbuns. */
@Composable
fun AlbumCard(album: AlbumGroup, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(C.Surface)
            .border(1.dp, C.Border, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
    ) {
        CoverImage(album.coverTrack, Modifier.fillMaxWidth().aspectRatio(1f), corner = 12.dp, px = 480)
        Spacer(Modifier.height(10.dp))
        Text(
            text = album.title,
            color = C.Text,
            fontFamily = SerifFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = album.artist.ifBlank { "Artista desconhecido" },
            color = C.Muted,
            fontSize = 12.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(3.dp))
        Text(
            text = "${album.count} ${plural(album.count, "música", "músicas")} · ${formatTotalTime(album.totalDurationMs)}",
            color = C.Faint,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
