package com.stagereaper.console

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/** v7.8c — "Pronto para o show": regras puras. Só lê e informa; nunca bloqueia nada nem cria vínculo. */
internal object ShowReady {
    enum class Level { OK, WARN, BAD }
    class Item(val level: Level, val title: String, val detail: String)

    /** Retrato do aparelho e do repertório na hora da conferência. */
    class Facts(
        val songs: Int, val withoutAudio: Int, val missingFiles: List<String>, val weakMaps: List<String>, val freeBytes: Long,
        val batteryPct: Int?, val charging: Boolean, val bluetoothOut: Boolean, val notifications: Boolean
    )

    /** O que o repertório pede dos arquivos. [exists] é injetado para o teste não depender de disco. */
    fun repertoire(band: BandProfile, exists: (String) -> Boolean, recordingExists: (String) -> Boolean): Triple<Int, List<String>, List<String>> {
        var none = 0
        val missing = ArrayList<String>()
        val weak = ArrayList<String>()
        for (s in band.songs) {
            val name = s.title.ifBlank { "Sem título" }
            if (s.hasManualVsLink) {
                val vs = band.vsLibrary.firstOrNull { it.id == s.vsTrackId }
                if (vs == null || !exists(vs.filePath)) missing.add(name)
                else if (BeatMapPayload.parse(vs.resolveEffectiveBeatMapPayload())?.isTrusted != true) weak.add(name)
            } else if (!s.linkedRecordingFileName.isNullOrBlank()) {
                if (!recordingExists(s.linkedRecordingFileName)) missing.add(name)
            } else none++
        }
        return Triple(none, missing, weak)
    }

    fun evaluate(f: Facts): List<Item> = listOf(files(f), maps(f), space(f.freeBytes), battery(f), bluetooth(f.bluetoothOut), notifications(f.notifications))

    private fun files(f: Facts): Item = when {
        f.songs == 0 -> Item(Level.WARN, "Arquivos", "O Setlist está vazio.")
        f.missingFiles.isNotEmpty() -> Item(Level.BAD, "Arquivos", "Não encontrados: " + names(f.missingFiles))
        f.withoutAudio > 0 -> Item(Level.OK, "Arquivos", "Todos no aparelho. ${f.withoutAudio} de ${f.songs} sem VS vinculado (só Click).")
        else -> Item(Level.OK, "Arquivos", "Todos no aparelho.")
    }

    private fun maps(f: Facts): Item =
        if (f.weakMaps.isEmpty()) Item(Level.OK, "Mapa de batidas", "Nenhum mapa pedindo revisão.")
        else Item(Level.WARN, "Mapa de batidas", "Confira em Palco → Mapa: " + names(f.weakMaps))

    fun space(free: Long): Item {
        val gb = free / 1_000_000_000.0
        val txt = String.format(Locale.US, "%.1f GB livres", gb).replace('.', ',')
        return when {
            gb >= 2.0 -> Item(Level.OK, "Espaço", "$txt.")
            gb >= 0.5 -> Item(Level.WARN, "Espaço", "$txt. Gravação longa pode não caber.")
            else -> Item(Level.BAD, "Espaço", "$txt. Libere espaço antes de gravar.")
        }
    }

    private fun battery(f: Facts): Item {
        val p = f.batteryPct ?: return Item(Level.WARN, "Bateria", "Não deu para ler a bateria.")
        return when {
            f.charging -> Item(Level.OK, "Bateria", "$p%, carregando.")
            p >= 50 -> Item(Level.OK, "Bateria", "$p%.")
            p >= 20 -> Item(Level.WARN, "Bateria", "$p%. Leve o carregador.")
            else -> Item(Level.BAD, "Bateria", "$p%. Carregue antes de tocar.")
        }
    }

    private fun bluetooth(on: Boolean): Item =
        if (on) Item(Level.BAD, "Saída de áudio", "Bluetooth: atraso alto. Prefira cabo ou interface USB.")
        else Item(Level.OK, "Saída de áudio", "Sem Bluetooth na saída.")

    private fun notifications(on: Boolean): Item =
        if (on) Item(Level.OK, "Notificações", "Permitidas: controles na tela de bloqueio.")
        else Item(Level.WARN, "Notificações", "Sem permissão: os controles não aparecem na tela de bloqueio.")

    /** O ✓ / ! / ✕ falado pelo TalkBack. */
    fun spoken(l: Level): String = when (l) { Level.OK -> "Certo"; Level.WARN -> "Conferir"; Level.BAD -> "Resolver" }

    /** Até 4 nomes e "+N". */
    fun names(l: List<String>): String = l.take(4).joinToString(", ") + if (l.size > 4) " +${l.size - 4}" else ""

    /** Selo do topo. Com músicas sem VS ele conta quantas são, em vez de dizer "Tudo pronto". */
    fun summary(items: List<Item>, f: Facts): String {
        val bad = items.count { it.level == Level.BAD }
        val warn = items.count { it.level == Level.WARN }
        return when {
            bad > 0 -> if (bad == 1) "1 ponto para resolver" else "$bad pontos para resolver"
            warn > 0 -> if (warn == 1) "1 ponto para conferir" else "$warn pontos para conferir"
            f.withoutAudio > 0 -> "${f.songs - f.withoutAudio} com VS · ${f.withoutAudio} só Click"
            else -> "Tudo pronto"
        }
    }

    /** Músicas só com Click não são problema: o verde depende apenas dos itens conferidos. */
    fun allOk(items: List<Item>): Boolean = items.all { it.level == Level.OK }

    fun collect(context: Context, band: BandProfile, recordings: List<File>): Facts {
        val (none, missing, weak) = repertoire(band, { File(it).length() > 0L }, { n -> recordings.any { it.name == n && it.exists() } })
        val b = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = b?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = b?.getIntExtra(BatteryManager.EXTRA_SCALE, 0) ?: 0
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        return Facts(band.songs.size, none, missing, weak, context.filesDir.usableSpace, if (level >= 0 && scale > 0) level * 100 / scale else null,
            (b?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) != 0, runCatching { BluetoothNotice.activeDevice(context) }.getOrNull() != null, allowed)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ShowReadySheet(band: BandProfile, recordings: List<File>, onDismiss: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var round by remember { mutableIntStateOf(0) }
    var facts by remember { mutableStateOf<ShowReady.Facts?>(null) }
    LaunchedEffect(round, band) { facts = withContext(Dispatchers.IO) { ShowReady.collect(context, band, recordings) } }
    val items = remember(facts) { facts?.let { ShowReady.evaluate(it) }.orEmpty() }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = CardDark) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 20.dp)
            .navigationBarsPadding(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MixerHeader("PRONTO PARA O SHOW", facts?.let { ShowReady.summary(items, it) } ?: "Conferindo…",
                if (facts == null) TextSecondary else if (ShowReady.allOk(items)) AccentGreen else AccentAmber)
            for (i in items) ReadyRow(i)
            SetlistExportRow(band)
            Text("Só confere: nada aqui bloqueia o app.", color = TextSecondary, fontSize = 11.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TactileButton("Conferir de novo", onClick = { round++ }, height = 48.dp, fontSize = 12, modifier = Modifier.weight(1f))
                TactileButton(if (ShowMode.on) "Desligar Modo show" else "Ligar Modo show", onClick = { ShowMode.set(!ShowMode.on) },
                    active = ShowMode.on, accent = AccentAmber, height = 48.dp, fontSize = 12, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ReadyRow(i: ShowReady.Item) {
    val (mark, color) = when (i.level) {
        ShowReady.Level.OK -> "✓" to AccentGreen
        ShowReady.Level.WARN -> "!" to AccentAmber
        ShowReady.Level.BAD -> "✕" to AccentRed
    }
    val spoken = "${ShowReady.spoken(i.level)}: ${i.title}. ${i.detail}"
    Row(Modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken }, verticalAlignment = Alignment.CenterVertically) {
        Text(mark, color = color, fontSize = 18.sp, fontWeight = FontWeight.Black, modifier = Modifier.width(26.dp))
        Column(Modifier.weight(1f)) {
            Text(i.title, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Text(i.detail, color = TextSecondary, fontSize = 12.sp)
        }
    }
}
