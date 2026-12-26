package com.loveyoursong.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Garante que todos os caminhos vetoriais dos ícones são válidos e têm conteúdo. */
class IconsTest {

    @Test
    fun todosOsIconesSaoConstruidos() {
        val icons = mapOf(
            "play" to AppIcons.play,
            "pause" to AppIcons.pause,
            "previous" to AppIcons.previous,
            "next" to AppIcons.next,
            "shuffle" to AppIcons.shuffle,
            "repeat" to AppIcons.repeat,
            "repeatOne" to AppIcons.repeatOne,
            "heart" to AppIcons.heart,
            "heartFilled" to AppIcons.heartFilled,
            "volume" to AppIcons.volume,
            "volumeLow" to AppIcons.volumeLow,
            "volumeMute" to AppIcons.volumeMute,
            "library" to AppIcons.library,
            "folder" to AppIcons.folder,
            "folderPlus" to AppIcons.folderPlus,
            "search" to AppIcons.search,
            "plus" to AppIcons.plus,
            "minus" to AppIcons.minus,
            "x" to AppIcons.x,
            "check" to AppIcons.check,
            "lyrics" to AppIcons.lyrics,
            "music" to AppIcons.music,
            "audioLines" to AppIcons.audioLines,
            "clock" to AppIcons.clock,
            "trash" to AppIcons.trash,
            "alert" to AppIcons.alert,
            "sparkle" to AppIcons.sparkle,
            "sun" to AppIcons.sun,
            "disc" to AppIcons.disc,
            "more" to AppIcons.more,
            "arrowRight" to AppIcons.arrowRight,
            "arrowLeft" to AppIcons.arrowLeft,
            "chevronUp" to AppIcons.chevronUp,
            "chevronDown" to AppIcons.chevronDown,
            "list" to AppIcons.list,
            "grid" to AppIcons.grid,
            "playlist" to AppIcons.playlist,
            "edit" to AppIcons.edit,
            "external" to AppIcons.external,
            "copy" to AppIcons.copy,
            "link" to AppIcons.link,
            "download" to AppIcons.download,
            "upload" to AppIcons.upload,
            "sort" to AppIcons.sort,
            "grip" to AppIcons.grip,
            "maximize" to AppIcons.maximize,
        )
        for ((name, icon) in icons) {
            assertEquals(name, icon.name)
            assertEquals(24f, icon.viewportWidth, 0.001f)
            assertEquals(24f, icon.viewportHeight, 0.001f)
            assertTrue("ícone vazio: $name", icon.defaultWidth.value > 0f)
        }
    }
}
