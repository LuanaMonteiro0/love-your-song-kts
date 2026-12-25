package com.loveyoursong.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Marca do Love Your Song em Compose, fiel à placa dourada do app de desktop. */
@Composable
fun LogoMark(modifier: Modifier = Modifier, size: Dp = 42.dp) {
    Canvas(modifier = modifier.size(size)) {
        val unit = this.size.minDimension / 44f
        withTransform({ scale(unit, unit, pivot = Offset.Zero) }) {
            val tile = Path().apply {
                addRoundRect(RoundRect(Rect(0f, 0f, 44f, 44f), CornerRadius(13.5f, 13.5f)))
            }
            drawPath(
                tile,
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFFFFC96E), Color(0xFFFFAD4A), Color(0xFFFF7A5C)),
                    start = Offset(0f, 0f),
                    end = Offset(44f, 44f),
                ),
            )
            clipPath(tile) {
                // Brilho de vidro no topo.
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color(0x52FFFFFF), Color(0x00FFFFFF)),
                        startY = 0f,
                        endY = 25f,
                    ),
                    topLeft = Offset(0f, 0f),
                    size = Size(44f, 25f),
                )
                // Halo quente no canto inferior esquerdo.
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x28FFFFFF), Color(0x00FFFFFF)),
                        center = Offset(7f, 40f),
                        radius = 24f,
                    ),
                    topLeft = Offset(0f, 16f),
                    size = Size(44f, 28f),
                )

                // Coração com o play vazado (mostra o degradê da placa).
                val heart = Path().apply {
                    moveTo(22f, 35.6f)
                    cubicTo(19.2f, 33f, 7.8f, 25.2f, 7.8f, 17.2f)
                    cubicTo(7.8f, 12.1f, 11.6f, 8.8f, 15.5f, 8.8f)
                    cubicTo(18.5f, 8.8f, 20.9f, 10.5f, 22f, 13.1f)
                    cubicTo(23.1f, 10.5f, 25.5f, 8.8f, 28.5f, 8.8f)
                    cubicTo(32.4f, 8.8f, 36.2f, 12.1f, 36.2f, 17.2f)
                    cubicTo(36.2f, 25.2f, 24.8f, 33f, 22f, 35.6f)
                    close()
                }
                val cutout = Path().apply {
                    moveTo(19.6f, 16.9f)
                    lineTo(19.6f, 25.7f)
                    quadraticTo(19.6f, 26.5f, 20.3f, 26.1f)
                    lineTo(27.2f, 21.9f)
                    quadraticTo(27.9f, 21.5f, 27.2f, 21.1f)
                    lineTo(20.3f, 16.5f)
                    quadraticTo(19.6f, 16.1f, 19.6f, 16.9f)
                    close()
                }
                val mark = Path.combine(PathOperation.Difference, heart, cutout)
                drawPath(mark, color = C.AccentInk)

                // Ponto menta com aro escuro.
                drawCircle(color = Color(0xFF7FE9CD), radius = 2.35f, center = Offset(35.4f, 35.4f))
                drawCircle(
                    color = Color(0x461B1305),
                    radius = 2.35f,
                    center = Offset(35.4f, 35.4f),
                    style = Stroke(width = 1.4f),
                )
            }
            // Contorno interno discreto.
            drawPath(tile, color = Color(0x34FFFFFF), style = Stroke(width = 1.0f))
        }
    }
}
