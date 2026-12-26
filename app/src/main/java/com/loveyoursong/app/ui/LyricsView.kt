package com.loveyoursong.app.ui

import android.os.SystemClock
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loveyoursong.app.core.LyricLine
import com.loveyoursong.app.core.Lyrics
import kotlinx.coroutines.delay

private const val FOLLOW_PAUSE_MS = 3600L
private const val END_OFFSET_MS = 900L

/**
 * Letras: sincronizada (verso ativo em dourado, karaokê por palavra quando há
 * tempos por palavra, sublinhado de progresso, introdução pulsante e rolagem
 * automática que pausa por 3,6 s após o usuário rolar) ou simples (texto corrido).
 */
@Composable
fun LyricsView(
    lyrics: Lyrics,
    offsetMs: Int,
    modifier: Modifier = Modifier,
    onSeek: (Long) -> Unit,
    large: Boolean = false,
) {
    val controller = LocalAppController.current
    val scale = if (large) 1.42f else 1f
    val synced = lyrics.synced && lyrics.timedCount > 0
    if (!synced) {
        PlainLyrics(lyrics, modifier, scale)
        return
    }

    val position by controller.engine.position.collectAsStateWithLifecycle()
    val state by controller.engine.state.collectAsStateWithLifecycle()
    val durationMs = state.durationMs
    val displayPos = position + offsetMs
    val activeIndex = lyrics.activeIndex(displayPos)

    val listState = remember(lyrics) { LazyListState() }
    // 0 = seguindo; Long.MAX_VALUE = usuário rolando agora; outro valor = pausa até esse instante.
    val pauseUntil = remember(lyrics) { mutableStateOf(0L) }
    val programmaticUntil = remember(lyrics) { mutableStateOf(0L) }
    val density = LocalDensity.current

    // Detecta rolagem manual (toque, roda do mouse ou fling) sem confundir com a rolagem automática.
    LaunchedEffect(listState) {
        snapshotFlow { listState.isScrollInProgress }.collect { scrolling ->
            val now = SystemClock.uptimeMillis()
            if (scrolling) {
                if (now >= programmaticUntil.value) pauseUntil.value = Long.MAX_VALUE
            } else if (pauseUntil.value == Long.MAX_VALUE) {
                pauseUntil.value = SystemClock.uptimeMillis() + FOLLOW_PAUSE_MS
            }
        }
    }

    // Acompanha o verso ativo, centralizando-o suavemente.
    LaunchedEffect(lyrics, activeIndex) {
        if (activeIndex < 0) return@LaunchedEffect
        while (true) {
            val pause = pauseUntil.value
            if (pause == Long.MAX_VALUE) {
                delay(150)
                continue
            }
            val now = SystemClock.uptimeMillis()
            if (now < pause) {
                delay(minOf(pause - now, 150L).coerceAtLeast(20L))
                continue
            }
            break
        }
        val target = activeIndex + 1 // item 0 é a introdução
        // Espera o primeiro layout da lista para conhecer a altura visível.
        if (listState.layoutInfo.totalItemsCount == 0) delay(80)
        val viewport = listState.layoutInfo.viewportSize.height
        val approx = with(density) { (48f * scale).dp.roundToPx() }
        val scrollOffset = if (viewport > 0) -(viewport / 2 - approx / 2) else 0
        programmaticUntil.value = SystemClock.uptimeMillis() + 1400L
        runCatching { listState.animateScrollToItem(target, scrollOffset) }
        programmaticUntil.value = SystemClock.uptimeMillis() + 250L
    }

    val seekToLine: (LyricLine) -> Unit = { line ->
        val start = line.startMs
        if (start != null) {
            pauseUntil.value = 0L
            onSeek((start - offsetMs).coerceAtLeast(0).toLong())
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(top = 20.dp, bottom = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        item(key = "intro") {
            IntroDots(visible = activeIndex < 0, modifier = Modifier.fillMaxWidth())
        }
        itemsIndexed(lyrics.lines, key = { index, _ -> "line_$index" }) { index, line ->
            val isActive = index == activeIndex && line.startMs != null
            val start = line.startMs?.toLong() ?: 0L
            val end = if (line.startMs != null) {
                lyrics.lineEndMs(index, durationMs) ?: (line.startMs.toLong() + 5000L)
            } else 0L
            SyncedLine(
                line = line,
                active = isActive,
                displayPos = displayPos,
                lineStart = start,
                lineEnd = end,
                onClick = { seekToLine(line) },
                scale = scale,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
            )
        }
    }
}

@Composable
private fun IntroDots(visible: Boolean, modifier: Modifier = Modifier) {
    if (!visible) {
        Spacer(modifier.height(18.dp))
        return
    }
    val transition = rememberInfiniteTransition(label = "intro")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 1300, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    Column(
        modifier = modifier.height(64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            for (i in 0 until 3) {
                val wave = ((phase - i * 0.18f) % 1f + 1f) % 1f
                val glow = (1f - kotlin.math.abs(wave - 0.35f) / 0.35f).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(C.Accent.copy(alpha = 0.28f + 0.72f * glow)),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Introdução", color = C.Muted, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.2.sp)
    }
}

@Composable
private fun SyncedLine(
    line: LyricLine,
    active: Boolean,
    displayPos: Long,
    lineStart: Long,
    lineEnd: Long,
    onClick: () -> Unit,
    scale: Float,
    modifier: Modifier = Modifier,
) {
    val timed = line.startMs != null
    val base = if (timed) modifier.clickable(onClick = onClick) else modifier
    Column(
        modifier = base.padding(vertical = (if (active) 10f else 7f).times(if (scale > 1f) 1.35f else 1f).dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        when {
            active && line.hasWordTiming && line.text.isNotBlank() -> {
                KaraokeLine(line = line, displayPos = displayPos, lineEnd = lineEnd, scale = scale)
            }
            active -> {
                Text(
                    text = line.text.ifBlank { "♪" },
                    style = TextStyle(
                        color = C.Accent,
                        fontFamily = SerifFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = (21f * scale).sp,
                        lineHeight = (29f * scale).sp,
                        textAlign = TextAlign.Center,
                        shadow = Shadow(color = C.Accent.copy(alpha = 0.55f), offset = Offset.Zero, blurRadius = 18f),
                    ),
                )
            }
            else -> {
                Text(
                    text = line.text.ifBlank { "♪" },
                    style = TextStyle(
                        color = C.Text.copy(alpha = 0.58f),
                        fontFamily = SerifFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = (17.5f * scale).sp,
                        lineHeight = (25f * scale).sp,
                        textAlign = TextAlign.Center,
                    ),
                )
            }
        }
        if (active && timed) {
            Spacer(Modifier.height(8.dp))
            val fraction = lineProgress(displayPos, lineStart, lineEnd)
            Box(
                Modifier
                    .width(132.dp)
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(50))
                    .background(C.Border),
            ) {
                Box(Modifier.fillMaxWidth(fraction).height(2.5.dp).background(C.Accent))
            }
        }
    }
}

@Composable
private fun KaraokeLine(line: LyricLine, displayPos: Long, lineEnd: Long, scale: Float = 1f) {
    val measurer: TextMeasurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.fillMaxWidth().height((36f * scale).dp), contentAlignment = Alignment.Center) {
        val maxWidth = constraints.maxWidth
        val text = line.text.ifBlank { "♪" }
        val layout = remember(text, maxWidth, scale) {
            var fontSize = 21f * scale
            var result = measurer.measure(
                text = AnnotatedString(text),
                style = TextStyle(fontFamily = SerifFamily, fontWeight = FontWeight.Bold, fontSize = fontSize.sp, color = C.Text),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Visible,
            )
            if (result.size.width > maxWidth && result.size.width > 0 && maxWidth > 0) {
                fontSize *= (maxWidth.toFloat() / result.size.width).coerceAtLeast(0.5f)
                result = measurer.measure(
                    text = AnnotatedString(text),
                    style = TextStyle(fontFamily = SerifFamily, fontWeight = FontWeight.Bold, fontSize = fontSize.sp, color = C.Text),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Visible,
                )
            }
            result
        }
        val fraction = karaokeFraction(line, displayPos, lineEnd)
        Canvas(Modifier.fillMaxSize()) {
            val left = ((size.width - layout.size.width) / 2f).coerceAtLeast(0f)
            val top = (size.height - layout.size.height) / 2f
            val glow = Shadow(color = C.Accent.copy(alpha = 0.45f), offset = Offset.Zero, blurRadius = 16f)
            drawText(
                textLayoutResult = layout,
                color = C.Text.copy(alpha = 0.45f),
                topLeft = Offset(left, top),
            )
            val sungWidth = layout.size.width * fraction
            if (sungWidth > 0f) {
                clipRect(left = left, top = 0f, right = left + sungWidth, bottom = size.height) {
                    drawText(
                        textLayoutResult = layout,
                        color = C.Accent,
                        topLeft = Offset(left, top),
                        shadow = glow,
                    )
                }
            }
        }
    }
}

private fun lineProgress(pos: Long, start: Long, end: Long): Float {
    val span = (end - start).coerceAtLeast(1L)
    return ((pos - start).toFloat() / span).coerceIn(0f, 1f)
}

/** Fração do verso já "cantada", por tempos de palavra (ou proporcional se não houver). */
private fun karaokeFraction(line: LyricLine, posMs: Long, lineEndMs: Long): Float {
    if (!line.hasWordTiming) {
        val start = line.startMs?.toLong() ?: return 0f
        return lineProgress(posMs, start, lineEndMs)
    }
    val words = line.words
    var totalChars = 0
    for (word in words) totalChars += word.text.length.coerceAtLeast(1)
    if (totalChars == 0) return 0f
    var consumed = 0f
    for (i in words.indices) {
        val word = words[i]
        val start = word.startMs ?: continue
        if (posMs < start) break
        val end = words.getOrNull(i + 1)?.startMs?.toLong() ?: (lineEndMs - END_OFFSET_MS.toLong() / 2L)
        val span = (end - start).coerceAtLeast(1)
        val fraction = ((posMs - start).toFloat() / span).coerceIn(0f, 1f)
        consumed += word.text.length.coerceAtLeast(1) * fraction
        if (fraction < 1f) break
    }
    return (consumed / totalChars).coerceIn(0f, 1f)
}

@Composable
private fun PlainLyrics(lyrics: Lyrics, modifier: Modifier = Modifier, scale: Float = 1f) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        itemsIndexed(lyrics.lines) { _, line ->
            Text(
                text = line.text.ifBlank { "♪" },
                style = TextStyle(
                    color = C.Text.copy(alpha = 0.86f),
                    fontFamily = SerifFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = (17f * scale).sp,
                    lineHeight = (25f * scale).sp,
                    textAlign = TextAlign.Center,
                ),
                modifier = Modifier.fillMaxWidth().padding(vertical = (5f * scale).dp),
            )
        }
    }
}
