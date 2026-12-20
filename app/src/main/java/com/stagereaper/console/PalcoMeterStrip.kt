package com.stagereaper.console

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** V7.5 — faixa das fórmulas do Mapa (Kotlin puro, testado na JVM), das mesmas seções que alimentam os saltos ~ c. */
internal object MeterStrip {
    class Segment(val firstBar: Int, val lastBar: Int, val meter: String, val compound: Boolean, val startSec: Double, val endSec: Double) {
        /** "c. 121–138 12/8". */
        val label: String get() = "c. $firstBar–$lastBar $meter"
    }

    /**
     * Pulsos do compasso [k]. O último conta até o fim da grade; se vier mais curto que o anterior com a mesma
     * natureza (simples/composta), é a música cortada no meio do compasso e vale o anterior.
     */
    fun barPulses(heads: IntArray, size: Int, compound: BooleanArray, k: Int): Int {
        if (k + 1 < heads.size) return heads[k + 1] - heads[k]
        val last = size - heads[k]
        if (k == 0) return last
        val prev = heads[k] - heads[k - 1]
        return if (last < prev && compound[heads[k]] == compound[heads[k - 1]]) prev else last
    }

    /** Simples: N/4 (3/4, 4/4, 5/4…); composta: pulsos pontuados × 3 / 8 (6/8, 9/8, 12/8). */
    fun meterLabel(compound: Boolean, pulses: Int): String = if (compound) "${pulses * 3}/8" else "$pulses/4"

    fun segments(g: BeatgridOps.Grid?): List<Segment> {
        if (g == null) return emptyList()
        val heads = g.barHeads
        if (heads.isEmpty()) return emptyList()
        val labels = List(heads.size) { meterLabel(g.compound[heads[it]], barPulses(heads, g.size, g.compound, it)) }
        val out = ArrayList<Segment>()
        var k0 = 0
        for (k in 1..heads.size) {
            if (k < heads.size && labels[k] == labels[k0]) continue
            val i = heads[k0]
            val end = if (k < heads.size) g.secs[heads[k]] else g.secs[g.size - 1]
            out.add(Segment(g.barNo[i], g.barNo[heads[k - 1]], labels[k0], g.compound[i], g.secs[i], end))
            k0 = k
        }
        return out
    }

    /**
     * "164.95 BPM (anel: 165)": com o VS, o Click segue a grade do mapa (pulso exato); o anel só arredonda o número
     * exibido. O complemento aparece apenas quando os dois textos diferem.
     */
    fun tempoLine(exact: String, ringBpm: Float?): String {
        val ring = ringBpm?.let { ringBpmText(it) }
        return if (ring == null || ring == exact) "$exact BPM" else "$exact BPM (anel: $ring)"
    }
}

/** Balão fechado do Mapa (cantos de 20 dp, fundo fosco, sem contorno). */
@Composable
internal fun MapBalloon(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(CardElevated.copy(alpha = 0.55f))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content
    )
}

/** Faixa horizontal: 4/4 em ciano, 12/8 e 6/8 em verde, marca da posição atual; rótulos proporcionais embaixo. */
@Composable
internal fun MeterStripBar(rawJson: String, posSec: Float) {
    val segs = remember(rawJson) { MeterStrip.segments(BeatgridOps.grid(rawJson)) }
    if (segs.isEmpty()) return
    val total = (segs.last().endSec - segs.first().startSec).coerceAtLeast(1e-3)
    val t0 = segs.first().startSec
    val cyan = AccentCyan
    val green = AccentGreen
    val mark = TextPrimary
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Canvas(Modifier.fillMaxWidth().height(10.dp)) {
            val gap = 2.dp.toPx()
            for (s in segs) {
                val x0 = ((s.startSec - t0) / total * size.width).toFloat()
                val x1 = ((s.endSec - t0) / total * size.width).toFloat()
                drawRoundRect(if (s.compound) green else cyan, Offset(x0, 0f), Size((x1 - x0 - gap).coerceAtLeast(2f), size.height),
                    CornerRadius(size.height / 2f))
            }
            val x = (((posSec - t0) / total).coerceIn(0.0, 1.0) * size.width).toFloat()
            drawRect(mark, Offset(x - 1f, 0f), Size(2.dp.toPx(), size.height))
        }
        Row(Modifier.fillMaxWidth()) {
            for (s in segs) {
                Text(s.label, color = if (s.compound) green else cyan, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1,
                    overflow = TextOverflow.Ellipsis, style = TabularNums,
                    modifier = Modifier.weight(((s.endSec - s.startSec) / total).toFloat().coerceAtLeast(0.08f)))
            }
        }
    }
}
