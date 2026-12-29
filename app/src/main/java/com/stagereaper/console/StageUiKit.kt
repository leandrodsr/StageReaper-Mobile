package com.stagereaper.console

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * v7.2.3 — kit de botões do app (layout universal): ações principais ≥ 56 dp com trava contra toque duplo,
 * ações destrutivas com contorno vermelho + confirmação, botões de submenu com seta que gira 180° e resumo do valor,
 * animações curtas (120–180 ms) só na UI, desligadas quando o sistema pede menos animação.
 * Nada aqui lê o motor de áudio.
 */
object StageUi {
    const val MAIN_ACTION_MIN_DP = 56
    const val TOUCH_MIN_DP = 48
    const val ANIM_FAST_MS = 120
    const val ANIM_MS = 160
    /** Janela da trava contra toque duplo nas ações principais. */
    const val DOUBLE_TAP_LOCK_MS = 700L

    /** Kotlin puro (testado): a ação pode disparar de novo? */
    fun tapAllowed(lastTapMs: Long, nowMs: Long, busy: Boolean): Boolean =
        !busy && (lastTapMs <= 0L || nowMs - lastTapMs >= DOUBLE_TAP_LOCK_MS)

    /** v7.3: toque nos botões principais (escala 0,96 em 100 ms), pílula das chaves segmentadas (150 ms). */
    const val PRESS_MS = 100
    const val PRESS_SCALE = 0.96f
    const val SEGMENT_MS = 150

    /** v7.3: duração exata pedida, ou 0 com "remover animações" do Android (escala 0). */
    fun motionMs(baseMs: Int, systemScale: Float): Int = if (systemScale <= 0f) 0 else baseMs

    /** Duração efetiva da animação: 0 quando o sistema desligou/escalou as animações para 0. */
    fun animMs(baseMs: Int, systemScale: Float): Int = if (systemScale <= 0f) 0 else baseMs.coerceIn(ANIM_FAST_MS, 180)
}

@Composable
fun rememberAnimScale(): Float {
    val context = LocalContext.current
    return remember {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
    }
}

/** Ação principal: altura ≥ 56 dp, estado ativo claro, trava contra toque duplo e indicador enquanto processa. */
@Composable
fun StagePrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
    enabled: Boolean = true,
    active: Boolean = false,
    color: Color = AccentGreen
) {
    var lastTap by remember { mutableLongStateOf(0L) }
    Button(
        onClick = {
            val now = android.os.SystemClock.uptimeMillis()
            if (StageUi.tapAllowed(lastTap, now, busy)) {
                lastTap = now
                onClick()
            }
        },
        enabled = enabled,
        modifier = modifier.defaultMinSize(minHeight = StageUi.MAIN_ACTION_MIN_DP.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (active) color else color.copy(alpha = 0.9f),
            contentColor = Color.Black,
            disabledContainerColor = BorderSubtle,
            disabledContentColor = TextSecondary
        ),
        border = if (active) BorderStroke(2.dp, Color.White.copy(alpha = 0.9f)) else null,
        shape = stageShape(12.dp)
    ) {
        if (busy) {
            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = Color.Black)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Ação destrutiva: contorno vermelho, sempre com confirmação. */
@Composable
fun StageDangerButton(
    text: String,
    confirmTitle: String,
    confirmText: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    confirmLabel: String = "Apagar"
) {
    var ask by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = { if (!ShowMode.blocks("apagar isto")) ask = true },
        modifier = modifier.defaultMinSize(minHeight = StageUi.TOUCH_MIN_DP.dp),
        border = BorderStroke(1.5.dp, LedRed),
        shape = stageShape(10.dp)
    ) {
        Text(text, color = LedRed, fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    if (ask) {
        AlertDialog(
            onDismissRequest = { ask = false },
            title = { Text(confirmTitle, color = TextPrimary) },
            text = { Text(confirmText, color = TextSecondary, fontSize = 13.sp) },
            confirmButton = { TextButton(onClick = { ask = false; onConfirm() }) { Text(confirmLabel, color = LedRed) } },
            dismissButton = { TextButton(onClick = { ask = false }) { Text("Cancelar", color = TextSecondary) } },
            containerColor = CardDark
        )
    }
}

/** Botão que abre submenu/gaveta: seta que gira 180°, borda destacada aberto e o valor atual no próprio botão. */
@Composable
fun StageDisclosure(
    label: String,
    summary: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    accent: Color = AccentCyan,
    content: @Composable () -> Unit
) {
    val scale = rememberAnimScale()
    val ms = StageUi.animMs(StageUi.ANIM_MS, scale)
    val angle by animateFloatAsState(if (expanded) 180f else 0f, if (ms == 0) snap() else tween(ms), label = "seta")
    Column(
        modifier
            .fillMaxWidth()
            .clip(stageShape(12.dp))
            .border(if (expanded) 2.dp else 1.dp, if (expanded) accent else BorderSubtle, stageShape(12.dp))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = StageUi.TOUCH_MIN_DP.dp)
                .clickable(onClick = onToggle).padding(horizontal = 10.dp)
        ) {
            Text(label, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Spacer(Modifier.width(8.dp))
            Text(summary, color = if (expanded) accent else TextSecondary, fontSize = 12.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = if (expanded) "Fechar $label" else "Abrir $label",
                tint = if (expanded) accent else TextSecondary, modifier = Modifier.size(22.dp).rotate(angle))
        }
        AnimatedVisibility(
            visible = expanded,
            enter = if (ms == 0) fadeIn(snap()) else expandVertically(tween(ms)) + fadeIn(tween(ms)),
            exit = if (ms == 0) fadeOut(snap()) else shrinkVertically(tween(StageUi.animMs(StageUi.ANIM_FAST_MS, scale))) +
                fadeOut(tween(StageUi.animMs(StageUi.ANIM_FAST_MS, scale)))
        ) {
            Column(Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                content()
            }
        }
    }
}
