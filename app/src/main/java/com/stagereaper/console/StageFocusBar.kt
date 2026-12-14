package com.stagereaper.console

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * v7.3 — Modo foco do Estúdio: as 3 barras globais (banda, IN/OUT/Tela, RAM/CPU) viram UMA linha fina de 40 dp,
 * em pé e deitado, para a partitura e a TAB caberem inteiras. Mantém o essencial de palco (IN/OUT com o estado real
 * do motor e o HUD, se ligado) e um botão para abrir as barras completas. Só lê estados já existentes: nada do motor.
 */
@Composable
internal fun StageFocusBar(
    bandName: String,
    bandTag: String,
    inputEnabled: Boolean,
    isInStreamActive: Boolean,
    outputEnabled: Boolean,
    isOutStreamActive: Boolean,
    onOpenBands: () -> Unit,
    onToggleInput: () -> Unit,
    onToggleOutput: () -> Unit,
    onOpenProfile: () -> Unit,
    onExpand: () -> Unit
) {
    val hudOn by HardwareTelemetryMonitor.enabled.collectAsState()
    val hudFloating by HudPlacement.floating.collectAsState()
    val sample by HardwareTelemetryMonitor.sample.collectAsState()
    Row(
        modifier = Modifier.fillMaxWidth().height(StageLayout.FOCUS_BAR_DP.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // v7.5: o nome da banda mede primeiro (até 168 dp) e só o HUD encolhe — "Piet…" no S25 acabou
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.widthIn(max = 168.dp).clip(stageShape(8.dp)).stagePress(onClick = onOpenBands).padding(end = 4.dp)
        ) {
            Box(
                Modifier.size(26.dp).clip(stageShape(7.dp)).background(CardElevated).border(1.dp, AccentGreen, stageShape(7.dp)),
                contentAlignment = Alignment.Center
            ) { Text(bandTag, color = AccentGreen, fontWeight = FontWeight.ExtraBold, fontSize = 10.sp, maxLines = 1) }
            Spacer(Modifier.width(6.dp))
            Text(bandName, color = TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
        FocusIoChip("IN", inputEnabled, isInStreamActive, AccentCyan, onToggleInput)
        FocusIoChip("OUT", outputEnabled, isOutStreamActive, AccentGreen, onToggleOutput)
        val s = sample
        if (hudOn && !hudFloating && s != null) {
            BoxWithConstraints(Modifier.weight(1f, fill = false)) {
                Text(if (maxWidth < 190.dp) HardwareTelemetryMonitor.tinyLine(s) else HardwareTelemetryMonitor.compactLine(s),
                    color = LedAmber, fontSize = 10.sp, fontFamily = FontFamily.Monospace, maxLines = 1, softWrap = false,
                    overflow = TextOverflow.Ellipsis)
            }
        } else {
            Spacer(Modifier.weight(1f))
        }
        Icon(
            Icons.Default.Person, contentDescription = "Perfil", tint = AccentCyan,
            modifier = Modifier.size(36.dp).clip(CircleShape).stagePress(onClick = onOpenProfile).padding(7.dp)
        )
        Icon(
            Icons.Default.KeyboardArrowDown, contentDescription = "Mostrar as barras completas", tint = TextSecondary,
            modifier = Modifier.size(36.dp).clip(CircleShape).stagePress(onClick = onExpand).padding(6.dp)
        )
    }
}

@Composable
private fun FocusIoChip(label: String, enabled: Boolean, active: Boolean, accent: Color, onClick: () -> Unit) {
    val color = when {
        !enabled -> TextSecondary
        active -> accent
        else -> LedAmber
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.height(30.dp).clip(stageShape(8.dp))
            .border(1.dp, color.copy(alpha = if (enabled) 0.8f else 0.35f), stageShape(8.dp))
            .stagePress(onClick = onClick).padding(horizontal = 7.dp)
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(if (enabled && active) color else color.copy(alpha = 0.35f)))
        Spacer(Modifier.width(4.dp))
        Text(label, color = color, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** v7.3 — faixa fina para voltar ao modo foco quando as barras completas estão abertas no Estúdio. */
@Composable
internal fun StageFocusCollapse(onCollapse: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(28.dp).stagePress(onClick = onCollapse),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(Icons.Default.KeyboardArrowUp, contentDescription = null, tint = TextSecondary, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(4.dp))
        Text("Modo foco na partitura", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}
