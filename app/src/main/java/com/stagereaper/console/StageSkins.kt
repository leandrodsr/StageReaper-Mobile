package com.stagereaper.console

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ============================================================================
// ETAPA 5.2: SISTEMA DE SKINS (cores, gradiente de fundo, bordas e cantos)
// Só troca cores e raio de canto — nenhum tamanho ou espaçamento muda, então
// nenhum layout aprovado nas etapas anteriores pode quebrar.
// ============================================================================

internal enum class StageSkinId(val label: String, val tagline: String) {
    STUDIO("Studio Padrão", "Escuro moderno • ciano + verde esmeralda"),
    HEAVY_METAL("Heavy Metal", "Obsidiana • carmesim • aço escovado"),
    HARD_ROCK("Hard Rock Vintage", "Carvão quente • dourado de amplificador valvulado")
}

internal enum class StageButtonStyle(val label: String, val tagline: String) {
    ROUNDED("Arredondado Moderno", "Cantos suaves"),
    ANGULAR("Console Angular", "Cantos retos de mesa de som")
}

internal data class StagePalette(
    val bgDark: Color,
    val bgGradientTop: Color,
    val bgGradientBottom: Color,
    val cardDark: Color,
    val cardElevated: Color,
    val accentCyan: Color,
    val accentGreen: Color,
    val accentAmber: Color,
    val accentRed: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val borderSubtle: Color,
    /** Cores dos LEDs de VU (baixo / médio / pico) — "brilho quente" no Hard Rock. */
    val vuLow: Color,
    val vuMid: Color,
    val vuHigh: Color,
    /** Raio máximo de canto imposto pela skin (null = livre). */
    val cornerCap: Dp?
)

private val StudioPalette = StagePalette(
    // V7.5: fundo de console profundo (#0B0F14) para leitura sob luz de palco
    bgDark = Color(0xFF0B0F14),
    bgGradientTop = Color(0xFF0B1216),
    bgGradientBottom = Color(0xFF080C0F),
    cardDark = Color(0xFF121A1F),
    cardElevated = Color(0xFF18232A),
    accentCyan = Color(0xFF00E5FF),
    accentGreen = Color(0xFF1DB954),
    accentAmber = Color(0xFFFFB300),
    accentRed = Color(0xFFFF453A),
    textPrimary = Color(0xFFF2F6F8),
    textSecondary = Color(0xFF8FA3B0),
    borderSubtle = Color(0xFF23323C),
    vuLow = Color(0xFF1DB954),
    vuMid = Color(0xFFFFB300),
    vuHigh = Color(0xFFFF453A),
    cornerCap = null
)

private val HeavyMetalPalette = StagePalette(
    bgDark = Color(0xFF060708),
    bgGradientTop = Color(0xFF0C0D10),
    bgGradientBottom = Color(0xFF040405),
    cardDark = Color(0xFF111215),
    cardElevated = Color(0xFF1A1C20),
    accentCyan = Color(0xFFE5283F),
    accentGreen = Color(0xFF5FC36A),
    accentAmber = Color(0xFFFF8A2A),
    accentRed = Color(0xFFFF2D2D),
    textPrimary = Color(0xFFEDEFF2),
    textSecondary = Color(0xFF9AA1A9),
    borderSubtle = Color(0xFF4A5058),
    vuLow = Color(0xFF5FC36A),
    vuMid = Color(0xFFFF8A2A),
    vuHigh = Color(0xFFFF2D2D),
    cornerCap = 8.dp
)

private val HardRockPalette = StagePalette(
    bgDark = Color(0xFF14100C),
    bgGradientTop = Color(0xFF1C150F),
    bgGradientBottom = Color(0xFF0E0B08),
    cardDark = Color(0xFF1E1813),
    cardElevated = Color(0xFF2A211A),
    accentCyan = Color(0xFFFFC14D),
    accentGreen = Color(0xFF9CCC65),
    accentAmber = Color(0xFFFF9F1C),
    accentRed = Color(0xFFE5533D),
    textPrimary = Color(0xFFF6EBDC),
    textSecondary = Color(0xFFB9A58D),
    borderSubtle = Color(0xFF4A3B2C),
    vuLow = Color(0xFFFFCF6B),
    vuMid = Color(0xFFFF9F1C),
    vuHigh = Color(0xFFFF5A2E),
    cornerCap = null
)

internal object StageSkinState {
    private const val PREFS = "stage_skin_prefs"
    private const val KEY_SKIN = "skin"
    private const val KEY_BUTTON_STYLE = "button_style"

    var skin by mutableStateOf(StageSkinId.STUDIO)
        private set
    var buttonStyle by mutableStateOf(StageButtonStyle.ROUNDED)
        private set

    val palette: StagePalette
        get() = when (skin) {
            StageSkinId.STUDIO -> StudioPalette
            StageSkinId.HEAVY_METAL -> HeavyMetalPalette
            StageSkinId.HARD_ROCK -> HardRockPalette
        }

    fun paletteOf(id: StageSkinId): StagePalette = when (id) {
        StageSkinId.STUDIO -> StudioPalette
        StageSkinId.HEAVY_METAL -> HeavyMetalPalette
        StageSkinId.HARD_ROCK -> HardRockPalette
    }

    fun load(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        skin = runCatching { StageSkinId.valueOf(prefs.getString(KEY_SKIN, null) ?: "") }
            .getOrDefault(StageSkinId.STUDIO)
        buttonStyle = runCatching { StageButtonStyle.valueOf(prefs.getString(KEY_BUTTON_STYLE, null) ?: "") }
            .getOrDefault(StageButtonStyle.ROUNDED)
    }

    fun applySkin(context: Context, id: StageSkinId) {
        skin = id
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_SKIN, id.name).apply()
    }

    fun applyButtonStyle(context: Context, style: StageButtonStyle) {
        buttonStyle = style
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_BUTTON_STYLE, style.name).apply()
    }

    /** Raio de canto final: Console Angular = 3 dp; Heavy Metal limita a 8 dp; senão o valor original. */
    fun corner(base: Dp): Dp {
        val styled = if (buttonStyle == StageButtonStyle.ANGULAR) minOf(base, 3.dp) else base
        val cap = palette.cornerCap ?: return styled
        return minOf(styled, cap)
    }
}

/** Formato de canto que respeita a skin e o estilo de botão (mesmo tamanho, só muda o raio). */
internal fun stageShape(base: Dp): Shape = RoundedCornerShape(StageSkinState.corner(base))

/** Esquema Material lido do estado da skin (recompõe ao trocar). */
internal fun stageColorScheme() = darkColorScheme(
    primary = AccentCyan,
    secondary = AccentGreen,
    background = BgDark,
    surface = CardDark,
    onPrimary = Color.Black,
    onSecondary = Color.Black,
    onBackground = TextPrimary,
    onSurface = TextPrimary
)

/** Gradiente sutil do fundo das abas. */
internal fun stageBackgroundBrush(): Brush {
    val p = StageSkinState.palette
    return Brush.verticalGradient(listOf(p.bgGradientTop, p.bgDark, p.bgGradientBottom))
}

/** Ícone discreto de paleta para o cabeçalho. */
@Composable
internal fun SkinPaletteButton(onClick: () -> Unit, buttonSize: Dp = 34.dp) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = CardElevated,
        border = BorderStroke(1.dp, BorderSubtle),
        interactionSource = interaction,
        modifier = Modifier.pressScale(interaction, 0.9f)
    ) {
        Box(modifier = Modifier.size(buttonSize), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = Icons.Default.Palette,
                contentDescription = "Personalização Visual",
                tint = AccentCyan,
                modifier = Modifier.size(buttonSize * 0.52f)
            )
        }
    }
}

/** Modal de Personalização Visual: 3 skins + estilo de botão (salvos no aparelho). */
@Composable
internal fun StageSkinDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = CardDark,
        shape = stageShape(18.dp),
        title = {
            Text("Personalização Visual", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("SKIN", color = TextSecondary, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp)
                StageSkinId.entries.forEach { id ->
                    SkinOptionCard(
                        id = id,
                        selected = StageSkinState.skin == id,
                        onClick = { StageSkinState.applySkin(context, id) }
                    )
                }
                Text(
                    "ESTILO DE BOTÃO",
                    color = TextSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp,
                    modifier = Modifier.padding(top = 4.dp)
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StageButtonStyle.entries.forEach { style ->
                        val selected = StageSkinState.buttonStyle == style
                        val stroke by animateColorAsState(
                            targetValue = if (selected) AccentCyan else BorderSubtle,
                            animationSpec = tween(200),
                            label = "btn_style_border"
                        )
                        val interaction = remember { MutableInteractionSource() }
                        Surface(
                            onClick = { StageSkinState.applyButtonStyle(context, style) },
                            shape = RoundedCornerShape(if (style == StageButtonStyle.ANGULAR) 3.dp else 12.dp),
                            color = if (selected) AccentCyan.copy(alpha = 0.16f) else CardElevated,
                            border = BorderStroke(1.dp, stroke),
                            interactionSource = interaction,
                            modifier = Modifier
                                .weight(1f)
                                .pressScale(interaction, 0.95f)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = style.label,
                                    color = if (selected) AccentCyan else TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                                Text(style.tagline, color = TextSecondary, fontSize = 10.sp, maxLines = 1)
                            }
                        }
                    }
                }
                Text(
                    "Só cores, fundo, bordas e cantos mudam — tamanhos e posições ficam iguais.",
                    color = TextSecondary,
                    fontSize = 10.sp
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Concluir", color = AccentCyan, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
private fun SkinOptionCard(id: StageSkinId, selected: Boolean, onClick: () -> Unit) {
    val p = StageSkinState.paletteOf(id)
    val interaction = remember { MutableInteractionSource() }
    val scale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.97f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 500f),
        label = "skin_card_scale"
    )
    val stroke by animateColorAsState(
        targetValue = if (selected) p.accentCyan else p.borderSubtle,
        animationSpec = tween(220),
        label = "skin_card_border"
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(p.cornerCap ?: 14.dp),
        color = Color.Transparent,
        border = BorderStroke(if (selected) 2.dp else 1.dp, stroke),
        interactionSource = interaction,
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction, 0.97f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
    ) {
        Row(
            modifier = Modifier
                .background(Brush.horizontalGradient(listOf(p.cardElevated, p.bgDark)))
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Amostra de cores da skin
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf(p.accentCyan, p.accentGreen, p.accentAmber, p.vuHigh).forEach { c ->
                    Box(
                        modifier = Modifier
                            .size(width = 8.dp, height = 28.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(c)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(id.label, color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                Text(id.tagline, color = p.textSecondary, fontSize = 11.sp, maxLines = 2)
            }
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(CircleShape)
                    .border(2.dp, if (selected) p.accentCyan else p.borderSubtle, CircleShape)
                    .padding(4.dp)
            ) {
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(p.accentCyan)
                    )
                }
            }
        }
    }
}
