package com.stagereaper.console

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/*
 * v7.4 — painel "Calibrar transcrição": 3 perfis no topo e uma chave Liga/Desliga por filtro, com o que ela faz na
 * partitura. Arquivo isolado (dex-guard): cada linha é um @Composable pequeno; estado e regeneração ficam no
 * [StudioCalibController].
 */

/** Uma chave do painel: título, o que faz, e como ler/gravar na [TxCalibSettings]. */
internal class CalibToggle(
    val title: String,
    val subtitle: String,
    val get: (TxCalibSettings) -> Boolean,
    val set: (TxCalibSettings, Boolean) -> TxCalibSettings,
    val experimental: Boolean = false,
    /** V7.5: o cartão da calibração de pratos do ADTOF entra logo acima desta chave. */
    val adtofAbove: Boolean = false
)

internal val CALIB_TOGGLES = listOf(
    CalibToggle("Pistas por instrumento (GM)",
        "Uma pista para cada instrumento que a IA ouviu (guitarra overdrive, distorcida, limpa, cordas, synth…), sem fundir nem descartar. Instrumento com poucas notas volta para a pista principal da família.",
        { it.gmTracks }, { s, v -> s.copy(gmTracks = v) }),
    CalibToggle("Sobreposição: Voz 2 / Let Ring",
        "Nota longa que segue soando por cima das próximas: nas pautas vai para a Voz 2 com a duração inteira; na TAB ganha \"Let Ring\" — o sustain não é mais truncado.",
        { it.voices }, { s, v -> s.copy(voices = v) }),
    CalibToggle("Costura de sustain (blocos de 5 s)",
        "A IA ouve a música em blocos de 5 s. Emenda mesma pista e altura a ±60 ms da fronteira. Na bancada não houve corte a mais nas emendas (o corte que se via era o da escrita — resolvido pela Voz 2 / Let Ring).",
        { it.stitch }, { s, v -> s.copy(stitch = v) }),
    CalibToggle("Omitir \"Outros\" repetido",
        "Quando a IA já entregou teclado, cordas ou synth com instrumento próprio, a pista \"Outros\" do Basic Pitch sai: ela repetia essas notas e somava vazamento dos outros instrumentos.",
        { it.suppressOthers }, { s, v -> s.copy(suppressOthers = v) }),
    CalibToggle("Expressão na voz (bends e vibrato)",
        "Usa a curva contínua de afinação da voz (RMVPE Pro/PESTO) em trechos de 1 nota: escreve o bend real (absorvendo a nota-alvo quebrada) e o vibrato ~~~. Acordes nunca recebem.",
        { it.expression }, { s, v -> s.copy(expression = v) }),
    CalibToggle("Bateria: disparo duplo de pratos",
        "Janela de 35 ms por peça (chimbal, ataque, condução): o segundo golpe da mesma peça logo em seguida é eco do detector. Peças diferentes nunca se anulam.",
        { it.drumRefractory }, { s, v -> s.copy(drumRefractory = v) }, adtofAbove = true),
    CalibToggle("Harmônicos de distorção (+12 / +19)",
        "Remove a oitava/quinta fantasma que a distorção gera junto da nota grave, só quando ela começa junto (±30 ms) e é claramente mais fraca. Power chord com oitava real fica.",
        { it.harmonics }, { s, v -> s.copy(harmonics = v) }),
    CalibToggle("Alinhamento rítmico (onset snapping)",
        "Puxa o ataque da nota para o transiente real do áudio (±40 ms) antes de quantizar na grade do .beatmap.",
        { it.onsetSnap }, { s, v -> s.copy(onsetSnap = v) }),
    CalibToggle("Lacunas curtas (< 85 ms)",
        "Junta duas notas iguais separadas por um respiro curto, só se a energia não subir na emenda (palhetada rápida na mesma nota continua separada).",
        { it.gapStitch }, { s, v -> s.copy(gapStitch = v) }),
    CalibToggle("Guitarra Base × Solo (experimental)",
        "Separa a guitarra em duas pistas: acordes/riff → Base; linha aguda de 1 nota → Solo. Ainda erra bastante (precisão do Solo ~25% na bancada).",
        { it.baseSolo }, { s, v -> s.copy(baseSolo = v) }, experimental = true)
)

@Composable
internal fun StudioCalibrationHost(m: StudioSongModel) {
    val c = m.calibUi
    val name = m.meta?.originalFileName?.takeIf { it.isNotBlank() } ?: "Transcrição"
    StudioCalibrationSheet(
        settings = c.settings,
        check = c.check,
        busy = c.busy,
        report = c.lastReport,
        onProfile = { p -> c.pickProfile(p, { m.handleImport(it) }, name) },
        onToggle = { t, v -> c.toggle({ s -> t.set(s, v) }, { m.handleImport(it) }, name) },
        onDismiss = { c.close() }
    )
}

@Composable
internal fun StudioCalibrationSheet(
    settings: TxCalibSettings,
    check: TxRegen.Check?,
    busy: Boolean,
    report: List<String>,
    onProfile: (TxCalibSettings.Profile) -> Unit,
    onToggle: (CalibToggle, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = CardDark, shape = stageShape(16.dp), border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.padding(14.dp).fillMaxWidth().heightIn(max = 720.dp)
        ) {
            Column(Modifier.padding(14.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Calibrar transcrição", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                CalibCacheStatus(check, busy)
                SectionTitle("Perfil")
                CalibProfiles(settings.profile, onProfile)
                SectionTitle("Filtros (Liga / Desliga)")
                for (t in CALIB_TOGGLES) {
                    if (t.adtofAbove) AdtofCymbalCard()
                    CalibToggleRow(t, t.get(settings)) { v -> onToggle(t, v) }
                }
                if (report.isNotEmpty()) CalibReport(report)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Fechar", color = AccentCyan) }
                }
            }
        }
    }
}

@Composable
private fun CalibCacheStatus(check: TxRegen.Check?, busy: Boolean) {
    val (text, ok) = when (check) {
        null -> "Conferindo o cache da última transcrição…" to false
        is TxRegen.Check.Missing -> "Sem cache desta música (transcrita antes da v7.4 ou importada). As chaves valem para a próxima transcrição." to false
        is TxRegen.Check.Stale -> "Cache desatualizado: ${check.reason}. Transcreva de novo para regerar por aqui." to false
        is TxRegen.Check.Ok -> "Cada mudança regera a partitura do cache em instantes — nenhuma rede neural roda de novo." to true
    }
    Text(text, color = if (ok) TextSecondary else AccentAmber, fontSize = 12.sp)
    if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth(), color = AccentCyan)
}

@Composable
private fun CalibProfiles(current: TxCalibSettings.Profile, onProfile: (TxCalibSettings.Profile) -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (p in TxCalibSettings.Profile.entries) CalibProfileChip(p, p == current, Modifier.weight(1f)) { onProfile(p) }
    }
}

/** V7.5: título + subtítulo do perfil ("Calibrado" / "Recomendado"), cada um numa linha sem quebrar palavra. */
internal fun profileTitles(p: TxCalibSettings.Profile): Pair<String, String> = when (p) {
    TxCalibSettings.Profile.RAW -> "Cru" to "IA Pura"
    TxCalibSettings.Profile.CALIBRATED -> "Calibrado" to "Recomendado"
    TxCalibSettings.Profile.CUSTOM -> "Personalizado" to "Suas chaves"
}

@Composable
private fun CalibProfileChip(p: TxCalibSettings.Profile, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val (title, sub) = profileTitles(p)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .clip(stageShape(10.dp))
            .background(if (selected) AccentCyan.copy(alpha = 0.18f) else BgDark)
            .border(1.dp, if (selected) AccentCyan else BorderSubtle, stageShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 8.dp)
    ) {
        Text(title, color = if (selected) TextPrimary else TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        Text(sub, color = if (selected) AccentCyan else TextSecondary, fontSize = 10.sp, maxLines = 1, softWrap = false,
            overflow = TextOverflow.Ellipsis)
    }
}

/**
 * V7.5: chave da calibração de pratos do ADTOF (4 etapas) — preferência do Estúdio ([CymbalFilterPrefs]). Atua na
 * detecção da bateria, então vale na próxima transcrição (o cache guarda as notas já detectadas).
 */
@Composable
private fun AdtofCymbalCard() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(CymbalFilterPrefs.isOn(context)) }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(stageShape(12.dp)).background(BgDark)
            .border(1.dp, AccentAmber.copy(alpha = 0.6f), stageShape(12.dp)).padding(10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text("Calibração de pratos (ADTOF 4 etapas)", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(CymbalFilterPrefs.CARD_SUBTITLE, color = TextSecondary, fontSize = 11.sp)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = on, onCheckedChange = { on = it; CymbalFilterPrefs.set(context, it) },
            colors = SwitchDefaults.colors(checkedTrackColor = AccentAmber))
    }
}

@Composable
private fun CalibToggleRow(t: CalibToggle, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth().clip(stageShape(12.dp)).background(BgDark)
            .border(1.dp, BorderSubtle, stageShape(12.dp)).padding(10.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(t.title, color = if (t.experimental) AccentAmber else TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(t.subtitle, color = TextSecondary, fontSize = 11.sp)
        }
        Spacer(Modifier.width(8.dp))
        Switch(checked = on, onCheckedChange = onChange, colors = SwitchDefaults.colors(checkedTrackColor = AccentCyan))
    }
}

@Composable
private fun CalibReport(lines: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SectionTitle("Última regeneração")
        for (l in lines) Text("• $l", color = TextSecondary, fontSize = 11.sp)
    }
}
