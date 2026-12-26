package com.loveyoursong.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loveyoursong.app.core.PathTools
import com.loveyoursong.app.core.formatTime

/** Tela cheia da fila: toque para tocar agora, remova, ou arraste pelo ícone para reordenar. */
@Composable
fun QueueSheet(onDismiss: () -> Unit) {
    val controller = LocalAppController.current
    val queue by controller.engine.queue.collectAsStateWithLifecycle()
    val state by controller.engine.state.collectAsStateWithLifecycle()
    val threshold = with(LocalDensity.current) { 58.dp.toPx() }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(Modifier.fillMaxSize().background(C.Bg)) {
            Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconBtn(AppIcons.arrowLeft, "Voltar", onDismiss, tint = C.Text, size = 42.dp, iconSize = 22.dp)
                    Spacer(Modifier.width(4.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Fila de reprodução",
                            color = C.Text,
                            fontFamily = SerifFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                        )
                        val n = queue.size
                        Text(
                            "$n ${plural(n, "música", "músicas")} · arraste pelo ícone para reordenar",
                            color = C.Muted,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                if (queue.isEmpty()) {
                    EmptyState(
                        icon = AppIcons.list,
                        title = "Fila vazia",
                        message = "Toque em uma música para começar e monte sua fila.",
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    LazyColumn(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 10.dp)) {
                        itemsIndexed(queue, key = { _, track -> track.key }) { index, track ->
                            val current = state.track?.key == track.key
                            QueueRow(
                                track = track,
                                index = index,
                                current = current,
                                threshold = threshold,
                                onPlayNow = { controller.engine.jumpToQueueKey(track.key) },
                                onRemove = { controller.engine.removeQueueItem(track.key) },
                                onMove = { delta -> controller.engine.moveQueueItem(track.key, delta) },
                            )
                        }
                        item { Spacer(Modifier.height(20.dp)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueueRow(
    track: com.loveyoursong.app.core.Track,
    index: Int,
    current: Boolean,
    threshold: Float,
    onPlayNow: () -> Unit,
    onRemove: () -> Unit,
    onMove: (Int) -> Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (current) C.SurfaceSoft else androidx.compose.ui.graphics.Color.Transparent)
            .clickable(onClick = onPlayNow)
            .padding(horizontal = 6.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(10.dp))
                .pointerInput(track.key, threshold) {
                    var acc = 0f
                    detectDragGestures(
                        onDragStart = { acc = 0f },
                        onDrag = { change, drag ->
                            change.consume()
                            acc += drag.y
                            var guard = 0
                            while (acc >= threshold && guard < 4) {
                                guard++
                                if (onMove(+1)) acc -= threshold else { acc = 0f; break }
                            }
                            while (acc <= -threshold && guard < 8) {
                                guard++
                                if (onMove(-1)) acc += threshold else { acc = 0f; break }
                            }
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(AppIcons.grip, contentDescription = "Arrastar para reordenar", tint = C.Muted, modifier = Modifier.size(20.dp))
        }
        Text(
            "${index + 1}",
            color = if (current) C.Accent else C.Faint,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(24.dp),
        )
        CoverImage(track, Modifier.size(42.dp), corner = 9.dp, px = 160)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title.ifBlank { PathTools.fileStem(track.path) },
                color = if (current) C.Accent else C.Text,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(1.dp))
            Text(
                buildString {
                    append(track.artist.ifBlank { "Artista desconhecido" })
                    if (track.durationMs > 0) append(" · ${formatTime(track.durationMs)}")
                },
                color = C.Muted,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (current) {
            Pill("Tocando", color = C.Accent, background = C.Accent.copy(alpha = 0.14f))
            Spacer(Modifier.width(2.dp))
        } else {
            IconBtn(AppIcons.play, "Tocar agora", onPlayNow, tint = C.TextSoft, size = 34.dp, iconSize = 16.dp)
        }
        IconBtn(
            icon = AppIcons.x,
            contentDescription = "Remover da fila",
            onClick = onRemove,
            tint = if (current) C.Faint else C.Muted,
            size = 34.dp,
            iconSize = 17.dp,
            enabled = !current,
        )
    }
}
