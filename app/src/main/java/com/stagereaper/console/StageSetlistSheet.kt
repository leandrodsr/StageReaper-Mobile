package com.stagereaper.console

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * v7.9 — Setlist em folha de palco (PDF A4 e texto). O conteúdo e a paginação são Kotlin puro (testados na JVM); só o
 * desenho usa o `PdfDocument` do Android. Campo vazio some: nada de BPM, tom ou duração inventados.
 */
internal object SetlistSheet {
    const val PAGE_W = 595
    const val PAGE_H = 842
    const val MARGIN = 36f
    const val INDENT = 40f
    const val TITLE = 20f
    const val META = 12f
    const val NOTE = 13f
    private const val HEAD = 22f
    private const val SMALL = 9f
    private const val ROW_GAP = 12f
    private const val FOOTER = 26f

    class Song(val number: String, val title: String, val meta: String, val note: String)
    class Line(val x: Float, val y: Float, val text: String, val size: Float, val bold: Boolean)
    class Page(val lines: List<Line>)

    /** Largura de um texto em pontos (Paint no aparelho; estimativa nos testes). */
    fun interface Measure { fun width(text: String, size: Float, bold: Boolean): Float }

    private fun clean(s: String) = s.replace(Regex("\\s+"), " ").trim()

    fun duration(sec: Float): String? {
        if (!sec.isFinite() || sec < 1f) return null
        val s = Math.round(sec)
        return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) else String.format(Locale.US, "%d:%02d", s / 60, s % 60)
    }

    fun songs(band: BandProfile): List<Song> {
        val lib = band.vsLibrary.associateBy { it.id }
        val digits = maxOf(2, band.songs.size.toString().length)
        return band.songs.mapIndexed { i, s ->
            val vs = s.vsTrackId?.let { lib[it] }
            val meta = listOf(clean(s.artist), s.displayBpm(vs)?.let { "${Math.round(it)} BPM" }.orEmpty(), s.timeSignature.trim(), clean(s.musicalKey),
                vs?.let { duration(it.durationSec) }.orEmpty(), if (vs != null) "Pronta" else "Sem VS")
            Song((i + 1).toString().padStart(digits, '0'), clean(s.title).ifEmpty { "Sem título" }, meta.filter { it.isNotEmpty() }.joinToString(" • "), clean(s.note))
        }
    }

    fun heading(band: BandProfile): String = "SETLIST • " + clean(band.name).ifEmpty { "Sem nome" }.uppercase()

    fun subheading(band: BandProfile, date: String): String {
        val n = band.songs.size
        return listOf(if (n == 1) "1 música" else "$n músicas", if (n == 0) "" else SetlistPlan.summary(SetlistPlan.totals(band)), date)
            .filter { it.isNotEmpty() }.joinToString(" • ")
    }

    fun text(band: BandProfile, date: String): String = buildString {
        append(heading(band)).append('\n').append(subheading(band, date)).append('\n')
        for (s in songs(band)) {
            append('\n').append(s.number).append(". ").append(s.title).append('\n').append("    ").append(s.meta).append('\n')
            if (s.note.isNotEmpty()) append("    Nota: ").append(s.note).append('\n')
        }
    }

    /** Quebra em até [maxLines]; palavra maior que a linha é cortada no meio e a sobra final vira "…". */
    fun wrap(text: String, size: Float, bold: Boolean, max: Float, maxLines: Int, m: Measure): List<String> {
        val out = ArrayList<String>()
        var rest = text
        while (rest.isNotEmpty() && out.size < maxLines) {
            if (m.width(rest, size, bold) <= max) { out.add(rest); return out }
            if (out.size == maxLines - 1) { out.add(ellipsize(rest, size, bold, max, m)); return out }
            var end = fit(rest, size, bold, max, m)
            val space = rest.lastIndexOf(' ', end)
            if (space > 0) end = space
            out.add(rest.substring(0, end).trimEnd())
            rest = rest.substring(end).trimStart()
        }
        return out
    }

    /** Quantos caracteres cabem (mínimo 1, sem partir um emoji ao meio). */
    private fun fit(s: String, size: Float, bold: Boolean, max: Float, m: Measure): Int {
        var lo = 1
        var hi = s.length
        while (lo < hi) { val mid = (lo + hi + 1) / 2; if (m.width(s.substring(0, mid), size, bold) <= max) lo = mid else hi = mid - 1 }
        return if (lo > 1 && Character.isHighSurrogate(s[lo - 1])) lo - 1 else lo
    }

    private fun ellipsize(s: String, size: Float, bold: Boolean, max: Float, m: Measure): String =
        s.substring(0, fit(s, size, bold, max - m.width("…", size, bold), m)).trimEnd() + "…"

    /** Uma música nunca é partida entre duas folhas. */
    fun pages(band: BandProfile, date: String, m: Measure): List<Page> {
        val width = PAGE_W - 2 * MARGIN
        val bottom = PAGE_H - MARGIN - FOOTER
        val done = ArrayList<List<Line>>()
        var cur = ArrayList<Line>()
        var y = MARGIN
        for (h in wrap(heading(band), HEAD, true, width, 2, m)) { y += HEAD * 1.2f; cur.add(Line(MARGIN, y, h, HEAD, true)) }
        y += META * 1.6f
        cur.add(Line(MARGIN, y, wrap(subheading(band, date), META, false, width, 1, m).first(), META, false))
        y += ROW_GAP
        for (s in songs(band)) {
            val w = width - INDENT
            val title = wrap(s.title, TITLE, true, w, 2, m)
            val meta = wrap(s.meta, META, false, w, 1, m)
            val note = if (s.note.isEmpty()) emptyList() else wrap("Nota: " + s.note, NOTE, true, w, 2, m)
            val need = title.size * TITLE * 1.2f + meta.size * META * 1.4f + note.size * NOTE * 1.35f
            if (y + need > bottom) {
                done.add(cur)
                cur = arrayListOf(Line(MARGIN, MARGIN + META, wrap(heading(band) + " (continuação)", META, true, width, 1, m).first(), META, true))
                y = MARGIN + META + ROW_GAP
            }
            title.forEachIndexed { i, t ->
                y += TITLE * 1.2f
                if (i == 0) cur.add(Line(MARGIN, y, s.number, TITLE, true))
                cur.add(Line(MARGIN + INDENT, y, t, TITLE, true))
            }
            for (t in meta) { y += META * 1.4f; cur.add(Line(MARGIN + INDENT, y, t, META, false)) }
            for (t in note) { y += NOTE * 1.35f; cur.add(Line(MARGIN + INDENT, y, t, NOTE, true)) }
            y += ROW_GAP
        }
        done.add(cur)
        return done.mapIndexed { i, l -> Page(l + Line(MARGIN, PAGE_H - MARGIN, "StageReaper • folha ${i + 1} de ${done.size}", SMALL, false)) }
    }

    fun fileName(bandName: String): String {
        val safe = clean(bandName.map { if (it.code < 32 || it in "\\/:*?\"<>|") ' ' else it }.joinToString("")).trim('.', ' ').take(60).trim()
        return if (safe.isEmpty()) "Setlist.pdf" else "Setlist - $safe.pdf"
    }
}

/** Desenho do PDF e compartilhamento pelo FileProvider que o app já usa. */
internal object SetlistSheetShare {
    private const val DIR = "setlist_pdf"

    private fun today(): String = SimpleDateFormat("dd/MM/yyyy", Locale.forLanguageTag("pt-BR")).format(Date())

    private fun paint(size: Float, bold: Boolean) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
    }

    private fun writePdf(context: Context, band: BandProfile): File {
        val dir = File(context.cacheDir, DIR).apply { deleteRecursively(); mkdirs() }
        val file = File(dir, SetlistSheet.fileName(band.name))
        val pages = SetlistSheet.pages(band, today()) { t, size, bold -> paint(size, bold).measureText(t) }
        val doc = PdfDocument()
        try {
            pages.forEachIndexed { i, p ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(SetlistSheet.PAGE_W, SetlistSheet.PAGE_H, i + 1).create())
                for (l in p.lines) page.canvas.drawText(l.text, l.x, l.y, paint(l.size, l.bold))
                doc.finishPage(page)
            }
            file.outputStream().use { doc.writeTo(it) }
        } finally {
            doc.close()
        }
        return file
    }

    /** Falha (disco cheio, sem app para receber) vira aviso, nunca queda do app. */
    suspend fun sharePdf(context: Context, band: BandProfile) {
        runCatching {
            val file = withContext(Dispatchers.IO) { writePdf(context, band) }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, file.nameWithoutExtension)
                clipData = ClipData.newRawUri(file.name, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "Compartilhar Setlist em PDF"))
        }.onFailure { failed(context) }
    }

    fun shareText(context: Context, band: BandProfile) {
        runCatching {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, "Setlist - ${band.name}")
                putExtra(Intent.EXTRA_TEXT, SetlistSheet.text(band, today()))
            }
            context.startActivity(Intent.createChooser(send, "Compartilhar Setlist em texto"))
        }.onFailure { failed(context) }
    }

    private fun failed(context: Context) =
        Toast.makeText(context, "Não foi possível gerar o Setlist para compartilhar.", Toast.LENGTH_SHORT).show()
}

/** Última linha da lista: leva o Setlist inteiro (não só o filtro da busca) em PDF ou texto. */
@Composable
internal fun SetlistExportRow(band: BandProfile) {
    if (band.songs.isEmpty()) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TactileButton(if (busy) "Gerando…" else "Setlist em PDF", onClick = {
            busy = true
            scope.launch { try { SetlistSheetShare.sharePdf(context, band) } finally { busy = false } }
        }, enabled = !busy, height = 48.dp, fontSize = 12, modifier = Modifier.weight(1f).semantics { contentDescription = "Compartilhar o Setlist em PDF" })
        TactileButton("Setlist em texto", onClick = { SetlistSheetShare.shareText(context, band) }, height = 48.dp, fontSize = 12,
            modifier = Modifier.weight(1f).semantics { contentDescription = "Compartilhar o Setlist em texto" })
    }
}
