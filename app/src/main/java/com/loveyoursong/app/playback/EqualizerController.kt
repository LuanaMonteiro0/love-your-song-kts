package com.loveyoursong.app.playback

import android.media.audiofx.Equalizer

/**
 * Equalizador do sistema (android.media.audiofx.Equalizer) preso à sessão de áudio do ExoPlayer.
 * Usa os presets embutidos do aparelho; se o aparelho/sessão não suportar, falha em silêncio.
 */
class EqualizerController {

    private var equalizer: Equalizer? = null
    private var sessionId: Int = 0
    private var appliedPreset: Int = -1

    fun isAttached(): Boolean = equalizer != null

    /** Garante o equalizador criado para a sessão e tenta aplicar o preset desejado. */
    fun ensureAttached(sessionId: Int, preset: Int = appliedPreset): Boolean {
        if (sessionId <= 0) return false
        if (equalizer == null || this.sessionId != sessionId) {
            release()
            val created = runCatching { Equalizer(0, sessionId) }.getOrNull() ?: return false
            equalizer = created
            this.sessionId = sessionId
            appliedPreset = Int.MIN_VALUE
        }
        if (preset != appliedPreset) applyPreset(preset)
        return equalizer != null
    }

    fun presetNames(): List<String> {
        val eq = equalizer ?: return emptyList()
        return runCatching {
            val count = eq.numberOfPresets.toInt()
            (0 until count).map { index -> eq.getPresetName(index.toShort()) }
        }.getOrDefault(emptyList())
    }

    /** Aplica um preset pelo índice; -1 desliga o efeito. */
    fun applyPreset(preset: Int): Boolean {
        val eq = equalizer ?: return false
        return runCatching {
            val count = eq.numberOfPresets.toInt()
            if (preset < 0 || preset >= count) {
                eq.enabled = false
                appliedPreset = -1
            } else {
                eq.usePreset(preset.toShort())
                eq.enabled = true
                appliedPreset = preset
            }
            true
        }.getOrDefault(false)
    }

    fun release() {
        runCatching { equalizer?.release() }
        equalizer = null
        sessionId = 0
        appliedPreset = -1
    }
}
