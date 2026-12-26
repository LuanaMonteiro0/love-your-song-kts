package com.loveyoursong.app.ui

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import com.loveyoursong.app.AppController
import com.loveyoursong.app.ToastKind
import com.loveyoursong.app.core.PathTools
import com.loveyoursong.app.core.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private const val POSTER_W = 1080
private const val POSTER_H = 1350

/**
 * Gera um cartão 1080×1350 com capa, título/artista e o trecho atual da letra, salva em cache
 * e abre o seletor de compartilhamento via FileProvider. Devolve false se não houver letra.
 */
suspend fun shareLyricPoster(context: Context, controller: AppController, track: Track): Boolean {
    val snippet = controller.currentLyricSnippet()
    if (snippet.isNullOrBlank()) {
        controller.toast("Esta música não tem letra para compartilhar.", ToastKind.INFO)
        return false
    }
    val title = track.title.ifBlank { PathTools.fileStem(track.path) }
    val artist = track.artist.ifBlank { "Artista desconhecido" }
    val file = withContext(Dispatchers.IO) {
        runCatching {
            val cover = runCatching {
                synchronized(controller.covers) { controller.covers.cover(track, 480) }
            }.getOrNull()
            val bitmap = renderLyricPoster(title, artist, snippet, cover)
            val dir = File(context.cacheDir, "shared").apply { mkdirs() }
            val out = File(dir, "letra-love-your-song.png")
            FileOutputStream(out).use { stream ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)
            }
            bitmap.recycle()
            out
        }.getOrNull()
    }
    if (file == null) {
        controller.toast("Não foi possível gerar a imagem da letra.", ToastKind.ERROR)
        return false
    }
    return try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "Letra de $title — $artist")
            clipData = ClipData.newUri(context.contentResolver, "letra", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, "Compartilhar letra")
        if (context !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
        true
    } catch (_: Exception) {
        controller.toast("Não foi possível compartilhar a imagem da letra.", ToastKind.ERROR)
        false
    }
}

private fun renderLyricPoster(title: String, artist: String, snippet: String, cover: Bitmap?): Bitmap {
    val bitmap = Bitmap.createBitmap(POSTER_W, POSTER_H, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)

    // Fundo em gradiente noturno com brilho dourado suave no alto.
    val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, 0f, POSTER_H.toFloat(),
            intArrayOf(0xFF101B30.toInt(), 0xFF0B1220.toInt(), 0xFF070B14.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRect(0f, 0f, POSTER_W.toFloat(), POSTER_H.toFloat(), bgPaint)
    val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = RadialGradient(
            POSTER_W / 2f, 250f, 520f,
            intArrayOf(0x33FFB454, 0x00090E19),
            null,
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawCircle(POSTER_W / 2f, 250f, 520f, glow)

    // Capa em quadrado arredondado.
    val coverLeft = (POSTER_W - 320) / 2f
    val coverTop = 88f
    val coverRect = RectF(coverLeft, coverTop, coverLeft + 320f, coverTop + 320f)
    val clip = Path().apply { addRoundRect(coverRect, 36f, 36f, Path.Direction.CW) }
    canvas.save()
    canvas.clipPath(clip)
    val coverBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF17243C.toInt() }
    canvas.drawRect(coverRect, coverBg)
    if (cover != null) {
        val scale = maxOf(coverRect.width() / cover.width, coverRect.height() / cover.height)
        val dw = cover.width * scale
        val dh = cover.height * scale
        val left = coverRect.centerX() - dw / 2f
        val top = coverRect.centerY() - dh / 2f
        val dst = RectF(left, top, left + dw, top + dh)
        canvas.drawBitmap(cover, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
    } else {
        drawCentered(canvas, "♪", POSTER_W / 2f, coverRect.centerY(), 110f, 0xFF5F6F8C.toInt(), serif = true, bold = true)
    }
    canvas.restore()
    val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3f
        color = 0x88FFB454.toInt()
    }
    canvas.drawRoundRect(coverRect, 36f, 36f, border)

    // Título e artista.
    var y = coverTop + 320f + 42f
    y = drawWrappedCentered(canvas, title, y, 54f, 0xFFF5F1E8.toInt(), bold = true, serif = true, maxLines = 2)
    y += 8f
    y = drawWrappedCentered(canvas, artist, y, 34f, 0xFFC9D2E3.toInt(), bold = false, serif = false, maxLines = 1)

    // Linha divisória dourada.
    y += 30f
    val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        strokeWidth = 3f
        color = 0x99FFB454.toInt()
    }
    canvas.drawLine(POSTER_W / 2f - 90f, y, POSTER_W / 2f + 90f, y, linePaint)
    y += 44f

    // Trecho da letra, centralizado e com no máximo 5 linhas.
    val lyricStart = y
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF5F1E8.toInt()
        textSize = 48f
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        // O StaticLayout cuida do alinhamento; Paint.Align.CENTER aqui deslocaria
        // cada linha para a esquerda.
        textAlign = Paint.Align.LEFT
    }
    val lyricPadding = 90f
    val maxWidth = (POSTER_W - lyricPadding * 2).toInt()
    val layout = StaticLayout.Builder.obtain(snippet, 0, snippet.length, paint, maxWidth)
        .setAlignment(Layout.Alignment.ALIGN_CENTER)
        .setLineSpacing(12f, 1f)
        .setMaxLines(5)
        .setEllipsize(android.text.TextUtils.TruncateAt.END)
        .build()
    val available = (POSTER_H - 130f - lyricStart).coerceAtLeast(80f)
    val dy = if (layout.height > available) (available / layout.height).coerceAtMost(1f) else 1f
    canvas.save()
    canvas.translate(lyricPadding, lyricStart)
    if (dy < 1f) {
        // Escala em torno do centro horizontal do bloco para continuar centralizado.
        canvas.scale(dy, dy, maxWidth / 2f, 0f)
    }
    layout.draw(canvas)
    canvas.restore()

    // Marca no rodapé.
    val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFB454.toInt()
        textSize = 30f
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        letterSpacing = 0.08f
    }
    canvas.drawText("Love Your Song", POSTER_W / 2f, POSTER_H - 58f, brandPaint)
    val footPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF8A99B3.toInt()
        textSize = 21f
        textAlign = Paint.Align.CENTER
        letterSpacing = 0.12f
    }
    canvas.drawText("SUA MÚSICA, SUAS LETRAS", POSTER_W / 2f, POSTER_H - 28f, footPaint)
    return bitmap
}

private fun drawCentered(
    canvas: Canvas,
    text: String,
    cx: Float,
    cy: Float,
    size: Float,
    color: Int,
    serif: Boolean,
    bold: Boolean,
) {
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = size
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(
            if (serif) Typeface.SERIF else Typeface.SANS_SERIF,
            if (bold) Typeface.BOLD else Typeface.NORMAL,
        )
    }
    val metrics = paint.fontMetrics
    canvas.drawText(text, cx, cy - (metrics.ascent + metrics.descent) / 2f, paint)
}

private fun drawWrappedCentered(
    canvas: Canvas,
    text: String,
    top: Float,
    size: Float,
    color: Int,
    bold: Boolean,
    serif: Boolean,
    maxLines: Int,
): Float {
    val padding = 70f
    val layoutWidth = (POSTER_W - padding * 2).toInt()
    val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = size
        // Mesmo motivo do trecho da letra: o alinhamento fica por conta do StaticLayout.
        textAlign = Paint.Align.LEFT
        typeface = Typeface.create(
            if (serif) Typeface.SERIF else Typeface.SANS_SERIF,
            if (bold) Typeface.BOLD else Typeface.NORMAL,
        )
    }
    val layout = StaticLayout.Builder.obtain(text, 0, text.length, paint, layoutWidth)
        .setAlignment(Layout.Alignment.ALIGN_CENTER)
        .setMaxLines(maxLines)
        .setEllipsize(android.text.TextUtils.TruncateAt.END)
        .build()
    canvas.save()
    canvas.translate(padding, top)
    layout.draw(canvas)
    canvas.restore()
    return top + layout.height
}
