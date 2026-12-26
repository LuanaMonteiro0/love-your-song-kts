package com.loveyoursong.app.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.loveyoursong.app.core.formatTime
import java.util.Locale

/** Diálogo único de ferramentas de áudio: velocidade, loop A–B, equalizador, ReplayGain e pular silêncio. */
@Composable
fun AudioToolsDialog(onDismiss: () -> Unit) {
    val controller = LocalAppController.current
    val state by controller.engine.state.collectAsStateWithLifecycle()
    val eqPreset by controller.eqPreset.collectAsStateWithLifecycle()
    val replayGain by controller.replayGainEnabled.collectAsStateWithLifecycle()
    val presets = remember(state.track?.key, state.isPlaying, eqPreset) {
        controller.attachEqualizer()
        controller.equalizerPresetNames()
    }
    val speeds = listOf(0.5f to "0,5×", 0.75f to "0,75×", 1f to "1×", 1.25f to "1,25×", 1.5f to "1,5×", 1.75f to "1,75×", 2f to "2×")

    AppDialog("Áudio e efeitos", onDismiss) {
        Column(Modifier.heightIn(max = 500.dp).verticalScroll(rememberScrollState())) {
            SectionLabel("Velocidade de reprodução")
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                speeds.forEach { (value, label) ->
                    FilterChip(
                        label = label,
                        selected = kotlin.math.abs(state.speed - value) < 0.01f,
                        onClick = { controller.engine.setPlaybackSpeed(value) },
                    )
                }
            }

            SectionLabel("Repetir trecho (A–B)")
            val loopText = when {
                state.loopStartMs == null -> "Nenhum trecho marcado. Toque em \"Marcar A\" no início do trecho."
                state.loopEndMs == null -> "Ponto A em ${formatTime(state.loopStartMs ?: 0L)}. Avance e marque o ponto B."
                else -> "Repetindo de ${formatTime(state.loopStartMs ?: 0L)} até ${formatTime(state.loopEndMs ?: 0L)}."
            }
            Text(loopText, color = C.Muted, fontSize = 12.5.sp, lineHeight = 18.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    label = when {
                        state.loopStartMs == null -> "Marcar A"
                        state.loopEndMs == null -> "Marcar B"
                        else -> "Desligar loop"
                    },
                    selected = state.loopStartMs != null,
                    onClick = { controller.toggleLoopPoint() },
                    icon = AppIcons.repeatOne,
                )
            }

            SectionLabel("Equalizador")
            if (presets.isEmpty()) {
                Text(
                    "Toque uma música para ativar o equalizador (o aparelho também precisa oferecer suporte).",
                    color = C.Muted,
                    fontSize = 12.5.sp,
                    lineHeight = 18.sp,
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    FilterChip("Desligado", eqPreset < 0, { controller.setEqPreset(-1) })
                    presets.forEachIndexed { index, name ->
                        FilterChip(name, eqPreset == index, { controller.setEqPreset(index) })
                    }
                }
            }

            SectionLabel("Normalização de volume")
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    label = if (replayGain) "ReplayGain ativo" else "ReplayGain desligado",
                    selected = replayGain,
                    onClick = { controller.toggleReplayGain() },
                    icon = AppIcons.volume,
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Usa a etiqueta ReplayGain do arquivo (quando existir) para igualar o volume entre músicas, sem aumentar acima do original.",
                color = C.Muted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )

            SectionLabel("Pular silêncio")
            FilterChip(
                label = if (state.skipSilence) "Pular silêncio ativo" else "Pular silêncio desligado",
                selected = state.skipSilence,
                onClick = { controller.engine.setSkipSilence(!state.skipSilence) },
                icon = AppIcons.audioLines,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Avança automaticamente trechos em silêncio durante a reprodução (depende do formato).",
                color = C.Muted,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Spacer(Modifier.height(12.dp))
    Text(text, color = C.TextSoft, fontSize = 12.5.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.4.sp)
    Spacer(Modifier.height(7.dp))
}
