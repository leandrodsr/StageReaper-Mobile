package com.stagereaper.console

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** v7.8c-ui — textos, medidas e contas do visor do Vídeo no estilo da câmera do S25 (Kotlin puro, conferido na JVM). */
internal object VideoHudSpec {
    /** Cadeado, olho, galeria, inverter e "::": nunca menores que isto. */
    const val TOUCH_DP = 48
    const val VU_STRIP_DP = 22
    const val ZOOM_CELL_DP = 40
    const val ZOOM_PAD_DP = 4
    /** Fundo do zoom: fosco e discreto; a sombra do texto garante a leitura ao sol. */
    const val ZOOM_ALPHA = 0.52f
    /** Em pé o deck fica sobre a base da imagem: quase opaco, mas ainda se vê o enquadramento embaixo dele. */
    const val DECK_ALPHA = 0.84f
    const val LEVEL_OK_DEG = 1f

    /** "1080p•60p•HEVC" → "1080p•60•HEVC"; gravando fica "1080p•60", para o relógio caber em pé. */
    fun format(label: String, recording: Boolean): String {
        val clean = label.replace(Regex("•(\\d+)p•"), "•$1•")
        return if (recording) clean.substringBeforeLast("•") else clean
    }

    fun db(value: Float): String = if (!value.isFinite() || value <= -90f) "-∞ dB" else "${value.roundToInt()} dB"

    fun fileSize(mb: Int): String = if (mb < 1000) "~$mb MB" else String.format(Locale.forLanguageTag("pt-BR"), "~%.1f GB", mb / 1000f)

    /** ".6", "1", "1.5"; o escolhido leva "×" e mostra o zoom real (pinça entre duas lentes). */
    fun zoomLabel(stop: Float, ratio: Float, selected: Boolean): String {
        val v = if (selected) ratio else stop
        val tenths = (v * 10).roundToInt()
        val text = if (tenths % 10 == 0) "${tenths / 10}" else String.format(Locale.US, "%.1f", tenths / 10f).removePrefix("0")
        return if (selected) "$text×" else text
    }

    /** Lente da pílula: a última parada que o zoom já alcançou. */
    fun zoomIndex(stops: List<Float>, ratio: Float): Int = stops.indexOfLast { it <= ratio + 0.05f }.coerceAtLeast(0)

    fun zoomWidthDp(stops: Int): Int = stops * ZOOM_CELL_DP + 2 * ZOOM_PAD_DP

    fun isLevel(rollDeg: Float): Boolean = abs(rollDeg) <= LEVEL_OK_DEG

    /** Espaço livre de cada lado do REC no deck em pé, entre a galeria/inverter e o cadeado/olho. */
    fun deckGapDp(widthDp: Float, recDp: Float): Float = (widthDp - 2 * DECK_PAD_DP - RecButtonSpec.outerDp(recDp) - 4 * TOUCH_DP) / 2f
    const val DECK_PAD_DP = 18
}

/** Nome do item Timer na gaveta: o que está armado ou só "Timer". */
internal object VideoTimerText {
    fun label(countdownSec: Int, autoStopMin: Int): String =
        listOfNotNull("${countdownSec}s".takeIf { countdownSec > 0 }, "${autoStopMin}m".takeIf { autoStopMin > 0 }).joinToString("/").ifEmpty { "Timer" }
}

private val HudShadow = Shadow(Color.Black.copy(alpha = 0.85f), Offset(0f, 1f), 4f)

/** Ícone solto, sem caixa: 48 dp de toque. */
@Composable
internal fun VideoPlainButton(icon: ImageVector, description: String, modifier: Modifier = Modifier, tint: Color = Color.White, enabled: Boolean = true, onClick: () -> Unit) {
    Box(modifier.size(VideoHudSpec.TOUCH_DP.dp).clip(CircleShape).stagePress(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/** Os 4 pontos "::" da câmera nativa; ciano com a gaveta aberta. */
@Composable
internal fun VideoDotsButton(open: Boolean, onClick: () -> Unit) {
    val color by animateColorAsState(if (open) RecPalette.cyan else Color.White, tween(160), label = "pontos")
    val turn by animateFloatAsState(if (open) 45f else 0f, tween(200), label = "pontos_giro")
    Box(Modifier.size(width = 44.dp, height = VideoHudSpec.TOUCH_DP.dp).clip(CircleShape).stagePress(onClick = onClick)
        .semantics { contentDescription = if (open) "Fechar as opções" else "Mais opções do vídeo" }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(18.dp)) {
            val d = 4.dp.toPx()
            rotate(turn) {
                for (x in listOf(-1, 1)) for (y in listOf(-1, 1)) drawCircle(color, 2.2.dp.toPx(), Offset(center.x + x * d, center.y + y * d))
            }
        }
    }
}

/** Texto do topo (formato), sem caixa; aberto fica ciano. */
@Composable
internal fun VideoTopText(text: String, open: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Box(Modifier.height(VideoHudSpec.TOUCH_DP.dp).clip(RoundedCornerShape(8.dp)).stagePress(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(text, color = if (open) RecPalette.cyan else Color.White, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, softWrap = false, style = TextStyle(shadow = HudShadow))
    }
}

/** "• 00:00" solto; gravando, a pílula vermelha "• 00:06 • ~11 MB" com o ponto pulsando. */
@Composable
internal fun VideoClock(text: String, recording: Boolean, pulse: Float) {
    val fill by animateColorAsState(if (recording) RecPalette.REC else Color.Transparent, tween(220), label = "relogio_video")
    Row(Modifier.height(26.dp).clip(CircleShape).background(fill).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(6.dp).graphicsLayer { alpha = if (recording) pulse else 0.7f }.clip(CircleShape).background(Color.White))
        Text(text, color = Color.White, fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
            style = TabularNums)
    }
}

/** Tira única na borda de cima da imagem: VU, dB e o nome da música (some suave no fim, sem reticências). */
@Composable
internal fun VideoVuStrip(norm: Float, db: Float, clipping: Boolean, note: String?, warning: Boolean, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().height(VideoHudSpec.VU_STRIP_DP.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        HudSmall(if (clipping) "CLIP" else "VU", if (clipping) RecPalette.REC else Color.White.copy(alpha = 0.75f))
        VideoVuBar(norm, Modifier.width(84.dp).height(5.dp))
        HudSmall(VideoHudSpec.db(db), if (clipping) RecPalette.REC else Color.White, Modifier.width(42.dp))
        if (note != null) FadingText(note, if (warning) RecPalette.amber else Color.White, Modifier.weight(1f))
    }
}

@Composable
private fun HudSmall(text: String, color: Color, modifier: Modifier = Modifier) {
    Text(text, color = color, fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false,
        style = TabularNums, modifier = modifier)
}

@Composable
private fun FadingText(text: String, color: Color, modifier: Modifier) {
    var cut by remember(text) { mutableStateOf(false) }
    Text(text, color = color, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1, softWrap = false, onTextLayout = { cut = it.didOverflowWidth },
        modifier = modifier.graphicsLayer { if (cut) compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
            drawContent()
            if (cut) drawRect(Brush.horizontalGradient(listOf(Color.Black, Color.Transparent), size.width - 20.dp.toPx(), size.width), blendMode = BlendMode.DstIn)
        })
}

@Composable
private fun VideoVuBar(norm: Float, modifier: Modifier) {
    val level by animateFloatAsState(norm, tween(80), label = "vu_video")
    Canvas(modifier) {
        val n = 24
        val gap = 1.dp.toPx()
        val w = ((size.width - gap * (n - 1)) / n).coerceAtLeast(1f)
        val lit = (level * n).roundToInt()
        for (i in 0 until n) {
            val pos = (i + 1f) / n
            val base = if (pos > 0.95f) RecPalette.REC else if (pos > 0.80f) RecPalette.amber else RecPalette.green
            drawRect(if (i < lit) base else Color.White.copy(alpha = 0.28f), Offset(i * (w + gap), 0f), Size(w, size.height))
        }
    }
}

/** Zoom fosco: o círculo escuro desliza até a lente escolhida. */
@Composable
internal fun VideoZoomPill(stops: List<Float>, ratio: Float, onSelect: (Float) -> Unit) {
    if (stops.isEmpty()) return
    val at = VideoHudSpec.zoomIndex(stops, ratio)
    val cell = VideoHudSpec.ZOOM_CELL_DP.dp
    val x by animateDpAsState(cell * at, spring(dampingRatio = 0.75f, stiffness = 420f), label = "zoom_desliza")
    Box(Modifier.clip(CircleShape).background(Color.Black.copy(alpha = VideoHudSpec.ZOOM_ALPHA)).padding(horizontal = VideoHudSpec.ZOOM_PAD_DP.dp)) {
        Box(Modifier.offset(x = x).size(cell).padding(3.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.62f)))
        Row {
            stops.forEachIndexed { i, stop ->
                ZoomStop(VideoHudSpec.zoomLabel(stop, ratio, i == at), i == at) { onSelect(stop) }
            }
        }
    }
}

@Composable
private fun ZoomStop(label: String, on: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(VideoHudSpec.ZOOM_CELL_DP.dp).clip(CircleShape).stagePress(onClick = onClick), contentAlignment = Alignment.Center) {
        Text(label, color = Color.White, fontSize = if (on) 12.sp else 11.sp, lineHeight = 15.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1, softWrap = false, style = ZoomText)
    }
}

private val ZoomText = TextStyle(shadow = HudShadow, fontFeatureSettings = "tnum")

/** Miniatura redonda da última gravação; sem nenhuma, só o ícone discreto. */
@Composable
internal fun VideoThumbButton(thumb: ImageBitmap?, count: Int, onClick: () -> Unit) {
    val edge = if (thumb != null) Modifier.border(1.5.dp, Color.White.copy(alpha = 0.85f), CircleShape) else Modifier
    Box(Modifier.size(VideoHudSpec.TOUCH_DP.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.12f)).then(edge).stagePress(onClick = onClick)
        .semantics { contentDescription = "Vídeos gravados: $count" }, contentAlignment = Alignment.Center) {
        if (thumb != null) Image(thumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        else Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(20.dp))
    }
}

/** Inverter a câmera: o ícone dá meia-volta a cada toque. */
@Composable
internal fun VideoFlipButton(enabled: Boolean, onClick: () -> Unit) {
    var turns by remember { mutableIntStateOf(0) }
    val angle by animateFloatAsState(turns * 180f, tween(StageUi.motionMs(360, rememberAnimScale())), label = "inverter")
    Box(Modifier.size(VideoHudSpec.TOUCH_DP.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f))
        .stagePress(enabled = enabled) { turns++; onClick() }, contentAlignment = Alignment.Center) {
        Icon(Icons.Default.Cameraswitch, contentDescription = "Alternar Frontal/Traseira", tint = Color.White.copy(alpha = if (enabled) 1f else 0.35f),
            modifier = Modifier.size(24.dp).graphicsLayer { rotationZ = angle })
    }
}

/** Item da gaveta "::": ícone e nome, sem borda. */
@Composable
internal fun RowScope.VideoDrawerTile(icon: ImageVector, label: String, on: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    val fill by animateColorAsState(if (on) RecPalette.cyan.copy(alpha = 0.20f) else Color.Transparent, tween(160), label = "gaveta")
    val tint = if (!enabled) Color.White.copy(alpha = 0.35f) else if (on) RecPalette.cyan else Color.White
    Column(Modifier.weight(1f).height(52.dp).clip(RoundedCornerShape(12.dp)).background(fill).stagePress(enabled = enabled, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
        Text(label, color = tint, fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}

/** Nível de horizonte: círculo fino, referências fixas e a linha que fica verde em 0°. */
internal fun DrawScope.drawHorizonLevel(rollDeg: Float) {
    val r = 42.dp.toPx()
    val thin = 1.2.dp.toPx()
    val level = VideoHudSpec.isLevel(rollDeg)
    val color = if (level) RecPalette.green else Color.White
    val soft = Color.White.copy(alpha = 0.6f)
    drawCircle(Color.Black.copy(alpha = 0.25f), r, style = Stroke(thin * 2.4f))
    drawCircle(if (level) color.copy(alpha = 0.8f) else soft, r, style = Stroke(thin))
    for (s in listOf(-1f, 1f)) drawLine(soft, Offset(center.x + s * r, center.y), Offset(center.x + s * (r + 12.dp.toPx()), center.y), thin)
    rotate(if (level) 0f else -rollDeg) {
        val span = r * 0.86f
        drawLine(Color.Black.copy(alpha = 0.3f), Offset(center.x - span, center.y), Offset(center.x + span, center.y), 4.dp.toPx(), StrokeCap.Round)
        drawLine(color, Offset(center.x - span, center.y), Offset(center.x + span, center.y), 2.dp.toPx(), StrokeCap.Round)
    }
}
