package com.stagereaper.console

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.util.Locale

/** V7.5 — estado e ações de entrada/saída do cabeçalho (o mesmo que o StageReaperApp já passava às barras antigas). */
internal class HeaderIo(
    val hw: HardwareRouteStatus,
    val keepScreenOn: Boolean,
    val inputEnabled: Boolean,
    val outputEnabled: Boolean,
    val inStream: Boolean,
    val outStream: Boolean,
    val onToggleKeepScreenOn: () -> Unit,
    val onToggleInput: () -> Unit,
    val onToggleOutput: () -> Unit,
    val onOpenHardware: () -> Unit
)

/** Identidade do cabeçalho em paisagem (banda e perfil no mesmo formato do retrato). */
internal class HeaderIdentity(
    val bandName: String?,
    val bandLogo: ImageBitmap?,
    val profileName: String,
    val avatar: ImageBitmap?,
    val onOpenBands: () -> Unit,
    val onOpenProfile: () -> Unit,
    val onOpenSkins: () -> Unit,
    val onExit: () -> Unit
)

// V7.5: fundo do cabeçalho pela skin ativa (seletor 🎨)
private val HeaderBg: Color get() = BgDark

/**
 * Cabeçalho global, o mesmo em todas as abas menos Vídeo e Estúdio. Em pé, 2 linhas (V7.5):
 *  1. banda (logo + nome) à esquerda · temperatura · Perfil · Tela · Sair à direita;
 *  2. régua de áudio: IN (submenu) · medidor de entrada esticado + dB + CLIP · OUT curto (roteamento).
 * Deitado (v7.8c-ui), as mesmas peças na mesma ordem numa linha só de 40 dp: banda · IN · medidor · OUT · °C · Perfil · Tela · Sair.
 * A paleta 🎨 saiu da linha: fica no menu do Perfil, junto de Perfil/Backup.
 * No Gravar ([FocusTabs.GRAVAR]) o medidor da cabine já mostra a entrada: o topo não repete o medidor e, em pé, fica só a
 * linha 1 (40 dp); ligar a entrada e a saída passam para o menu do avatar.
 */
@Composable
internal fun StageGlobalHeader(io: HeaderIo, id: HeaderIdentity) {
    PublishHardware(io.hw)
    SideEffect { StageRegistry.userKeepScreen = io.keepScreenOn }
    // os efeitos acima continuam rodando com o topo escondido (Vídeo usa só a barra de abas)
    if (!shouldShowGlobalHeader(StageRegistry.focusTab.value)) return
    BoxWithConstraints(Modifier.fillMaxWidth().background(HeaderBg)) {
        val meter = HeaderMenus.showsMeter(StageRegistry.focusTab.value)
        if (HeaderMenus.singleRow(maxWidth.value)) {
            HeaderSingleRow(io, id, meter)
            return@BoxWithConstraints
        }
        val bandMax = maxWidth / 2 - 40.dp
        if (!meter) {
            Box(Modifier.fillMaxWidth().height(HeaderMenus.SINGLE_ROW_DP.dp).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                HeaderTopRow(io, id, bandMax, audioInMenu = true)
            }
            return@BoxWithConstraints
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            HeaderTopRow(io, id, bandMax)
            HeaderAudioRuler(io)
        }
    }
}

/** Ponto de entrada do cabeçalho compacto do app (mesmo nome de antes: o MainActivity não muda). */
@Composable
internal fun StageGlobalHeaderLandscape(io: HeaderIo, id: HeaderIdentity) = StageGlobalHeader(io, id)

/**
 * Em pé enquanto o app ainda desenha a própria linha de identidade (banda, 🎨, perfil, Sair) acima: temperatura e
 * Tela numa linha fina + a régua de áudio. Some quando o cabeçalho de 2 linhas valer também em pé.
 */
@Composable
internal fun StageGlobalHeaderPortrait(io: HeaderIo) {
    PublishHardware(io.hw)
    SideEffect { StageRegistry.userKeepScreen = io.keepScreenOn }
    // os efeitos acima continuam rodando com o topo escondido (Vídeo usa só a barra de abas)
    if (!shouldShowGlobalHeader(StageRegistry.focusTab.value)) return
    Column(Modifier.fillMaxWidth().background(HeaderBg).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(Modifier.fillMaxWidth()) {
            Box(Modifier.align(Alignment.Center)) { TempPill() }
            Box(Modifier.align(Alignment.CenterEnd)) { ScreenToggleChip(io) }
        }
        HeaderAudioRuler(io)
    }
}

/** Linha 1: banda à esquerda, temperatura exatamente no centro, Perfil · Tela · Sair na direita. */
@Composable
private fun HeaderTopRow(io: HeaderIo, id: HeaderIdentity, bandMax: Dp, audioInMenu: Boolean = false) {
    // °C dentro do grupo da direita, colado à esquerda do Perfil (acompanha o tamanho do nome)
    Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
        // a banda fica com o que sobrar à esquerda: o chip do Modo show não empurra Perfil · Tela · Sair para fora
        Box(Modifier.weight(1f)) { BandBlock(id, Modifier.widthIn(max = bandMax)) }
        HeaderActions(io, id, audioInMenu)
    }
}

/** °C · Perfil · Tela · Sair: o mesmo grupo, na mesma ordem, em pé e deitado. */
@Composable
private fun HeaderActions(io: HeaderIo, id: HeaderIdentity, audioInMenu: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        TempPill()
        ProfileMenuChip(id, if (audioInMenu) io else null)
        ShowModeChip()
        ScreenToggleChip(io)
        ExitChip(id.onExit)
    }
}

/** Deitado: tudo em [HeaderMenus.SINGLE_ROW_DP]. Banda e medidor dividem a sobra, então o chip do Modo show não corta ninguém. */
@Composable
private fun HeaderSingleRow(io: HeaderIo, id: HeaderIdentity, meter: Boolean) {
    Row(
        Modifier.fillMaxWidth().height(HeaderMenus.SINGLE_ROW_DP.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(Modifier.weight(1f)) { BandBlock(id, Modifier) }
        InMenuChip(io)
        if (meter) InputSignalPeakMeter(io.inputEnabled, io.inStream, Modifier.weight(1.2f), barHeight = 12.dp, compact = true)
        OutChip(io)
        HeaderActions(io, id)
    }
}

/** Logo/iniciais + nome da banda numa linha (reticências); toque abre as bandas. */
@Composable
private fun BandBlock(id: HeaderIdentity, modifier: Modifier) {
    Row(
        modifier.clip(stageShape(8.dp)).stagePress(onClick = id.onOpenBands).padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        BadgeImage(id.bandLogo, StageRegistry.initials(id.bandName.orEmpty()), AccentGreen, 30.dp)
        Text((id.bandName?.trim()?.ifBlank { null } ?: StageRegistry.NO_BAND) + " ▾", color = TextPrimary, fontSize = 15.sp,
            fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Foto ou iniciais num quadro arredondado. */
@Composable
private fun BadgeImage(image: ImageBitmap?, initials: String, color: Color, size: Dp, round: Boolean = false) {
    // selo suave preenchido (sem borda); o avatar do perfil é redondo
    val shape = if (round) CircleShape else stageShape(8.dp)
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size).clip(shape).background(color.copy(alpha = 0.18f))
    ) {
        if (image != null) Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(size))
        else Text(initials, color = color, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
    }
}

/** Perfil: foto/iniciais, igual em pé e deitado (o nome está no menu). Toque abre o menu do usuário; [audio] = entrada e saída nele. */
@Composable
private fun ProfileMenuChip(id: HeaderIdentity, audio: HeaderIo?) {
    var open by remember { mutableStateOf(false) }
    var sheet by remember { mutableStateOf(false) }
    Box {
        Row(
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
            modifier = Modifier.clip(CircleShape).stagePress { open = !open }.padding(2.dp)
        ) {
            BadgeImage(id.avatar, StageRegistry.initials(id.profileName, "P"), AccentCyan, 30.dp, round = true)
            Text("▾", color = TextSecondary, fontSize = 11.sp)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(CardDark)) {
            ProfileMenu(id) { open = false }
            if (audio != null) AudioMenu(audio, { open = false; sheet = true }) { open = false }
        }
        if (sheet && audio != null) IoRoutingSheet(audio) { sheet = false }
    }
}

/** Menu do usuário: perfil + troca + Backup (Exportar / Importar JSON) e a Paleta de cores / Skins 🎨. */
@Composable
private fun ProfileMenu(id: HeaderIdentity, onClose: () -> Unit) {
    MenuPanel("PERFIL", id.profileName.trim().ifBlank { "Sem nome — toque em Perfil e Backup" }) {
        MenuAction(HeaderMenus.PROFILE_BACKUP, AccentCyan) { onClose(); id.onOpenProfile() }
        MenuAction(ShowMode.menuLabel(ShowMode.on), AccentAmber) { onClose(); ShowMode.set(!ShowMode.on) }
        MenuAction(HeaderMenus.SKINS, AccentAmber) { onClose(); id.onOpenSkins() }
    }
}

/** Entrada e saída dentro do menu do avatar (Gravar em pé, onde a régua de áudio não aparece). */
@Composable
private fun AudioMenu(io: HeaderIo, onOutput: () -> Unit, onClose: () -> Unit) {
    MenuPanel("ÁUDIO", "Entrada: " + io.hw.inputLabel) {
        MenuAction(HeaderMenus.inputAction(io.inputEnabled), if (io.inputEnabled) AccentRed else AccentGreen) { onClose(); io.onToggleInput() }
        MenuAction("Saída e canais (OUT)", AccentCyan, onOutput)
    }
}

/** Tela ON / OFF compacto (toque alterna; cor ativa quando ligada). */
@Composable
private fun ScreenToggleChip(io: HeaderIo) {
    val auto by StageRegistry.autoScreen
    val on = io.keepScreenOn
    // V7.7: sem bloco amarelo — ON em ciano discreto (só a borda), AUTO em texto claro, OFF apagado
    HeaderChip(HeaderMenus.screenLabel(on, auto), HeaderMenus.screenColor(on, auto), on, quiet = true,
        onClick = io.onToggleKeepScreenOn)
}

/**
 * Sair em 2 toques: o 1º vira "Sair?" com borda âmbar por 3 s (o botão não parece travado); o 2º dentro desse tempo
 * fecha. Discreto (sem vermelho ao lado do CLIP).
 */
@Composable
private fun ExitChip(onExit: () -> Unit) {
    var armedAt by remember { mutableStateOf(0L) }
    LaunchedEffect(armedAt) { if (armedAt > 0L) { delay(HeaderMenus.EXIT_ARM_MS); armedAt = 0L } }
    val armed = armedAt > 0L
    HeaderChip(HeaderMenus.exitLabel(armed), if (armed) AccentAmber else TextSecondary, armed, quiet = !armed) {
        if (HeaderMenus.exitConfirmed(armedAt, System.currentTimeMillis())) onExit() else armedAt = System.currentTimeMillis()
    }
}

/** Linha 2 — régua de áudio: IN · medidor esticado (+ dB + CLIP) · OUT. */
@Composable
private fun HeaderAudioRuler(io: HeaderIo) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        InMenuChip(io)
        InputSignalPeakMeter(io.inputEnabled, io.inStream, Modifier.weight(1f), barHeight = 12.dp, compact = true)
        OutChip(io)
    }
}

/** Textos do cabeçalho (testados na JVM). */
internal object HeaderMenus {
    const val PROFILE_BACKUP = "Perfil, troca e Backup (Exportar / Importar JSON)"
    const val SKINS = "Paleta de cores / Skins 🎨"
    const val IN_MAX_DP = 104
    const val OUT_MAX_DP = 96
    /** Deitado (ou tela larga) o cabeçalho cabe numa linha desta altura. */
    const val SINGLE_ROW_DP = StageLayout.HEADER_COMPACT_DP
    const val SINGLE_ROW_MIN_WIDTH_DP = 560f
    fun singleRow(widthDp: Float): Boolean = widthDp >= SINGLE_ROW_MIN_WIDTH_DP

    /** No Gravar o medidor é o da cabine (um só na tela). */
    fun showsMeter(tab: String?): Boolean = tab != FocusTabs.GRAVAR
    fun inputAction(enabled: Boolean): String = if (enabled) "Desligar entrada" else "Ligar entrada"

    fun screenLabel(on: Boolean, auto: Boolean = false): String = when {
        on -> "Tela ON"
        auto -> "Tela AUTO"
        else -> "Tela OFF"
    }

    /** V7.7: cor do "Tela": ON ciano, AUTO texto claro (#E6EEF2), OFF secundário — nunca âmbar chapado. */
    fun screenColor(on: Boolean, auto: Boolean): androidx.compose.ui.graphics.Color = when {
        on -> CockpitTone.Cyan
        auto -> CockpitTone.Text
        else -> TextSecondary
    }

    /** Sair: 2º toque em até 3 s confirma. */
    const val EXIT_ARM_MS = 3000L
    fun exitLabel(armed: Boolean): String = if (armed) "Sair?" else "Sair"
    fun exitConfirmed(armedAt: Long, now: Long): Boolean = armedAt > 0L && now - armedAt in 0..EXIT_ARM_MS

    /** OUT com a seta do painel nos dois modos: "OUT: S25 ▾". */
    fun outLabel(chip: String): String = "$chip ▾"
}

/** Publica o modelo e a interface conectada para os relatórios do Estúdio (cadastro universal). */
@Composable
private fun PublishHardware(hw: HardwareRouteStatus) {
    SideEffect {
        StageRegistry.model = android.os.Build.MODEL
        StageRegistry.usbConnected = hw.isUsbConnected
        StageRegistry.usbProduct = hw.usbName
    }
}

internal fun outDestination(hw: HardwareRouteStatus): String =
    if (hw.outputLabel == OutputRoute.BLUETOOTH) "Bluetooth"
    else StageRegistry.outputDestination(
        GearLabels.setup, usbOut = hw.outputLabel == OutputRoute.USB, wired = hw.outputLabel == OutputRoute.WIRED,
        productName = hw.usbName, model = android.os.Build.MODEL
    )

/** IN: toque abre o submenu de entrada (ligar/desligar, fonte, hardware). */
@Composable
private fun InMenuChip(io: HeaderIo) {
    var open by remember { mutableStateOf(false) }
    val color = when {
        !io.inputEnabled -> TextSecondary
        io.inStream -> AccentCyan
        else -> AccentAmber
    }
    Box {
        HeaderChip(StageRegistry.inChip(io.hw.inputLabel, io.inputEnabled, io.inStream), color, open,
            Modifier.widthIn(max = HeaderMenus.IN_MAX_DP.dp)) { open = !open }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(CardDark)) {
            MenuPanel("ENTRADA", "Fonte: " + io.hw.inputLabel) {
                MenuAction(HeaderMenus.inputAction(io.inputEnabled), if (io.inputEnabled) AccentRed else AccentGreen) {
                    open = false; io.onToggleInput()
                }
                MenuAction("Hardware e latência", AccentCyan) { open = false; io.onOpenHardware() }
            }
        }
    }
}

/** OUT curto ("OUT: S25"): toque abre o painel de roteamento (canais VS/Click, saída, hardware). */
@Composable
private fun OutChip(io: HeaderIo) {
    var sheet by remember { mutableStateOf(false) }
    val color = when {
        !io.outputEnabled -> AccentRed
        io.outStream -> AccentGreen
        else -> AccentAmber
    }
    HeaderChip(HeaderMenus.outLabel(StageRegistry.outShortChip(outDestination(io.hw), io.outputEnabled, io.outStream)), color, sheet,
        Modifier.widthIn(max = HeaderMenus.OUT_MAX_DP.dp)) { sheet = true }
    if (sheet) IoRoutingSheet(io) { sheet = false }
}

@Composable
private fun MenuPanel(title: String, subtitle: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp).widthIn(min = 220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, color = AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = TextPrimary, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        content()
    }
}

@Composable
private fun MenuAction(label: String, color: Color, onClick: () -> Unit) {
    TactileButton(label, onClick = onClick, accent = color, fontSize = 12, height = 44.dp, modifier = Modifier.fillMaxWidth())
}

/** Chip do cabeçalho: altura mínima 32 dp, texto tabular de uma linha (nomes longos terminam em "…"). */
@Composable
internal fun HeaderChip(
    text: String, color: Color, filled: Boolean, modifier: Modifier = Modifier, quiet: Boolean = false, onClick: () -> Unit
) {
    // sem "sopa de caixas": fundo fosco suave; borda só quando aberto/armado; [quiet] = só o texto
    val shape = RoundedCornerShape(50)
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier.heightIn(min = 32.dp).clip(shape)
            .background(if (quiet) Color.Transparent else color.copy(alpha = if (filled) 0.20f else 0.08f))
            .border(1.dp, if (filled) color.copy(alpha = 0.75f) else Color.Transparent, shape)
            .stagePress(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
            overflow = TextOverflow.Ellipsis, style = TabularNums)
    }
}

// ---------- temperatura (toque abre RAM/CPU) ----------

/** Temperatura da bateria a cada 5 s (leitura do aviso fixo do sistema, sem registrar receptor). */
private fun batteryTempC(context: Context): Double? {
    val i: Intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
    val t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
    return if (t == Int.MIN_VALUE) null else t / 10.0
}

/**
 * v7.8c-ui — uma regra só para a cor da temperatura no app inteiro (cabeçalho, Vídeo, Estúdio, HUD): âmbar a partir de 40 °C e
 * vermelho a partir de 43 °C, comparando o inteiro que está escrito na tela (39,6 aparece "40" e já é âmbar).
 */
internal object TempSpec {
    const val WARM = 40
    const val HOT = 43
    fun shown(c: Double): Int = Math.round(c).toInt()
    fun label(c: Double?): String = if (c == null) "--°C" else "${shown(c)}°C"
    fun level(c: Double?): Int = when {
        c == null || shown(c) < WARM -> 0
        shown(c) < HOT -> 1
        else -> 2
    }
}

internal fun tempColorLevel(c: Double?): Int = TempSpec.level(c)

/** [onlyWarm]: só aparece a partir de 40 °C (Estúdio, onde o foco é a partitura). */
@Composable
internal fun TempPill(onlyWarm: Boolean = false) {
    val context = LocalContext.current
    var temp by remember { mutableStateOf<Double?>(null) }
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            temp = withContext(Dispatchers.IO) { runCatching { batteryTempC(context.applicationContext) }.getOrNull() }
            delay(5000L)
        }
    }
    if (onlyWarm && !open && tempColorLevel(temp) == 0) return
    val color = when (tempColorLevel(temp)) {
        2 -> AccentRed
        1 -> AccentAmber
        else -> TextSecondary
    }
    Box {
        HeaderChip(TempSpec.label(temp), color, open, quiet = tempColorLevel(temp) == 0) { open = !open }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, modifier = Modifier.background(CardDark)) {
            TelemetryPanel()
        }
    }
}

@Composable
private fun TelemetryPanel() {
    val context = LocalContext.current
    val on by HardwareTelemetryMonitor.enabled.collectAsState()
    val s by HardwareTelemetryMonitor.sample.collectAsState()
    Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp).widthIn(min = 220.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("TELEMETRIA", color = AccentCyan, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        val sample = s
        if (on && sample != null) {
            HardwareTelemetryMonitor.detailLines(sample).forEach {
                Text(it, color = TextPrimary, fontSize = 11.sp, style = TabularNums)
            }
        } else {
            Text(if (on) "Medindo RAM e CPU…" else "RAM e CPU aparecem com o Monitor de Hardware ligado.", color = TextSecondary, fontSize = 11.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TactileButton(if (on) "Monitor: ON" else "Ligar monitor", onClick = { HardwareTelemetryMonitor.setEnabled(context, !on) },
                active = on, accent = AccentAmber, fontSize = 11, height = 36.dp)
            if (on) TactileButton("Cápsula solta", onClick = {
                HudPlacement.floating.value = true
                HudPlacement.save(context)
            }, accent = AccentCyan, fontSize = 11, height = 36.dp)
        }
    }
}

// ---------- roteamento de E/S ----------

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun IoRoutingSheet(io: HeaderIo, onDismiss: () -> Unit) {
    // Ajuste do S25: abre inteiro (sem meia altura) e o conteúdo rola — em paisagem os 4 botões de baixo cortavam
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = PalcoLayout.IO_SHEET_SKIP_PARTIAL)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = CardDark) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            IoSheetHeader(io)
            IoRoutes()
            IoSheetActions(io, onDismiss)
        }
    }
}

@Composable
private fun IoSheetHeader(io: HeaderIo) {
    val setup = GearLabels.setup
    MixerHeader("ROTEAMENTO DE ÁUDIO", if (io.hw.isUsbConnected) "USB conectada" else "Aparelho", AccentGreen)
    MixerInset {
        IoLine("Entrada", io.hw.inputLabel)
        IoLine("Saída", outDestination(io.hw))
        IoLine("Aparelho", StageRegistry.deviceName(setup, android.os.Build.MODEL))
        setup.mainOutput.trim().takeIf { it.isNotEmpty() }?.let { IoLine("Mesa", it) }
        if (setup.deviceNickname.isBlank() || (io.hw.isUsbConnected && setup.usbInterfaceNickname.isBlank())) {
            Text("Dê nomes ao seu equipamento em Perfil → Meu Equipamento / Setup.", color = TextSecondary, fontSize = 10.sp)
        }
    }
}

@Composable
private fun IoLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = TextSecondary, fontSize = 12.sp, modifier = Modifier.widthIn(min = 76.dp))
        Text(value, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun IoRoutes() {
    val vs by StageRegistry.vsRoute
    val click by StageRegistry.clickRoute
    Text("Canais: " + StageRegistry.channelLabel(vs, click), color = AccentCyan, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    RoutingSelectorRow(label = "VS:", selectedMode = vs) { StageRegistry.onVsRoute(it) }
    RoutingSelectorRow(label = "Click:", selectedMode = click) { StageRegistry.onClickRoute(it) }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TactileButton("Estéreo (LR)", onClick = {
            StageRegistry.onVsRoute(NativeAudioBridge.ROUTE_LR); StageRegistry.onClickRoute(NativeAudioBridge.ROUTE_LR)
        }, active = vs == NativeAudioBridge.ROUTE_LR && click == NativeAudioBridge.ROUTE_LR, accent = AccentCyan, fontSize = 12,
            modifier = Modifier.weight(1f))
        TactileButton("L=VS / R=Click", onClick = {
            StageRegistry.onVsRoute(NativeAudioBridge.ROUTE_L); StageRegistry.onClickRoute(NativeAudioBridge.ROUTE_R)
        }, active = vs == NativeAudioBridge.ROUTE_L && click == NativeAudioBridge.ROUTE_R, accent = AccentCyan, fontSize = 12,
            modifier = Modifier.weight(1f))
    }
}

@Composable
private fun IoSheetActions(io: HeaderIo, onDismiss: () -> Unit) {
    Spacer(Modifier.height(2.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TactileButton(if (io.outputEnabled) "Saída ligada" else "Saída MUDA", onClick = io.onToggleOutput,
            active = io.outputEnabled, accent = if (io.outputEnabled) AccentGreen else AccentRed, height = 48.dp,
            modifier = Modifier.weight(1f))
        TactileButton("Hardware e latência", onClick = { onDismiss(); io.onOpenHardware() }, accent = AccentCyan, height = 48.dp,
            modifier = Modifier.weight(1f))
    }
}

/** Abas que mudam o topo: o Vídeo tem °C e VU próprios (o topo some); no Gravar ele fica numa linha só, sem medidor. */
internal object FocusTabs {
    const val VIDEO = "video"
    const val GRAVAR = "gravar"
}

@Composable
internal fun FocusTabWhileShown(tab: String) {
    DisposableEffect(tab) {
        StageRegistry.focusTab.value = tab
        // na troca de aba a nova pode entrar antes desta sair: só limpa o que é seu
        onDispose { if (StageRegistry.focusTab.value == tab) StageRegistry.focusTab.value = null }
    }
}

internal fun shouldShowGlobalHeader(tab: String?): Boolean = tab != FocusTabs.VIDEO

/**
 * Tela acesa enquanto [active] (Palco tocando, Vídeo aberto, Estúdio reproduzindo), mesmo com "Tela OFF". Ao sair,
 * devolve o que o músico escolheu no cabeçalho (desligar manualmente parado continua valendo).
 */
@Composable
internal fun StageKeepScreen(active: Boolean, owner: String) {
    val window = (LocalContext.current as? android.app.Activity)?.window
    DisposableEffect(active, window, owner) {
        if (active) {
            StageRegistry.acquireScreen(owner)
            window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            if (active && StageRegistry.releaseScreen(owner) && !StageRegistry.userKeepScreen) {
                window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }
}

/** Donos da tela acesa automática. */
internal object ScreenOwners {
    const val PALCO = "palco"
    const val ESTUDIO = "estudio"
    const val VIDEO = "video"
}

/**
 * Vídeo (fora do Compose de propósito: a VideoTabScreen é dívida do dex-guard e não pode crescer) — chamado pelo
 * DisposableEffect do ciclo de vida que ela já tem: topo global escondido e tela acesa enquanto a aba está aberta.
 */
internal object VideoFocus {
    fun enter(owner: Any?) {
        StageRegistry.focusTab.value = FocusTabs.VIDEO
        StageRegistry.acquireScreen(ScreenOwners.VIDEO)
        (owner as? android.app.Activity)?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    fun leave(owner: Any?) {
        if (StageRegistry.focusTab.value == FocusTabs.VIDEO) StageRegistry.focusTab.value = null
        if (StageRegistry.releaseScreen(ScreenOwners.VIDEO) && !StageRegistry.userKeepScreen) {
            (owner as? android.app.Activity)?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
}
