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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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

/** Retrato: uma barra só — IN · OUT · Tela · temperatura na 1ª linha e o medidor de pico logo abaixo do IN. */
@Composable
internal fun PalcoMonitorBar(io: HeaderIo) {
    PublishHardware(io.hw)
    var sheet by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxWidth().background(HeaderBg).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            InChip(io, Modifier.weight(1f, fill = false))
            OutChip(io, Modifier.weight(1.3f, fill = false)) { sheet = true }
            Spacer(Modifier.weight(0.01f))
            ScreenChip(io)
            TempPill()
        }
        InputSignalPeakMeter(io.inputEnabled, io.inStream, Modifier.fillMaxWidth(), barHeight = 12.dp)
    }
    if (sheet) IoRoutingSheet(io) { sheet = false }
}

/** Paisagem: banda · IN + medidor · OUT · Tela · temperatura · skin · perfil · sair, numa linha só. */
@Composable
internal fun PalcoLandscapeBar(io: HeaderIo, id: HeaderIdentity) {
    PublishHardware(io.hw)
    var sheet by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().background(HeaderBg).padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        IdentityChip(StageRegistry.bandChip(id.bandName), id.bandLogo, AccentCyan, id.onOpenBands, 170.dp)
        InChip(io, Modifier.widthIn(max = 130.dp))
        // Ajuste do S25: barra dBFS + leitura + LED CLIP nunca espremidos entre IN e OUT
        InputSignalPeakMeter(io.inputEnabled, io.inStream, Modifier.weight(1f).widthIn(min = PalcoLayout.METER_MIN_DP.dp), barHeight = 11.dp)
        OutChip(io, Modifier.widthIn(max = 180.dp)) { sheet = true }
        ScreenChip(io)
        TempPill()
        SkinPaletteButton(onClick = id.onOpenSkins, buttonSize = 30.dp)
        IdentityChip(StageRegistry.profileChip(id.profileName), id.avatar, AccentGreen, id.onOpenProfile, 140.dp)
        HeaderChip("Sair", AccentRed, false, onClick = id.onExit)
    }
    if (sheet) IoRoutingSheet(io) { sheet = false }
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

internal fun outDestination(hw: HardwareRouteStatus): String = StageRegistry.outputDestination(
    GearLabels.setup, usbOut = hw.outputLabel == "Saída USB", wired = hw.outputLabel == "Fone P2",
    productName = hw.usbName, model = android.os.Build.MODEL
)

@Composable
private fun InChip(io: HeaderIo, modifier: Modifier) {
    val color = when {
        !io.inputEnabled -> TextSecondary
        io.inStream -> AccentCyan
        else -> AccentAmber
    }
    HeaderChip(StageRegistry.inChip(io.hw.inputLabel, io.inputEnabled, io.inStream), color, false, modifier, onClick = io.onToggleInput)
}

@Composable
private fun OutChip(io: HeaderIo, modifier: Modifier, onOpen: () -> Unit) {
    val vs by StageRegistry.vsRoute
    val click by StageRegistry.clickRoute
    val color = when {
        !io.outputEnabled -> AccentRed
        io.outStream -> AccentGreen
        else -> AccentAmber
    }
    HeaderChip(StageRegistry.outChip(outDestination(io.hw), vs, click, io.outputEnabled, io.outStream) + " ▾", color, false,
        modifier, onClick = onOpen)
}

@Composable
private fun ScreenChip(io: HeaderIo) {
    HeaderChip(if (io.keepScreenOn) "Tela: ON" else "Tela", if (io.keepScreenOn) AccentAmber else TextSecondary, io.keepScreenOn,
        onClick = io.onToggleKeepScreenOn)
}

/** Chip do cabeçalho: altura mínima 32 dp, texto tabular de uma linha (nomes longos terminam em "…"). */
@Composable
internal fun HeaderChip(text: String, color: Color, filled: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier.heightIn(min = 32.dp).clip(stageShape(8.dp))
            .background(if (filled) color.copy(alpha = 0.22f) else color.copy(alpha = 0.10f))
            .border(1.dp, color.copy(alpha = 0.75f), stageShape(8.dp))
            .stagePress(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Text(text, color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
            overflow = TextOverflow.Ellipsis, style = TabularNums)
    }
}

@Composable
private fun IdentityChip(text: String, image: ImageBitmap?, color: Color, onClick: () -> Unit, maxWidth: Dp) {
    Row(
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.widthIn(max = maxWidth).heightIn(min = 32.dp).clip(stageShape(8.dp))
            .background(color.copy(alpha = 0.10f)).border(1.dp, color.copy(alpha = 0.6f), stageShape(8.dp))
            .stagePress(onClick = onClick).padding(horizontal = 6.dp, vertical = 3.dp)
    ) {
        if (image != null) {
            Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(22.dp).clip(CircleShape))
        }
        Text("$text ▾", color = color, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false,
            overflow = TextOverflow.Ellipsis)
    }
}

// ---------- temperatura (toque abre RAM/CPU) ----------

/** Temperatura da bateria a cada 5 s (leitura do aviso fixo do sistema, sem registrar receptor). */
private fun batteryTempC(context: Context): Double? {
    val i: Intent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return null
    val t = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
    return if (t == Int.MIN_VALUE) null else t / 10.0
}

/** Cor da pílula: normal < 40 °C, atenção 40–44,9 °C, quente ≥ 45 °C (o governador do MuScriptor corta em 46 °C). */
internal fun tempColorLevel(c: Double?): Int = when {
    c == null || c < 40.0 -> 0
    c < 45.0 -> 1
    else -> 2
}

@Composable
private fun TempPill() {
    val context = LocalContext.current
    var temp by remember { mutableStateOf<Double?>(null) }
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            temp = withContext(Dispatchers.IO) { runCatching { batteryTempC(context.applicationContext) }.getOrNull() }
            delay(5000L)
        }
    }
    val color = when (tempColorLevel(temp)) {
        2 -> AccentRed
        1 -> AccentAmber
        else -> TextSecondary
    }
    Box {
        HeaderChip(temp?.let { String.format(Locale.US, "%.0f°C", it) } ?: "--°C", color, open) { open = !open }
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
