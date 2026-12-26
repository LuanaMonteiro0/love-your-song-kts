package com.loveyoursong.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * Ícones vetoriais do Love Your Song (mesmos desenhos de traço arredondado do app
 * de desktop). São ImageVectors tingidos pelo Icon(); nenhum recurso de imagem é necessário.
 */
private fun buildIcon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply(block).build()

private fun ImageVector.Builder.strokePath(d: String, width: Float = 1.9f) {
    addPath(
        pathData = addPathNodes(d),
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )
}

private fun ImageVector.Builder.fillPath(d: String) {
    addPath(
        pathData = addPathNodes(d),
        fill = SolidColor(Color.Black),
        stroke = null,
    )
}

private fun ImageVector.Builder.fillStrokePath(d: String, width: Float = 1.9f) {
    addPath(
        pathData = addPathNodes(d),
        fill = SolidColor(Color.Black),
        stroke = SolidColor(Color.Black),
        strokeLineWidth = width,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    )
}

private fun circleD(cx: Float, cy: Float, r: Float): String =
    "M ${cx - r},$cy a $r,$r 0 1,0 ${r * 2},0 a $r,$r 0 1,0 ${-r * 2},0 Z"

private fun lineD(x1: Float, y1: Float, x2: Float, y2: Float): String = "M $x1,$y1 L $x2,$y2"

private fun polylineD(vararg pts: Float): String =
    pts.toList().chunked(2).mapIndexed { index, p -> "${if (index == 0) "M" else "L"} ${p[0]},${p[1]}" }.joinToString(" ")

private fun roundRectD(x: Float, y: Float, w: Float, h: Float, r: Float): String =
    "M ${x + r},$y L ${x + w - r},$y Q ${x + w},$y ${x + w},${y + r} L ${x + w},${y + h - r} Q ${x + w},${y + h} ${x + w - r},${y + h} " +
        "L ${x + r},${y + h} Q $x,${y + h} $x,${y + h - r} L $x,${y + r} Q $x,$y ${x + r},$y Z"

private fun ImageVector.Builder.strokeCircle(cx: Float, cy: Float, r: Float, width: Float = 1.9f) = strokePath(circleD(cx, cy, r), width)

object AppIcons {
    val play: ImageVector by lazy {
        buildIcon("play") {
            fillPath("M7 4.8v14.4a.9.9 0 0 0 1.37.77l11.6-7.2a.9.9 0 0 0 0-1.54L8.37 4.03A.9.9 0 0 0 7 4.8z")
        }
    }

    val pause: ImageVector by lazy {
        buildIcon("pause") {
            fillPath(roundRectD(6f, 4.5f, 4.4f, 15f, 1.5f))
            fillPath(roundRectD(13.6f, 4.5f, 4.4f, 15f, 1.5f))
        }
    }

    val previous: ImageVector by lazy {
        buildIcon("previous") {
            fillPath(roundRectD(4.5f, 5f, 2.4f, 14f, 1.2f))
            fillPath("M19.5 5.6v12.8a.9.9 0 0 1-1.38.76L8.6 12.76a.9.9 0 0 1 0-1.52l9.52-6.4a.9.9 0 0 1 1.38.76z")
        }
    }

    val next: ImageVector by lazy {
        buildIcon("next") {
            fillPath(roundRectD(17.1f, 5f, 2.4f, 14f, 1.2f))
            fillPath("M4.5 5.6v12.8a.9.9 0 0 0 1.38.76l9.52-6.4a.9.9 0 0 0 0-1.52l-9.52-6.4a.9.9 0 0 0-1.38.76z")
        }
    }

    val shuffle: ImageVector by lazy {
        buildIcon("shuffle") {
            strokePath(polylineD(16f, 3f, 21f, 3f, 21f, 8f))
            strokePath(lineD(4f, 20f, 21f, 3f))
            strokePath(polylineD(21f, 16f, 21f, 21f, 16f, 21f))
            strokePath(lineD(15f, 15f, 21f, 21f))
            strokePath(lineD(4f, 4f, 9f, 9f))
        }
    }

    val repeat: ImageVector by lazy {
        buildIcon("repeat") {
            strokePath(polylineD(17f, 1f, 21f, 5f, 17f, 9f))
            strokePath("M3 11V9a4 4 0 0 1 4-4h14")
            strokePath(polylineD(7f, 23f, 3f, 19f, 7f, 15f))
            strokePath("M21 13v2a4 4 0 0 1-4 4H3")
        }
    }

    val repeatOne: ImageVector by lazy {
        buildIcon("repeatOne") {
            strokePath(polylineD(17f, 1f, 21f, 5f, 17f, 9f))
            strokePath("M3 11V9a4 4 0 0 1 4-4h14")
            strokePath(polylineD(7f, 23f, 3f, 19f, 7f, 15f))
            strokePath("M21 13v2a4 4 0 0 1-4 4H3")
            strokePath("M11 10h1.5v4", 2.2f)
        }
    }

    val heart: ImageVector by lazy {
        buildIcon("heart") {
            strokePath("M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 0 0 0-7.78z")
        }
    }

    val heartFilled: ImageVector by lazy {
        buildIcon("heartFilled") {
            fillStrokePath("M20.84 4.61a5.5 5.5 0 0 0-7.78 0L12 5.67l-1.06-1.06a5.5 5.5 0 0 0-7.78 7.78l1.06 1.06L12 21.23l7.78-7.78 1.06-1.06a5.5 5.5 0 0 0 0-7.78z")
        }
    }

    val volume: ImageVector by lazy {
        buildIcon("volume") {
            fillStrokePath("M11 5 L6 9 L2 9 L2 15 L6 15 L11 19 Z")
            strokePath("M15.54 8.46a5 5 0 0 1 0 7.07")
            strokePath("M19.07 4.93a10 10 0 0 1 0 14.14")
        }
    }

    val volumeLow: ImageVector by lazy {
        buildIcon("volumeLow") {
            fillStrokePath("M11 5 L6 9 L2 9 L2 15 L6 15 L11 19 Z")
            strokePath("M15.54 8.46a5 5 0 0 1 0 7.07")
        }
    }

    val volumeMute: ImageVector by lazy {
        buildIcon("volumeMute") {
            fillStrokePath("M11 5 L6 9 L2 9 L2 15 L6 15 L11 19 Z")
            strokePath(lineD(23f, 9f, 17f, 15f))
            strokePath(lineD(17f, 9f, 23f, 15f))
        }
    }

    val library: ImageVector by lazy {
        buildIcon("library") {
            strokePath("M4 19.5A2.5 2.5 0 0 1 6.5 17H20")
            strokePath("M6.5 2H20v20H6.5A2.5 2.5 0 0 1 4 19.5v-15A2.5 2.5 0 0 1 6.5 2z")
            strokePath(lineD(9f, 7f, 16f, 7f))
            strokePath(lineD(9f, 11f, 15f, 11f))
        }
    }

    val folder: ImageVector by lazy {
        buildIcon("folder") {
            strokePath("M3 7a2 2 0 0 1 2-2h4.2l2 2H19a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z")
        }
    }

    val folderPlus: ImageVector by lazy {
        buildIcon("folderPlus") {
            strokePath("M3 7a2 2 0 0 1 2-2h4.2l2 2H19a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z")
            strokePath(lineD(12f, 11f, 12f, 16f))
            strokePath(lineD(9.5f, 13.5f, 14.5f, 13.5f))
        }
    }

    val search: ImageVector by lazy {
        buildIcon("search") {
            strokeCircle(11f, 11f, 7f)
            strokePath(lineD(21f, 21f, 16.65f, 16.65f))
        }
    }

    val plus: ImageVector by lazy {
        buildIcon("plus") {
            strokePath(lineD(12f, 5f, 12f, 19f))
            strokePath(lineD(5f, 12f, 19f, 12f))
        }
    }

    val minus: ImageVector by lazy {
        buildIcon("minus") { strokePath(lineD(5f, 12f, 19f, 12f)) }
    }

    val x: ImageVector by lazy {
        buildIcon("x") {
            strokePath(lineD(18f, 6f, 6f, 18f))
            strokePath(lineD(6f, 6f, 18f, 18f))
        }
    }

    val check: ImageVector by lazy {
        buildIcon("check") { strokePath(polylineD(20f, 6f, 9f, 17f, 4f, 12f)) }
    }

    val lyrics: ImageVector by lazy {
        buildIcon("lyrics") {
            strokePath(lineD(4f, 6f, 20f, 6f))
            strokePath(lineD(4f, 11f, 15f, 11f))
            strokePath(lineD(4f, 16f, 18f, 16f))
            strokePath(lineD(4f, 20f, 12f, 20f))
        }
    }

    val music: ImageVector by lazy {
        buildIcon("music") {
            strokePath("M9 18V5l11-2v13")
            strokeCircle(6f, 18f, 3f)
            strokeCircle(17f, 16f, 3f)
        }
    }

    val audioLines: ImageVector by lazy {
        buildIcon("audioLines") {
            strokePath(lineD(4f, 9f, 4f, 15f))
            strokePath(lineD(8f, 5f, 8f, 19f))
            strokePath(lineD(12f, 8f, 12f, 16f))
            strokePath(lineD(16f, 4f, 16f, 20f))
            strokePath(lineD(20f, 10f, 20f, 14f))
        }
    }

    val clock: ImageVector by lazy {
        buildIcon("clock") {
            strokeCircle(12f, 12f, 9f)
            strokePath(polylineD(12f, 7f, 12f, 12f, 15.5f, 14f))
        }
    }

    val trash: ImageVector by lazy {
        buildIcon("trash") {
            strokePath(polylineD(3f, 6f, 5f, 6f, 21f, 6f))
            strokePath("M19 6l-1 14a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2L5 6")
            strokePath("M10 11v6")
            strokePath("M14 11v6")
            strokePath("M9 6V4a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v2")
        }
    }

    val alert: ImageVector by lazy {
        buildIcon("alert") {
            strokeCircle(12f, 12f, 9f)
            strokePath(lineD(12f, 7.5f, 12f, 12.5f))
            fillPath(circleD(12.01f, 16.2f, 0.95f))
        }
    }

    val sparkle: ImageVector by lazy {
        buildIcon("sparkle") {
            strokePath("M12 3l1.9 5.3L19 10l-5.1 1.7L12 17l-1.9-5.3L5 10l5.1-1.7z")
            strokePath("M19 16l.8 2.2L22 19l-2.2.8L19 22l-.8-2.2L16 19l2.2-.8z")
        }
    }

    /** Sol: modo handsfree (tela sempre ativa). */
    val sun: ImageVector by lazy {
        buildIcon("sun") {
            strokeCircle(12f, 12f, 4f)
            strokePath(lineD(12f, 2.5f, 12f, 5f))
            strokePath(lineD(12f, 19f, 12f, 21.5f))
            strokePath(lineD(2.5f, 12f, 5f, 12f))
            strokePath(lineD(19f, 12f, 21.5f, 12f))
            strokePath(lineD(5.3f, 5.3f, 7.1f, 7.1f))
            strokePath(lineD(16.9f, 16.9f, 18.7f, 18.7f))
            strokePath(lineD(5.3f, 18.7f, 7.1f, 16.9f))
            strokePath(lineD(16.9f, 7.1f, 18.7f, 5.3f))
        }
    }

    val disc: ImageVector by lazy {
        buildIcon("disc") {
            strokeCircle(12f, 12f, 9f)
            strokeCircle(12f, 12f, 2.6f)
            strokePath("M12 3a9 9 0 0 1 9 9")
        }
    }

    val more: ImageVector by lazy {
        buildIcon("more") {
            fillPath(circleD(5f, 12f, 1.6f))
            fillPath(circleD(12f, 12f, 1.6f))
            fillPath(circleD(19f, 12f, 1.6f))
        }
    }

    val arrowRight: ImageVector by lazy {
        buildIcon("arrowRight") {
            strokePath(lineD(5f, 12f, 19f, 12f))
            strokePath(polylineD(12f, 5f, 19f, 12f, 12f, 19f))
        }
    }

    val arrowLeft: ImageVector by lazy {
        buildIcon("arrowLeft") {
            strokePath(lineD(19f, 12f, 5f, 12f))
            strokePath(polylineD(12f, 19f, 5f, 12f, 12f, 5f))
        }
    }

    val chevronUp: ImageVector by lazy {
        buildIcon("chevronUp") { strokePath(polylineD(18f, 15f, 12f, 9f, 6f, 15f)) }
    }

    val chevronDown: ImageVector by lazy {
        buildIcon("chevronDown") { strokePath(polylineD(6f, 9f, 12f, 15f, 18f, 9f)) }
    }

    val list: ImageVector by lazy {
        buildIcon("list") {
            strokePath(lineD(8f, 6f, 21f, 6f))
            strokePath(lineD(8f, 12f, 21f, 12f))
            strokePath(lineD(8f, 18f, 21f, 18f))
            fillPath(circleD(4f, 6f, 1f))
            fillPath(circleD(4f, 12f, 1f))
            fillPath(circleD(4f, 18f, 1f))
        }
    }

    val grid: ImageVector by lazy {
        buildIcon("grid") {
            strokePath(roundRectD(3f, 3f, 7.5f, 7.5f, 1.6f))
            strokePath(roundRectD(13.5f, 3f, 7.5f, 7.5f, 1.6f))
            strokePath(roundRectD(3f, 13.5f, 7.5f, 7.5f, 1.6f))
            strokePath(roundRectD(13.5f, 13.5f, 7.5f, 7.5f, 1.6f))
        }
    }

    val playlist: ImageVector by lazy {
        buildIcon("playlist") {
            strokePath(lineD(4f, 6f, 14f, 6f))
            strokePath(lineD(4f, 11f, 11f, 11f))
            strokePath(lineD(4f, 16f, 8f, 16f))
            strokePath("M15 18V7l5-1v10")
            strokeCircle(13f, 19f, 2f)
            strokeCircle(18f, 17f, 2f)
        }
    }

    val edit: ImageVector by lazy {
        buildIcon("edit") {
            strokePath("M12 20h9")
            strokePath("M16.5 3.5a2.12 2.12 0 0 1 3 3L7 19l-4 1 1-4z")
        }
    }

    val external: ImageVector by lazy {
        buildIcon("external") {
            strokePath("M18 13v6a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V8a2 2 0 0 1 2-2h6")
            strokePath(polylineD(15f, 3f, 21f, 3f, 21f, 9f))
            strokePath(lineD(10f, 14f, 21f, 3f))
        }
    }

    val copy: ImageVector by lazy {
        buildIcon("copy") {
            strokePath(roundRectD(9f, 9f, 12f, 12f, 2.2f))
            strokePath("M5 15H4a2 2 0 0 1-2-2V4a2 2 0 0 1 2-2h9a2 2 0 0 1 2 2v1")
        }
    }

    val link: ImageVector by lazy {
        buildIcon("link") {
            strokePath("M10 13a5 5 0 0 0 7.54.54l3-3a5 5 0 0 0-7.07-7.07l-1.72 1.71")
            strokePath("M14 11a5 5 0 0 0-7.54-.54l-3 3a5 5 0 0 0 7.07 7.07l1.71-1.71")
        }
    }

    val download: ImageVector by lazy {
        buildIcon("download") {
            strokePath("M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4")
            strokePath(polylineD(7f, 10f, 12f, 15f, 17f, 10f))
            strokePath(lineD(12f, 15f, 12f, 3f))
        }
    }

    val upload: ImageVector by lazy {
        buildIcon("upload") {
            strokePath("M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4")
            strokePath(polylineD(7f, 8f, 12f, 3f, 17f, 8f))
            strokePath(lineD(12f, 3f, 12f, 15f))
        }
    }

    val sort: ImageVector by lazy {
        buildIcon("sort") {
            fillPath("M3 18h6v-2H3v2zM3 6v2h18V6H3zm0 7h12v-2H3v2z")
        }
    }

    val grip: ImageVector by lazy {
        buildIcon("grip") {
            fillPath(circleD(9f, 6f, 1.5f))
            fillPath(circleD(15f, 6f, 1.5f))
            fillPath(circleD(9f, 12f, 1.5f))
            fillPath(circleD(15f, 12f, 1.5f))
            fillPath(circleD(9f, 18f, 1.5f))
            fillPath(circleD(15f, 18f, 1.5f))
        }
    }

    val maximize: ImageVector by lazy {
        buildIcon("maximize") {
            strokePath("M8 3H5a2 2 0 0 0-2 2v3")
            strokePath("M21 8V5a2 2 0 0 0-2-2h-3")
            strokePath("M3 16v3a2 2 0 0 0 2 2h3")
            strokePath("M16 21h3a2 2 0 0 0 2-2v-3")
        }
    }
}
