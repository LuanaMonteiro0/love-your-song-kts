package com.loveyoursong.app.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.Typeface
import com.loveyoursong.app.core.Track
import com.loveyoursong.app.core.normalizeText
import java.security.MessageDigest

/**
 * Arte gerada para músicas sem capa: um degradê quente com as iniciais da faixa,
 * anéis discretos e um brilho radial — a mesma família visual do app de desktop.
 */
object GeneratedCover {

    private val PALETTES = listOf(
        Triple("#FF9D4D", "#4E2747", "#FFD082"),
        Triple("#47B79A", "#12304A", "#93F0D6"),
        Triple("#7D8CFF", "#211B4C", "#BCC4FF"),
        Triple("#F27E9A", "#42203E", "#FFB6C8"),
        Triple("#F0A54A", "#48261B", "#FFDE96"),
        Triple("#3F93AE", "#112036", "#86E4EF"),
        Triple("#BC79E8", "#291A44", "#E5B8FF"),
        Triple("#E0705F", "#3A1D2A", "#FFB199"),
    )

    private val STOPWORDS = setOf(
        "a", "an", "the", "of", "and", "or", "in", "on", "for", "to", "with",
        "o", "os", "as", "um", "uma", "uns", "umas", "de", "do", "da",
        "em", "no", "na", "nos", "nas", "por", "para", "e", "ou", "sem", "com",
    )

    private fun palette(track: Track): Triple<String, String, String> {
        val digest = MessageDigest.getInstance("SHA-1").digest("${track.title}|${track.artist}".toByteArray(Charsets.UTF_8))
        val seed = ((digest[0].toInt() and 0xFF) shl 24) or
            ((digest[1].toInt() and 0xFF) shl 16) or
            ((digest[2].toInt() and 0xFF) shl 8) or
            (digest[3].toInt() and 0xFF)
        return PALETTES[seed % PALETTES.size]
    }

    fun initials(track: Track): String {
        val title = track.title.ifBlank { track.stem }.ifBlank { "♪" }.trim()
        val words = title.replace('-', ' ').split(Regex("\\s+")).filter { it.isNotEmpty() }
        val significant = words.filter { normalizeText(it) !in STOPWORDS }
        val picked = significant.ifEmpty { words }
        if (picked.isEmpty()) {
            val artist = track.artist.trim()
            return (artist.take(1).ifEmpty { "♪" }).uppercase()
        }
        if (picked.size == 1) return picked[0].take(1).uppercase()
        return (picked[0].take(1) + picked[1].take(1)).uppercase()
    }

    fun render(track: Track, sizePx: Int): Bitmap {
        val size = sizePx.coerceAtLeast(16)
        val w = size.toFloat()
        val h = size.toFloat()
        val (topHex, baseHex, glowHex) = palette(track)
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        // Degradê principal: topo (0) → base (0,45) → bem escuro (1).
        val deep = darken(Color.parseColor(baseHex), 185f)
        paint.shader = LinearGradient(
            0f, 0f, w, h,
            intArrayOf(Color.parseColor(topHex), Color.parseColor(baseHex), deep),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, paint)

        // Brilho quente no canto superior direito.
        paint.shader = RadialGradient(
            0.80f * w, 0.16f * h, 0.80f * w,
            intArrayOf(withAlpha(Color.parseColor(glowHex), 150), withAlpha(Color.parseColor(glowHex), 36), Color.TRANSPARENT),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, paint)

        // Sombra suave na base.
        paint.shader = RadialGradient(
            0.12f * w, 0.94f * h, 0.66f * w,
            intArrayOf(Color.argb(120, 0, 0, 0), Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(0f, 0f, w, h, paint)
        paint.shader = null

        // Anéis de "disco" no canto superior direito.
        paint.style = Paint.Style.STROKE
        val cx = 0.84f * w
        val cy = 0.20f * h
        val radii = floatArrayOf(0.13f, 0.20f, 0.27f, 0.34f)
        for ((index, fraction) in radii.withIndex()) {
            paint.color = Color.argb(if (index % 2 == 0) 24 else 15, 255, 255, 255)
            paint.strokeWidth = w * 0.010f
            canvas.drawCircle(cx, cy, fraction * w, paint)
        }
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(40, 255, 255, 255)
        canvas.drawCircle(cx, cy, 0.024f * w, paint)

        // Iniciais em serifa, cor creme, com sombra discreta.
        val text = initials(track)
        val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
            textSize = 0.50f * w
            letterSpacing = 0.02f
        }
        val x = 0.10f * w
        val baseline = 0.80f * h
        textPaint.color = Color.argb(70, 0, 0, 0)
        canvas.drawText(text, x + 0.012f * w, baseline + 0.016f * h, textPaint)
        textPaint.color = Color.argb(236, 245, 241, 232)
        canvas.drawText(text, x, baseline, textPaint)

        // Traço e ponto de assinatura.
        paint.color = Color.argb(45, 255, 255, 255)
        paint.strokeWidth = w * 0.006f
        canvas.drawLine(0.10f * w, 0.885f * h, 0.62f * w, 0.885f * h, paint)
        paint.color = Color.parseColor("#FFD082")
        canvas.drawCircle(0.67f * w, 0.885f * h, 0.018f * w, paint)

        return bitmap
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))

    private fun darken(color: Int, factor: Float): Int {
        val f = 100f / factor
        return Color.rgb(
            (Color.red(color) * f).toInt().coerceIn(0, 255),
            (Color.green(color) * f).toInt().coerceIn(0, 255),
            (Color.blue(color) * f).toInt().coerceIn(0, 255),
        )
    }
}
