package com.stagereaper.console

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/*
 * v7.4 — relatório da transcrição com nome da música, data/hora e perfil; salvo em `tx_report.txt` junto ao cache
 * bruto, com Copiar / Compartilhar (texto puro) e "Ver relatório da transcrição" no menu ⋯ do Estúdio. Trocar o perfil
 * no painel de calibração reescreve só o bloco "Pós-processamento". Arquivo isolado (dex-guard: StudioPanelsKt 118/120).
 */

/** Relatório salvo: cabeçalho + linhas da transcrição + bloco do pós-processamento (substituível). */
class TxReport(val title: String, val artist: String, val atMs: Long, val profile: String, val lines: List<String>, val post: List<String>) {
    val dateLabel: String get() = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("pt-BR")).format(Date(atMs))

    /** Linha do relatório como texto: aviso âmbar/vermelho vira "Aviso:" / "Atenção:" legível. */
    fun exportLine(line: String): String {
        val (alert, text) = StudioTranscriber.TxAlert.parse(line)
        return when (alert) {
            MuBudget.Alert.RED -> "Atenção: $text"
            MuBudget.Alert.AMBER -> "Aviso: $text"
            null -> text.replace("\u0001", "")
        }
    }

    /** Texto formatado (o mesmo do arquivo, de Copiar e de Compartilhar). */
    fun toText(): String = buildString {
        append("StageReaper — Relatório da transcrição\n")
        append("Música: ").append(title.ifBlank { "(sem nome)" })
        if (artist.isNotBlank()) append(" — ").append(artist)
        append('\n')
        append("Data: ").append(dateLabel).append('\n')
        append("Perfil: ").append(profile).append('\n')
        append('\n')
        // V7.5 (S25 G5): sem os marcadores internos do aviso do topo (\u0001red\u0001 / \u0001amber\u0001) no texto
        for (raw in lines) {
            val l = exportLine(raw)
            append(if (l.trimStart().startsWith("·")) "    ${l.trimStart()}" else "• $l").append('\n')
        }
        if (post.isNotEmpty()) {
            append('\n').append(POST_HEADER).append('\n')
            for (l in post) append("• ").append(exportLine(l)).append('\n')
        }
    }

    companion object {
        const val POST_HEADER = "Pós-processamento (última regeneração):"

        /** Lê o texto do arquivo de volta (o formato é o de [toText]). */
        fun parse(text: String): TxReport? {
            val ls = text.lines()
            if (ls.isEmpty() || !ls[0].startsWith("StageReaper")) return null
            fun field(p: String) = ls.firstOrNull { it.startsWith(p) }?.removePrefix(p)?.trim().orEmpty()
            val music = field("Música:")
            val title = music.substringBefore(" — ")
            val artist = if (" — " in music) music.substringAfter(" — ") else ""
            val at = runCatching { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("pt-BR")).parse(field("Data:"))?.time }.getOrNull() ?: 0L
            val postIdx = ls.indexOf(POST_HEADER)
            val body = (if (postIdx >= 0) ls.subList(5, postIdx) else ls.drop(5)).filter { it.isNotBlank() }
                .map { if (it.startsWith("• ")) it.removePrefix("• ") else it.trimStart().let { s -> "  $s" } }
            val post = if (postIdx >= 0) ls.drop(postIdx + 1).filter { it.isNotBlank() }.map { it.removePrefix("• ") } else emptyList()
            return TxReport(title, artist, at, field("Perfil:"), body, post)
        }
    }
}

object TxReportFile {
    const val FILE = "tx_report.txt"

    fun file(context: Context, songId: String): File? = ScoreStorage.songDir(context, songId)?.let { File(it, FILE) }

    fun save(context: Context, songId: String, r: TxReport) {
        val f = file(context, songId) ?: return
        f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(r.toText(), Charsets.UTF_8)
        if (!tmp.renameTo(f)) { f.delete(); tmp.renameTo(f) }
    }

    fun load(context: Context, songId: String): TxReport? =
        file(context, songId)?.takeIf { it.isFile }?.let { runCatching { TxReport.parse(it.readText(Charsets.UTF_8)) }.getOrNull() }

    /** v7.5.1: "Refazer grade da partitura" — acrescenta as linhas e grava o título completo da faixa. */
    fun addLines(context: Context, songId: String, title: String, lines: List<String>) {
        val r = load(context, songId)
        val next = if (r == null) TxReport(title, "", System.currentTimeMillis(), "", lines, emptyList())
        else TxReport(title.ifBlank { r.title }, r.artist, r.atMs, r.profile, r.lines + lines, r.post)
        runCatching { save(context, songId, next) }
    }

    /** Troca de perfil no painel: novo perfil + bloco de pós-processamento; as linhas da transcrição ficam. */
    fun updatePost(context: Context, songId: String, profile: String, post: List<String>) {
        val r = load(context, songId) ?: return
        runCatching { save(context, songId, TxReport(r.title, r.artist, r.atMs, profile, r.lines, post)) }
    }
}

/** Copiar para a área de transferência e Compartilhar (ACTION_SEND, text/plain). */
internal object ReportShare {
    fun copy(context: Context, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText("Relatório da transcrição", text))
    }

    fun share(context: Context, subject: String, text: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(send, "Compartilhar relatório").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(chooser) }
    }
}

/** Estado do diálogo "Ver relatório da transcrição" (fora do StudioTabModel/StudioPanels). */
internal class StudioReportController(private val context: Context, private val songId: String) {
    var report by mutableStateOf<TxReport?>(null)
        private set
    var visible by mutableStateOf(false)
        private set

    fun open() { report = TxReportFile.load(context, songId); visible = true }
    fun close() { visible = false }
}

/** Topo da tela "Transcrição pronta": música, data/hora, perfil e os botões Copiar / Compartilhar. */
@Composable
internal fun StudioReportHeader(songId: String, finished: Boolean) {
    val context = LocalContext.current
    val report = remember(songId, finished) { if (finished) TxReportFile.load(context, songId) else null }
    Text("Transcrição pronta", color = AccentGreen, fontWeight = FontWeight.Bold, fontSize = 14.sp)
    if (report == null) return
    ReportMeta(report)
    ReportButtons(report)
}

@Composable
private fun ReportMeta(r: TxReport) {
    Text(r.title.ifBlank { "(sem nome)" } + if (r.artist.isNotBlank()) " — ${r.artist}" else "",
        color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    Text("${r.dateLabel} · Perfil: ${r.profile}", color = TextSecondary, fontSize = 11.sp)
}

@Composable
private fun ReportButtons(r: TxReport) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { ReportShare.copy(context, r.toText()); copied = true }) {
            Text(if (copied) "Copiado ✓" else "Copiar", color = AccentCyan, fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = { ReportShare.share(context, "Transcrição — ${r.title}", r.toText()) }) {
            Text("Compartilhar", color = AccentCyan, fontWeight = FontWeight.Bold)
        }
    }
}

/** Menu ⋯ → "Ver relatório da transcrição". */
@Composable
internal fun StudioReportDialog(c: StudioReportController) {
    Dialog(onDismissRequest = { c.close() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(color = CardDark, shape = stageShape(16.dp), border = BorderStroke(1.dp, BorderSubtle),
            modifier = Modifier.padding(14.dp).fillMaxWidth().heightIn(max = 720.dp)) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Relatório da transcrição", color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                ReportDialogBody(c.report)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { c.close() }) { Text("Fechar", color = TextSecondary) }
                }
            }
        }
    }
}

@Composable
private fun ReportDialogBody(r: TxReport?) {
    if (r == null) {
        Text("Nenhum relatório salvo para esta música (transcrita antes da v7.4 ou importada).", color = AccentAmber, fontSize = 12.sp)
        return
    }
    ReportMeta(r)
    ReportButtons(r)
    Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        for (l in r.lines) Text(if (l.startsWith("  ")) "    ${l.trim()}" else "• $l", color = TextSecondary, fontSize = 12.sp)
        if (r.post.isNotEmpty()) {
            Text(TxReport.POST_HEADER, color = TextPrimary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            for (l in r.post) Text("• $l", color = TextSecondary, fontSize = 12.sp)
        }
    }
}
