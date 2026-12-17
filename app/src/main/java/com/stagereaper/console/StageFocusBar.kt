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
import androidx.compose.runtime.SideEffect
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
@Suppress("UNUSED_PARAMETER")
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
    // V7.5: a linha redundante do Estúdio (banda | IN | OUT | CPU…) saiu para a pauta ganhar altura; as barras
    // completas (banda, IN/OUT, perfil) continuam no ⋮ do Estúdio → "Barras completas".
    SideEffect { StageRegistry.studioExpand = onExpand }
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
