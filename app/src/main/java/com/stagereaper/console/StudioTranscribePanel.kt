package com.stagereaper.console

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/** Estado da transcrição em andamento (vive no StudioTab: fechar o diálogo não interrompe o trabalho). */
class StudioTranscribeState {
    var running by mutableStateOf(false)
    var progress by mutableFloatStateOf(0f)
    var phase by mutableStateOf("")
    var error by mutableStateOf<String?>(null)
    var report by mutableStateOf<List<String>>(emptyList())
    var finished by mutableStateOf(false)
    /** v7.4: música do relatório (cabeçalho com nome/data/perfil + Copiar/Compartilhar). */
    var songId by mutableStateOf("")
    var job: Job? = null

    fun reset() {
        running = false; progress = 0f; phase = ""; error = null; report = emptyList(); finished = false; job = null
    }
}

/** Seleção feita no diálogo e entregue ao StudioTab para montar o [StudioTranscriber.Request]. */
class StudioTranscribeChoice(
    val source: StudioTranscriber.Source,
    val parts: Set<StudioTranscriber.Part>,
    val stems: List<StudioTranscriber.StemInput>,
    val accel: StudioAccel,
    val reuseStems: Boolean,
    val neuralGrid: Boolean = true,
    /** v7.1: única fonte de verdade dos motores (os antigos interruptores neuralDrums/neuralVoice eram controles mortos). */
    val engines: Map<StudioTranscriber.Part, TxEngine> = emptyMap(),
    val muVariant: StudioMuScriptorStore.Variant? = null,
    /** v7.1 (6b): compassos de solo para o re-scan cirúrgico (vazio = desligado). */
    val soloBars: List<IntRange> = emptyList()
)

private class StemRow(val uri: Uri, val name: String, role: StudioTranscriber.Part?) {
    var role by mutableStateOf(role)
}

private val ROLE_CYCLE: List<StudioTranscriber.Part?> = StudioTranscriber.Part.INSTRUMENTS + listOf(null)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StudioTranscribeDialog(
    songId: String,
    hasVs: Boolean,
    vsPcmPath: String?,
    gridTrusted: Boolean,
    hasScore: Boolean,
    state: StudioTranscribeState,
    onStart: (StudioTranscribeChoice) -> Unit,
    onCancelJob: () -> Unit,
    onOpenResult: () -> Unit,
    onDismiss: () -> Unit,
    /** v7.1 (6a): .beatmap atual da música (para o antes × depois). */
    currentBeatMapJson: String? = null,
    /** v7.1 (6a): aplica o mapa dos stems pelo caminho de edição manual (motor confere a faixa); devolve a mensagem. */
    onApplyStemBeatMap: (((Long) -> String?) -> String)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf(if (hasVs) StudioTranscriber.Source.MIX else StudioTranscriber.Source.STEMS) }
    val parts = remember {
        mutableStateMapOf(
            StudioTranscriber.Part.GUITAR to true, StudioTranscriber.Part.BASS to true, StudioTranscriber.Part.DRUMS to true,
            StudioTranscriber.Part.KEYS to false, StudioTranscriber.Part.VOCALS to false, StudioTranscriber.Part.OTHER to false,
            StudioTranscriber.Part.CHORDS to true
        )
    }
    val stems = remember { mutableStateListOf<StemRow>() }
    // V7.5 (S25 G3): aceleração salva (antes voltava para Auto a cada abertura do painel)
    var accel by remember { mutableStateOf(StudioPanelPrefs.accel(context)) }
    var reuse by remember { mutableStateOf(true) }
    var neuralGrid by remember { mutableStateOf(true) }
    var soloBarsText by remember { mutableStateOf("") }
    var perfStamp by remember { mutableStateOf(0) }
    // v6.2: motor por pista (pré-seleção do perfil, trocável) e variante do MuScriptor
    val engines = remember { mutableStateMapOf<StudioTranscriber.Part, TxEngine>() }
    var muChoice by remember { mutableStateOf<StudioMuScriptorStore.Variant?>(null) }
    val muProgress = remember { mutableStateMapOf<StudioMuScriptorStore.Variant, Float>() }
    var muStamp by remember { mutableIntStateOf(0) }
    fun applyPreset() {
        for (p in StudioTranscriber.Part.entries) engines[p] = StudioEngines.preset(context, p, DevicePerformanceProfile.active)
        muChoice = StudioMuScriptorStore.resolve(context, null, DevicePerformanceProfile.active)
    }
    // V7.5 (S25 G3): ao abrir, os motores escolhidos à mão continuam (só "Restaurar sugestão do perfil" reaplica o perfil);
    // o que muda é salvo fora do corpo do diálogo (dex-guard)
    PanelChoices(engines, accel) { muChoice = it }
    /** v7.1: apagar um pacote em uso devolve a pista ao pré-ajuste (que já cai para o motor disponível). */
    fun resetIfGone() {
        for ((p, e) in engines.toMap()) if (!e.available(context)) engines[p] = StudioEngines.preset(context, p, DevicePerformanceProfile.active)
    }
    var packVersion by remember { mutableIntStateOf(0) }
    val downloadProgress = remember { mutableStateMapOf<StudioModelStore.Pack, Float>() }
    var downloadMessage by remember { mutableStateOf<String?>(null) }

    val stemLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        for (uri in uris) {
            val name = runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) c.getString(0) else null
                }
            }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "stem"
            if (stems.none { it.uri == uri }) stems.add(StemRow(uri, name, StudioTranscriber.Part.guess(name)))
        }
    }

    fun packOf(s: StudioTranscriber.Source): StudioModelStore.Pack? = when (s) {
        StudioTranscriber.Source.NEURAL_FAST -> StudioModelStore.Pack.FAST
        StudioTranscriber.Source.NEURAL_HD -> StudioModelStore.Pack.HD
        else -> null
    }

    Dialog(onDismissRequest = { if (!state.running) onDismiss() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            color = CardDark, shape = stageShape(16.dp), border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.padding(14.dp).fillMaxWidth().heightIn(max = 720.dp)
        ) {
            Column(Modifier.padding(14.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Transcrever áudio → partitura, TAB e cifra", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    "Tudo offline no aparelho. As notas caem na grade real do .beatmap v5 e a TAB usa o resolvedor de braço.",
                    color = TextSecondary, fontSize = 12.sp
                )

                if (state.running || state.finished || state.error != null) {
                    RunPanel(state, onCancelJob = onCancelJob, onOpenResult = onOpenResult, onBack = { state.reset() })
                    return@Column
                }

                // v6.1: selo do perfil de desempenho, com atalho para alternar (Leve → Equilibrado → HD → Auto)
                val tier = if (perfStamp >= 0) DevicePerformanceProfile.active else PerfTier.ESTUDIO_HD
                PerfBadge(
                    text = "Perfil: " + DevicePerformanceProfile.badge(context),
                    hint = "Sugestão: " + (tier.suggestedPack?.label ?: "áudio completo (sem separador)") + " · toque para alternar",
                    onClick = { DevicePerformanceProfile.cycle(context); perfStamp++; applyPreset() }
                )

                SectionTitle("Fonte do áudio")
                val packStamp = packVersion // recomposição após baixar/apagar
                StudioTranscriber.Source.entries.forEach { s ->
                    val pack = packOf(s)
                    val installed = pack != null && packStamp >= 0 && StudioModelStore.isInstalled(context, pack)
                    val subtitle = when (s) {
                        StudioTranscriber.Source.MIX -> if (hasVs) "Sem download · Centro/Lados + Basic Pitch. Rascunho rápido e editável." else "Vincule um VS a esta música no Setlist."
                        StudioTranscriber.Source.STEMS -> "WAV/MP3 já separados por instrumento (ex.: stems do Suno). Melhor precisão, 0 MB."
                        else -> pack!!.description + " · " + pack.sizeLabel + if (installed) " · instalado" else ""
                    }
                    SourceRow(
                        label = s.label, subtitle = subtitle, selected = source == s,
                        enabled = !(s.needsVs && !hasVs), onClick = { source = s }
                    )
                }

                // ---------- Stems importados ----------
                if (source == StudioTranscriber.Source.STEMS) {
                    stems.forEach { row ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text(row.name, color = TextPrimary, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f))
                            Chip(row.role?.label ?: "Ignorar", active = row.role != null, color = AccentCyan) {
                                val idx = ROLE_CYCLE.indexOf(row.role)
                                row.role = ROLE_CYCLE[(idx + 1) % ROLE_CYCLE.size]
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("✕", color = LedRed, fontSize = 16.sp, modifier = Modifier.clickable { stems.remove(row) }.padding(6.dp))
                        }
                    }
                    Button(
                        onClick = { stemLauncher.launch(arrayOf("audio/*")) },
                        colors = ButtonDefaults.buttonColors(containerColor = BgDark, contentColor = AccentCyan), shape = stageShape(10.dp)
                    ) { Text(if (stems.isEmpty()) "Escolher stems (WAV/MP3)" else "Adicionar stems", fontWeight = FontWeight.Bold) }
                    Text("Toque no instrumento para trocar. Os stems são alinhados ao VS automaticamente.", color = TextSecondary, fontSize = 11.sp)
                }

                // ---------- Pacote neural ----------
                packOf(source)?.let { pack ->
                    val installed = packVersion >= 0 && StudioModelStore.isInstalled(context, pack)
                    val dl = downloadProgress[pack]
                    Surface(color = BgDark, shape = stageShape(12.dp), border = BorderStroke(1.dp, BorderSubtle)) {
                        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(pack.label, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(
                                when {
                                    installed -> "Instalado (${pack.sizeLabel}) — roda 100% offline."
                                    !pack.published -> "Pacote ainda não publicado no Release ${pack.tag}."
                                    else -> "Download único de ${pack.sizeLabel} do Release do GitHub, conferido por SHA-256."
                                },
                                color = TextSecondary, fontSize = 12.sp
                            )
                            if (dl != null) {
                                LinearProgressIndicator(progress = { dl }, modifier = Modifier.fillMaxWidth(), color = AccentCyan)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (!installed && dl == null && pack.published) {
                                    Chip("Baixar ${pack.sizeLabel}", active = true, color = AccentCyan) {
                                        downloadMessage = null
                                        downloadProgress[pack] = StudioModelStore.partialBytes(context, pack).toFloat() / pack.bytes
                                        scope.launch {
                                            val r = StudioModelStore.download(context, pack) { done, total ->
                                                downloadProgress[pack] = (done.toDouble() / total).toFloat()
                                            }
                                            downloadProgress.remove(pack)
                                            downloadMessage = r.exceptionOrNull()?.message
                                            packVersion++
                                        }
                                    }
                                }
                                if (installed) {
                                    Chip("Apagar pacote", active = false, color = LedRed) {
                                        StudioModelStore.delete(context, pack)
                                        packVersion++
                                    }
                                }
                            }
                            downloadMessage?.let { Text(it, color = LedRed, fontSize = 12.sp) }
                            if (installed && StudioTranscriber.cachedNeuralStems(context, songId, pack, vsPcmPath)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Chip(if (reuse) "Reaproveitar stems já separados ✓" else "Separar de novo", active = reuse, color = AccentGreen) { reuse = !reuse }
                                }
                            }
                        }
                    }
                }

                // ---------- Instrumentos ----------
                SectionTitle("Gerar")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioTranscriber.Part.entries.forEach { p ->
                        val available = when (source) {
                            StudioTranscriber.Source.STEMS -> p == StudioTranscriber.Part.CHORDS || stems.any { it.role == p }
                            StudioTranscriber.Source.NEURAL_FAST -> p != StudioTranscriber.Part.KEYS
                            else -> true
                        }
                        Chip(p.label, active = available && parts[p] == true, color = AccentGreen, enabled = available) {
                            parts[p] = parts[p] != true
                        }
                    }
                }
                if (source == StudioTranscriber.Source.MIX) {
                    Text(
                        "Na mixagem completa, baixo e bateria saem mais confiáveis que guitarras distorcidas; voz e solos podem " +
                            "aparecer como notas extras. Para precisão máxima use stems ou o separador neural.",
                        color = TextSecondary, fontSize = 11.sp
                    )
                }

                // ---------- Modelos opcionais (Releases, baixados uma vez) ----------
                fun download(pack: StudioModelStore.Pack) {
                    downloadMessage = null
                    downloadProgress[pack] = StudioModelStore.partialBytes(context, pack).toFloat() / pack.bytes
                    scope.launch {
                        val r = StudioModelStore.download(context, pack) { done, total ->
                            downloadProgress[pack] = (done.toDouble() / total).toFloat()
                        }
                        downloadProgress.remove(pack)
                        downloadMessage = r.exceptionOrNull()?.message
                        packVersion++
                    }
                }
                if (parts[StudioTranscriber.Part.DRUMS] == true) {
                    SectionTitle("Bateria")
                    OptionalModelPack(
                        pack = StudioModelStore.Pack.ADTOF,
                        installed = packVersion >= 0 && StudioModelStore.isInstalled(context, StudioModelStore.Pack.ADTOF),
                        progress = downloadProgress[StudioModelStore.Pack.ADTOF],
                        onDelete = { StudioModelStore.delete(context, StudioModelStore.Pack.ADTOF); packVersion++; resetIfGone() },
                        onDownload = { download(StudioModelStore.Pack.ADTOF) }
                    )
                }
                if (parts[StudioTranscriber.Part.VOCALS] == true) {
                    // v7.3: PESTO calibrado (incluído) + RMVPE Pro (opcional) em composable próprio
                    StudioVoicePacks(packVersion, downloadProgress, { packVersion++; resetIfGone() }, ::download)
                }
                if (parts[StudioTranscriber.Part.KEYS] == true) {
                    // v6.5: Transkun V2 — opcional, só para piano (o pré-ajuste do Teclado segue no Basic Pitch)
                    SectionTitle("Teclado / piano")
                    OptionalModelPack(
                        pack = StudioModelStore.Pack.TRANSKUN,
                        installed = packVersion >= 0 && StudioModelStore.isInstalled(context, StudioModelStore.Pack.TRANSKUN),
                        progress = downloadProgress[StudioModelStore.Pack.TRANSKUN],
                        onDelete = { StudioModelStore.delete(context, StudioModelStore.Pack.TRANSKUN); packVersion++; resetIfGone() },
                        onDownload = { download(StudioModelStore.Pack.TRANSKUN) }
                    )
                }
                // ---------- v6.2: MuScriptor (transcrição multi-instrumento) ----------
                SectionTitle("MuScriptor (Kyutai × Mirelo)")
                Text("Transformer que lê o VS completo e escreve todas as pistas de uma vez. Pesos CC BY-NC 4.0 (uso não " +
                    "comercial). Roda em blocos de 5 s e libera a memória a cada bloco.", color = TextSecondary, fontSize = 11.sp)
                val hwRam = remember { DevicePerformanceProfile.hardware(context).totalRamGb }
                // V6.8: um cartão por variante — nome, tamanho, estado explícito e botões dentro do mesmo cartão
                StudioMuScriptorStore.Variant.entries.forEach { v ->
                    val installed = muStamp >= 0 && StudioMuScriptorStore.isInstalled(context, v)
                    val prog = muProgress[v]
                    val status = StudioMuScriptorStore.status(v, installed, muChoice)
                    val tone = when (status) {
                        StudioMuScriptorStore.Status.IN_USE -> AccentGreen
                        StudioMuScriptorStore.Status.DOWNLOADED -> AccentCyan
                        StudioMuScriptorStore.Status.NOT_DOWNLOADED -> TextSecondary
                    }
                    Surface(
                        shape = stageShape(10.dp), color = CardElevated,
                        border = BorderStroke(if (status == StudioMuScriptorStore.Status.IN_USE) 2.dp else 1.dp, tone.copy(alpha = 0.7f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(v.label, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text(v.params + " parâmetros · " + (if (v.published) v.sizeLabel else "não publicado"),
                                        color = TextSecondary, fontSize = 11.sp)
                                }
                                Text((if (status == StudioMuScriptorStore.Status.IN_USE) "✓ " else "") + status.label,
                                    color = tone, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }
                            // v7.0: rótulo pelo resultado medido no S25 (Kiss, gabarito GP3): large × medium
                            if (v == StudioMuScriptorStore.Variant.MEDIUM) Text("Padrão recomendado do Estúdio HD.",
                                color = AccentGreen, fontSize = 11.sp)
                            if (v.experimental) Text("⚠ Ultra / Experimental — só para uso offline, sem pressa. No teste de referência levou " +
                                "3,7× o tempo do medium e acertou MENOS notas de guitarra (80% × 91%) e baixo (84% × 94%); " +
                                "o ganho foi na voz e em menos re-ataques na guitarra. Exige 12 GB+ de RAM." +
                                (if (hwRam < 11.0) " Este aparelho tem ${"%.1f".format(Locale.US, hwRam)} GB." else "") +
                                " Se não couber na memória livre, a transcrição desce para o medium/small e avisa no relatório.",
                                color = LedRed, fontSize = 11.sp)
                            if (prog != null) LinearProgressIndicator(progress = { prog }, modifier = Modifier.fillMaxWidth(), color = AccentCyan)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (installed) {
                                    if (status != StudioMuScriptorStore.Status.IN_USE) Chip("Usar", active = false, color = AccentGreen) { muChoice = v }
                                    Chip("Apagar", active = false, color = LedRed) {
                                        StudioMuScriptorStore.delete(context, v); if (muChoice == v) muChoice = null; muStamp++; applyPreset()
                                    }
                                } else if (prog == null && v.published) {
                                    Chip("Baixar ${v.sizeLabel}", active = true, color = AccentCyan) {
                                        muProgress[v] = 0f
                                        scope.launch {
                                            val r = StudioMuScriptorStore.download(context, v) { d, t -> muProgress[v] = (d.toDouble() / t).toFloat() }
                                            muProgress.remove(v); downloadMessage = r.exceptionOrNull()?.message; muStamp++
                                            if (r.isSuccess) { muChoice = muChoice ?: v; applyPreset() }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ---------- v6.2: motor por pista ----------
                SectionTitle("Motor por pista")
                Text("Só roda o motor marcado com ✓ em cada pista ligada. Reserva (fallback) só se ele devolver 0 notas, e aparece em âmbar no relatório.",
                    color = TextSecondary, fontSize = 11.sp)
                // v7.1: toda pista ligada aparece (antes, pistas de 1 motor — Cifra, Outros — sumiam e rodavam escondidas)
                StudioTranscriber.Part.entries.filter { parts[it] == true }.forEach { p ->
                    Text(p.label, color = TextPrimary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                        StudioEngines.options(p).forEach { e ->
                            val ok = (packVersion + muStamp) >= 0 && e.available(context)
                            Chip(e.label + if (engines[p] == e) " ✓" else "", active = engines[p] == e, color = AccentCyan, enabled = ok) {
                                engines[p] = e
                            }
                        }
                    }
                }
                Chip("Restaurar sugestão do perfil", active = false, color = AccentGreen) { applyPreset() }

                // v7.1 (Frente 6b): re-scan cirúrgico só nos compassos de solo marcados (Guitarra + Outros, Estúdio HD)
                if (source == StudioTranscriber.Source.NEURAL_HD && parts[StudioTranscriber.Part.GUITAR] == true &&
                    engines[StudioTranscriber.Part.GUITAR] == TxEngine.MUSCRIPTOR) {
                    SectionTitle("Re-scan de solo (opcional)")
                    Text("Compassos de solo da partitura (ex.: 34-36, 51). O MuScriptor relê só esses compassos sobre Guitarra + Outros " +
                        "e troca só as notas deles; o resto da guitarra não muda. Vazio = desligado.", color = TextSecondary, fontSize = 11.sp)
                    androidx.compose.material3.OutlinedTextField(
                        value = soloBarsText, onValueChange = { soloBarsText = it.take(80) }, singleLine = true,
                        placeholder = { Text("Ex.: 34-36", color = TextSecondary) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    val parsedSolo = SoloRescan.parseBars(soloBarsText)
                    if (soloBarsText.isNotBlank()) Text(
                        if (parsedSolo.isEmpty()) "Não entendi os compassos — use números e traço (34-36)."
                        else "Solo: " + parsedSolo.joinToString { if (it.first == it.last) "c. ${it.first}" else "c. ${it.first}–${it.last}" },
                        color = if (parsedSolo.isEmpty()) LedRed else AccentGreen, fontSize = 11.sp)
                }

                SectionTitle("Grade rítmica")
                OptionalModelPack(
                    pack = StudioModelStore.Pack.BEAT_THIS,
                    installed = packVersion >= 0 && StudioModelStore.isInstalled(context, StudioModelStore.Pack.BEAT_THIS),
                    progress = downloadProgress[StudioModelStore.Pack.BEAT_THIS],
                    onDelete = { StudioModelStore.delete(context, StudioModelStore.Pack.BEAT_THIS); packVersion++ },
                    onDownload = { download(StudioModelStore.Pack.BEAT_THIS) }
                )
                if (packVersion >= 0 && StudioModelStore.isInstalled(context, StudioModelStore.Pack.BEAT_THIS)) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Chip("Recalibrar com IA: automático" + if (neuralGrid) " ✓" else "", active = neuralGrid, color = AccentCyan) { neuralGrid = true }
                    Chip("Usar só o .beatmap" + if (!neuralGrid) " ✓" else "", active = !neuralGrid, color = AccentCyan) { neuralGrid = false }
                }
                // v7.1 (Frente 6a): recalibrar o .beatmap da música com os stems já separados (sem separar de novo)
                if (onApplyStemBeatMap != null && packVersion >= 0 && StudioTranscriber.stemsForBeatMap(context, songId, vsPcmPath) != null)
                    StemBeatMapRow(context, songId, vsPcmPath, currentBeatMapJson, onApplyStemBeatMap)

                SectionTitle("Aceleração (ONNX Runtime)")
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StudioAccel.entries.forEach { a -> Chip(a.label, active = accel == a, color = AccentCyan) { accel = a } }
                }
                Text("Auto = XNNPACK (NEON) com volta automática para a CPU. NNAPI usa o acelerador do aparelho quando disponível.",
                    color = TextSecondary, fontSize = 11.sp)

                if (!gridTrusted) Text("Sem .beatmap confiável: a grade fica reta. Revise BPM/Tempo 1 no Setlist para um resultado melhor.",
                    color = AccentAmber, fontSize = 12.sp)
                if (hasScore) Text("A transcrição substitui a partitura atual desta música (exporte antes se quiser guardar).",
                    color = AccentAmber, fontSize = 12.sp)

                val pack = packOf(source)
                val chosen = parts.filter { it.value }.keys.filter { p ->
                    when (source) {
                        StudioTranscriber.Source.STEMS -> p == StudioTranscriber.Part.CHORDS || stems.any { it.role == p }
                        StudioTranscriber.Source.NEURAL_FAST -> p != StudioTranscriber.Part.KEYS
                        else -> true
                    }
                }.toSet()
                val ready = chosen.isNotEmpty() && when (source) {
                    StudioTranscriber.Source.MIX -> hasVs
                    StudioTranscriber.Source.STEMS -> stems.any { it.role != null }
                    else -> hasVs && pack != null && packVersion >= 0 && StudioModelStore.isInstalled(context, pack)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = onDismiss) { Text("Fechar", color = TextSecondary) }
                    // v7.2.3: ação principal ≥ 56 dp com trava contra toque duplo
                    StagePrimaryButton(
                        text = "Transcrever",
                        enabled = ready,
                        onClick = {
                            onStart(StudioTranscribeChoice(source, chosen, stems.map { StudioTranscriber.StemInput(it.uri, it.name, it.role) }, accel, reuse, neuralGrid,
                                engines.toMap(), muChoice,
                                if (source == StudioTranscriber.Source.NEURAL_HD) SoloRescan.parseBars(soloBarsText) else emptyList()))
                        },
                        color = AccentCyan
                    )
                }
            }
        }
    }
}

@Composable
private fun RunPanel(state: StudioTranscribeState, onCancelJob: () -> Unit, onOpenResult: () -> Unit, onBack: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (state.running) {
            LinearProgressIndicator(progress = { state.progress.coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth(), color = AccentCyan)
            Text(state.phase, color = TextPrimary, fontSize = 13.sp)
            Text(String.format(Locale.US, "%.0f%%", state.progress * 100), color = TextSecondary, fontSize = 12.sp)
            Text("Mantenha o app aberto: a tela fica acesa até terminar.", color = TextSecondary, fontSize = 11.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onCancelJob) { Text("Cancelar", color = LedRed, fontWeight = FontWeight.Bold) }
            }
        } else {
            state.error?.let { Text(it, color = LedRed, fontSize = 13.sp) }
            if (state.finished) StudioReportHeader(state.songId, state.finished)
            // V6.8: avisos fixos no topo (âmbar = MuScriptor desceu de variante; vermelho = caiu no Basic Pitch)
            val parsed = state.report.map { StudioTranscriber.TxAlert.parse(it) }
            parsed.filter { it.first != null }.sortedByDescending { it.first }.forEach { (level, text) ->
                val c = if (level == MuBudget.Alert.RED) LedRed else AccentAmber
                Surface(shape = stageShape(8.dp), color = c.copy(alpha = 0.15f), border = BorderStroke(1.dp, c), modifier = Modifier.fillMaxWidth()) {
                    Text((if (level == MuBudget.Alert.RED) "⛔ " else "⚠ ") + text, color = c, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                        modifier = Modifier.padding(8.dp))
                }
            }
            // v7.1.9 (M5): itens do bloco "Motores executados" já vêm com "  · " — sem o "•" por cima (marcador duplo)
            parsed.filter { it.first == null }.forEach { (_, line) ->
                val sub = line.trimStart().startsWith("·")
                Text(if (sub) "    ${line.trimStart()}" else "• $line", color = TextSecondary, fontSize = 12.sp)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onBack) { Text("Voltar", color = TextSecondary) }
                if (state.finished) {
                    Button(
                        onClick = onOpenResult,
                        colors = ButtonDefaults.buttonColors(containerColor = AccentGreen, contentColor = Color.Black),
                        shape = stageShape(10.dp)
                    ) { Text("Abrir partitura", fontWeight = FontWeight.Bold) }
                }
            }
        }
    }
}

@Composable
internal fun SectionTitle(text: String) {
    Text(text, color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
}

@Composable
private fun SourceRow(label: String, subtitle: String, selected: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(stageShape(12.dp))
            .background(if (selected) AccentCyan.copy(alpha = 0.14f) else BgDark)
            .border(1.dp, if (selected) AccentCyan else BorderSubtle, stageShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(10.dp)
    ) {
        Box(
            Modifier.size(14.dp).clip(CircleShape)
                .background(if (selected) AccentCyan else Color.Transparent)
                .border(2.dp, if (enabled) AccentCyan else BorderSubtle, CircleShape)
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(label, color = if (enabled) TextPrimary else TextSecondary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text(subtitle, color = TextSecondary, fontSize = 11.sp)
        }
    }
}

@Composable
private fun Chip(label: String, active: Boolean, color: Color, enabled: Boolean = true, onClick: () -> Unit) {
    Text(
        label,
        color = when {
            !enabled -> TextSecondary.copy(alpha = 0.5f)
            active -> Color.Black
            else -> TextPrimary
        },
        fontSize = 12.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier
            .clip(stageShape(10.dp))
            .background(if (active && enabled) color else BgDark)
            .border(1.dp, if (active && enabled) Color.White.copy(alpha = 0.7f) else BorderSubtle, stageShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
    )
}

/**
 * Pacote de modelo opcional (download único do Release, com verificação SHA-256).
 * v7.1: o cartão só mostra INSTALAÇÃO ("Instalado" + "Apagar"); a escolha do motor fica só no "Motor por pista"
 * (antes o chip verde "Rede neural … ✓" parecia seleção ativa e não mudava nada).
 */
@Composable
internal fun OptionalModelPack(
    pack: StudioModelStore.Pack,
    installed: Boolean,
    progress: Float?,
    onDelete: () -> Unit,
    onDownload: () -> Unit
) {
    Text(pack.label + " · " + pack.sizeLabel, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
    Text(pack.description, color = TextSecondary, fontSize = 11.sp)
    if (progress != null) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth(), color = AccentCyan)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (installed) {
            Text("Instalado", color = TextSecondary, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.border(1.dp, TextSecondary.copy(alpha = 0.5f), stageShape(10.dp)).padding(horizontal = 12.dp, vertical = 8.dp))
            Chip("Apagar", active = false, color = LedRed) { if (!ShowMode.blocks("apagar um pacote")) onDelete() }
        } else if (progress == null) {
            Chip("Baixar ${pack.sizeLabel}", active = true, color = AccentCyan, onClick = onDownload)
        }
    }
    if (installed && pack == StudioModelStore.Pack.ADTOF) CymbalFilterChip()
    if (installed && pack == StudioModelStore.Pack.HD) DemucsUltraChip()
    if (installed && pack == StudioModelStore.Pack.HD) ThermalModeChips()
}

/** V7.5 (S25): modo térmico do Estúdio (Frio / Sustentado / Máximo), salvo nas preferências. */
@Composable
private fun ThermalModeChips() {
    val context = LocalContext.current
    var mode by remember { mutableStateOf(StudioThermalMode.load(context)) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (m in StudioThermalMode.entries) Chip(m.label, active = mode == m, color = AccentAmber) {
            mode = m
            StudioThermalMode.save(context, m)
        }
    }
    Text(mode.hint, color = TextSecondary, fontSize = 10.sp)
}

/** V7.5 (S25): HD Ultra — cada janela do HD também com L/R invertidos (média de 2 passadas; ~2× o tempo). */
@Composable
private fun DemucsUltraChip() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(DemucsPlan.isUltra(context)) }
    Chip(DemucsPlan.ULTRA_LABEL, active = on, color = AccentCyan) {
        on = !on
        DemucsPlan.setUltra(context, on)
    }
    Text(if (on) "Cada janela do HD roda 2× (normal e L/R invertidos) e tira a média: menos artefato, ~2× o tempo."
        else "HD com sobreposição de 50% (uma passada).", color = TextSecondary, fontSize = 10.sp)
}

/** V7.5: liga/desliga o filtro de 4 etapas dos pratos do ADTOF (salvo nas preferências do Estúdio). */
@Composable
private fun CymbalFilterChip() {
    val context = LocalContext.current
    var on by remember { mutableStateOf(CymbalFilterPrefs.isOn(context)) }
    Chip(CymbalFilterPrefs.label(on), active = on, color = AccentAmber) {
        on = !on
        CymbalFilterPrefs.set(context, on)
    }
    Text(if (on) "Pratos calibrados: refratário 130 ms, transiente 5–16 kHz, limiar perto do bumbo/caixa, crash × ride."
        else "Pratos pelo pico do modelo (sem o filtro de 4 etapas).", color = TextSecondary, fontSize = 10.sp)
}

/** v6.1: selo discreto do perfil de desempenho (Transcrever e Mixer). */
@Composable
fun PerfBadge(text: String, hint: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick, shape = stageShape(8.dp), color = CardElevated,
        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.5f))
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(text, color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 11.sp)
            Text(hint, color = TextSecondary, fontSize = 10.sp)
        }
    }
}

/**
 * v6.1: hardware detectado + seletor Automático (Recomendado) / Leve / Equilibrado / Estúdio HD.
 * Usado no Perfil e no diálogo do selo do aparelho (S25/USB) no topo.
 */
@Composable
fun PerformanceProfileCard() {
    val context = LocalContext.current
    var stamp by remember { mutableStateOf(0) }
    val hw = remember { DevicePerformanceProfile.hardware(context) }
    val recommended = DevicePerformanceProfile.recommended(hw)
    val choice = if (stamp >= 0) DevicePerformanceProfile.choice(context) else null
    val active = DevicePerformanceProfile.active
    Surface(color = CardElevated, shape = stageShape(10.dp), border = BorderStroke(1.dp, BorderSubtle)) {
        Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Desempenho do Estúdio (IA)", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            Text("${hw.model} · ${hw.ramLabel} de RAM · ${hw.cores} núcleos" + (if (hw.soc.isNotBlank()) " · ${hw.soc}" else ""),
                color = TextPrimary, fontSize = 12.sp)
            Text("Recomendado para este aparelho: ${recommended.label}", color = TextSecondary, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
                Chip("Automático (Recomendado)" + if (choice == null) " ✓" else "", active = choice == null, color = AccentGreen) {
                    DevicePerformanceProfile.set(context, null); stamp++
                }
                PerfTier.entries.forEach { t ->
                    Chip(t.label + if (choice == t) " ✓" else "", active = choice == t, color = AccentCyan) {
                        DevicePerformanceProfile.set(context, t); stamp++
                    }
                }
            }
            Text("Ativo: ${active.label} — ${active.summary}", color = TextSecondary, fontSize = 11.sp)
            Text("Sugestões: separação ${active.suggestedPack?.label ?: "nenhuma (áudio completo)"} · SoundFont " +
                (active.suggestedSoundFont?.label ?: "Padrão"), color = TextSecondary, fontSize = 11.sp)
        }
    }
}


/**
 * v7.1 (Frente 6a): "Recalibrar BPM / Tempo 1 com stems". Mostra antes × depois e só grava depois do "Aplicar"
 * (edição manual do .beatmap, vinculada ao fingerprint do VS; o motor recusa se a faixa não for a mesma).
 */
@Composable
private fun StemBeatMapRow(
    context: android.content.Context,
    songId: String,
    vsPcmPath: String?,
    currentJson: String?,
    onApply: ((Long) -> String?) -> String
) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    fun describe(p: BeatMapPayload?): String = if (p == null) "sem mapa" else
        String.format(Locale.US, "%.1f BPM · %d/%d · Tempo 1 em %.2f s", p.bpm, p.timeSigNumerator, p.timeSigDenominator,
            p.downbeatSample / BeatMapPayload.SAMPLE_RATE_48K.toDouble())
    Text("Recalibrar BPM / Tempo 1 com os stems da IA (já separados, sem nova separação).", color = TextSecondary, fontSize = 11.sp)
    val pending = result
    if (pending == null) {
        Chip(if (busy) "Analisando a bateria…" else "Recalibrar com stems", active = false, color = AccentCyan, enabled = !busy) {
            busy = true; message = null
            scope.launch {
                val json = withContext(Dispatchers.Default) { runCatching { StudioTranscriber.stemBeatMap(context, songId, vsPcmPath) }.getOrNull() }
                busy = false
                if (json == null || BeatMapPayload.parse(json) == null) message = "Os stems não deram um mapa utilizável — nada foi alterado."
                else result = json
            }
        }
    } else {
        Text("Atual: " + describe(BeatMapPayload.parse(currentJson)), color = TextPrimary, fontSize = 12.sp)
        Text("Stems: " + describe(BeatMapPayload.parse(pending)), color = AccentGreen, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        // v7.2.3: "Aplicar" é a ação principal (≥ 56 dp, trava); "Descartar" fica afastado, com contorno vermelho
        StagePrimaryButton(
            text = "Aplicar ao .beatmap",
            onClick = {
                message = onApply { frames -> pending.replace(Regex("\"trackFrames\": -?\\d+"), "\"trackFrames\": $frames") }
                result = null
            },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        StageDangerButton(
            text = "Descartar mapa dos stems",
            confirmTitle = "Descartar o mapa dos stems?",
            confirmText = "O .beatmap atual continua como está.",
            confirmLabel = "Descartar",
            onConfirm = { result = null; message = "Mapa dos stems descartado." }
        )
    }
    message?.let { Text(it, color = AccentAmber, fontSize = 11.sp) }
}

/**
 * V7.5 (S25 G3): carrega os motores salvos (ou a sugestão do perfil quando nunca escolhidos / indisponíveis) e a
 * variante do MuScriptor ao abrir, e salva motores e aceleração sempre que mudam.
 */
@Composable
private fun PanelChoices(
    engines: androidx.compose.runtime.snapshots.SnapshotStateMap<StudioTranscriber.Part, TxEngine>,
    accel: StudioAccel,
    onMu: (StudioMuScriptorStore.Variant?) -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        val saved = StudioPanelPrefs.engines(context)
        for (p in StudioTranscriber.Part.entries)
            engines[p] = StudioPanelPrefs.resolve(saved[p], { it.available(context) }) { StudioEngines.preset(context, p, DevicePerformanceProfile.active) }
        onMu(StudioMuScriptorStore.resolve(context, null, DevicePerformanceProfile.active))
        androidx.compose.runtime.snapshotFlow { engines.toMap() }.collect { StudioPanelPrefs.saveEngines(context, it) }
    }
    LaunchedEffect(accel) { StudioPanelPrefs.saveAccel(context, accel) }
}
