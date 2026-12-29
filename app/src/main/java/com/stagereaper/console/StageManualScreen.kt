package com.stagereaper.console

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Normalizer

// ============================================================================
// MANUAL OFICIAL OFFLINE (Auditoria Geral — Fase 4)
// Fonte única: MANUAL_STAGEREAPER.md na raiz do repositório, copiado para os assets
// no build (app/build.gradle.kts). O leitor interpreta o Markdown em capítulos (##),
// seções (###) e blocos simples, sem rede e sem bibliotecas extras.
// ============================================================================

internal enum class ManualBlockKind { PARAGRAPH, BULLET, NUMBERED, QUOTE, SUBHEADING, TABLE, CODE }

internal data class ManualBlock(
    val kind: ManualBlockKind,
    val text: String = "",
    val marker: String = "",
    val indent: Int = 0,
    val header: List<String> = emptyList(),
    val rows: List<List<String>> = emptyList()
) {
    /** Texto já sem marcações e dobrado (minúsculas, sem acento) para a busca. */
    val searchKey: String by lazy {
        val raw = buildString {
            append(text)
            header.forEach { append(' ').append(it) }
            rows.forEach { r -> r.forEach { append(' ').append(it) } }
        }
        foldForSearch(stripInlineMarkup(raw))
    }
}

internal data class ManualSection(val title: String, val blocks: List<ManualBlock>) {
    val titleKey: String by lazy { foldForSearch(stripInlineMarkup(title)) }
    fun matches(foldedQuery: String): Boolean =
        titleKey.contains(foldedQuery) || blocks.any { it.searchKey.contains(foldedQuery) }
}

internal data class ManualChapter(
    val number: String,
    val title: String,
    val intro: List<ManualBlock>,
    val sections: List<ManualSection>
) {
    val titleKey: String by lazy { foldForSearch(title) }
}

internal data class ManualDocument(
    val title: String,
    val preface: List<ManualBlock>,
    val chapters: List<ManualChapter>,
    val loadError: String? = null
)

internal object StageManual {
    const val ASSET_NAME = "MANUAL_STAGEREAPER.md"

    @Volatile
    private var cached: ManualDocument? = null

    fun load(context: Context): ManualDocument {
        cached?.let { return it }
        val doc = try {
            context.assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { parse(it.readText()) }
        } catch (e: Exception) {
            ManualDocument(
                title = "Manual Oficial do StageReaper",
                preface = emptyList(),
                chapters = emptyList(),
                loadError = "Não foi possível abrir o manual embutido (${e.javaClass.simpleName})."
            )
        }
        if (doc.loadError == null) cached = doc
        return doc
    }

    private val numberedRegex = Regex("^(\\s*)(\\d+)\\.\\s+(.*)$")
    private val bulletRegex = Regex("^(\\s*)[-*]\\s+(.*)$")
    private val chapterRegex = Regex("^(\\d+(?:\\.\\d+)?)\\.?\\s+(.*)$")
    private val tableSeparatorRegex = Regex("^:?-{2,}:?$")

    fun parse(markdown: String): ManualDocument {
        var docTitle = "Manual Oficial do StageReaper"
        val preface = mutableListOf<ManualBlock>()
        val chapters = mutableListOf<ManualChapter>()

        var chNumber = ""
        var chTitle: String? = null
        var chIntro = mutableListOf<ManualBlock>()
        var chSections = mutableListOf<ManualSection>()
        var secTitle: String? = null
        var secBlocks = mutableListOf<ManualBlock>()

        val paragraph = StringBuilder()
        val quote = StringBuilder()
        var tableHeader: List<String>? = null
        val tableRows = mutableListOf<List<String>>()
        var inCode = false
        val code = StringBuilder()

        fun target(): MutableList<ManualBlock> = when {
            secTitle != null -> secBlocks
            chTitle != null -> chIntro
            else -> preface
        }

        fun flushParagraph() {
            if (paragraph.isNotBlank()) target().add(ManualBlock(ManualBlockKind.PARAGRAPH, cleanInline(paragraph.toString().trim())))
            paragraph.setLength(0)
        }

        fun flushQuote() {
            if (quote.isNotBlank()) target().add(ManualBlock(ManualBlockKind.QUOTE, cleanInline(quote.toString().trim())))
            quote.setLength(0)
        }

        fun flushTable() {
            val header = tableHeader
            if (header != null) target().add(ManualBlock(ManualBlockKind.TABLE, header = header, rows = tableRows.toList()))
            tableHeader = null
            tableRows.clear()
        }

        fun flushAll() {
            flushParagraph()
            flushQuote()
            flushTable()
        }

        fun closeSection() {
            flushAll()
            val title = secTitle
            if (title != null) chSections.add(ManualSection(title, secBlocks.toList()))
            secTitle = null
            secBlocks = mutableListOf()
        }

        fun closeChapter() {
            closeSection()
            val title = chTitle
            if (title != null) chapters.add(ManualChapter(chNumber, title, chIntro.toList(), chSections.toList()))
            chTitle = null
            chNumber = ""
            chIntro = mutableListOf()
            chSections = mutableListOf()
        }

        for (raw in markdown.replace("\r\n", "\n").split('\n')) {
            val line = raw.trimEnd()
            val trimmed = line.trimStart()

            if (trimmed.startsWith("```")) {
                if (inCode) {
                    target().add(ManualBlock(ManualBlockKind.CODE, code.toString().trimEnd()))
                    code.setLength(0)
                    inCode = false
                } else {
                    flushAll()
                    inCode = true
                }
                continue
            }
            if (inCode) {
                code.append(raw).append('\n')
                continue
            }

            when {
                trimmed.startsWith("#### ") -> {
                    flushAll()
                    target().add(ManualBlock(ManualBlockKind.SUBHEADING, cleanInline(trimmed.removePrefix("#### ").trim())))
                }
                trimmed.startsWith("### ") -> {
                    closeSection()
                    val title = cleanInline(trimmed.removePrefix("### ").trim())
                    if (chTitle == null) {
                        preface.add(ManualBlock(ManualBlockKind.SUBHEADING, title))
                    } else {
                        secTitle = title
                    }
                }
                trimmed.startsWith("## ") -> {
                    closeChapter()
                    val heading = cleanInline(trimmed.removePrefix("## ").trim())
                    val m = chapterRegex.find(heading)
                    chNumber = m?.groupValues?.get(1) ?: ""
                    chTitle = m?.groupValues?.get(2)?.trim()?.ifBlank { heading } ?: heading
                }
                trimmed.startsWith("# ") -> {
                    flushAll()
                    docTitle = trimmed.removePrefix("# ").trim()
                }
                trimmed.isEmpty() || trimmed == "---" || trimmed == "***" -> flushAll()
                trimmed.startsWith(">") -> {
                    flushParagraph()
                    flushTable()
                    if (quote.isNotEmpty()) quote.append(' ')
                    quote.append(trimmed.removePrefix(">").trim())
                }
                trimmed.startsWith("|") -> {
                    flushParagraph()
                    flushQuote()
                    val cells = splitTableRow(trimmed)
                    when {
                        cells.all { it.isEmpty() || tableSeparatorRegex.matches(it) } -> Unit
                        tableHeader == null -> tableHeader = cells
                        else -> tableRows.add(cells)
                    }
                }
                else -> {
                    val bullet = bulletRegex.find(line)
                    val numbered = numberedRegex.find(line)
                    when {
                        bullet != null -> {
                            flushAll()
                            target().add(
                                ManualBlock(
                                    ManualBlockKind.BULLET,
                                    cleanInline(bullet.groupValues[2].trim()),
                                    indent = (bullet.groupValues[1].length / 2).coerceAtMost(3)
                                )
                            )
                        }
                        numbered != null -> {
                            flushAll()
                            target().add(
                                ManualBlock(
                                    ManualBlockKind.NUMBERED,
                                    cleanInline(numbered.groupValues[3].trim()),
                                    marker = numbered.groupValues[2] + ".",
                                    indent = (numbered.groupValues[1].length / 2).coerceAtMost(3)
                                )
                            )
                        }
                        else -> {
                            flushQuote()
                            flushTable()
                            if (paragraph.isNotEmpty()) paragraph.append(' ')
                            paragraph.append(trimmed)
                        }
                    }
                }
            }
        }
        if (inCode && code.isNotEmpty()) target().add(ManualBlock(ManualBlockKind.CODE, code.toString().trimEnd()))
        closeChapter()
        flushAll()
        return ManualDocument(docTitle, preface.toList(), chapters.toList())
    }
}

// --------------------------------------------------------------------------
// Texto: marcações inline (**negrito** e `código`) + busca sem acento
// --------------------------------------------------------------------------

/** Dobra 1:1 (mesmo comprimento): minúscula e sem acento, para casar "audio" com "Áudio". */
internal fun foldForSearch(text: String): String {
    val sb = StringBuilder(text.length)
    for (c in text) {
        val base = if (c.code < 128) c else Normalizer.normalize(c.toString(), Normalizer.Form.NFD).firstOrNull() ?: c
        sb.append(base.lowercaseChar())
    }
    return sb.toString()
}

private val escapeRegex = Regex("""\\([\\`*_<>|\[\]#])""")
private val linkRegex = Regex("""\[([^\]]+)\]\([^)\s]+\)""")
private val italicRegex = Regex("""(?<![*\\])\*(?=[^\s*])([^*]*[^\s*])\*(?!\*)""")

/**
 * v7.8a-2 — Markdown que o leitor não desenha vira texto limpo: `*itálico*`, `\<nome\>` e `[texto](link)` apareciam com os
 * sinais na tela. O que está entre crases não muda; negrito e código seguem com o [manualInlineText].
 */
internal fun cleanInline(text: String): String = text.split('`').mapIndexed { i, part ->
    if (i % 2 == 1) part
    else escapeRegex.replace(italicRegex.replace(linkRegex.replace(part, "$1"), "$1"), "$1")
}.joinToString("`")

/** Células de uma linha de tabela: `|` dentro de crases (ex.: o botão `|◄`) ou escapado não separa coluna. */
internal fun splitTableRow(row: String): List<String> {
    val cells = mutableListOf(StringBuilder())
    var inCode = false
    val line = row.trim().removePrefix("|").removeSuffix("|")
    line.forEachIndexed { i, c ->
        if (c == '`') inCode = !inCode
        if (c == '|' && !inCode && line.getOrNull(i - 1) != '\\') cells.add(StringBuilder()) else cells.last().append(c)
    }
    return cells.map { cleanInline(it.toString().trim()) }
}

internal fun stripInlineMarkup(text: String): String = text.replace("**", "").replace("`", "")

private fun manualInlineText(
    text: String,
    foldedQuery: String,
    baseColor: Color,
    boldColor: Color,
    codeColor: Color,
    codeBg: Color,
    highlightBg: Color
): AnnotatedString {
    val plain = StringBuilder(text.length)
    val styles = mutableListOf<Triple<Int, Int, SpanStyle>>()
    var i = 0
    var boldStart = -1
    while (i < text.length) {
        when {
            text.startsWith("**", i) -> {
                if (boldStart < 0) {
                    boldStart = plain.length
                } else {
                    styles.add(Triple(boldStart, plain.length, SpanStyle(fontWeight = FontWeight.Bold, color = boldColor)))
                    boldStart = -1
                }
                i += 2
            }
            text[i] == '`' -> {
                val close = text.indexOf('`', i + 1)
                if (close > i) {
                    val start = plain.length
                    plain.append(text, i + 1, close)
                    styles.add(
                        Triple(
                            start,
                            plain.length,
                            SpanStyle(fontFamily = FontFamily.Monospace, color = codeColor, background = codeBg)
                        )
                    )
                    i = close + 1
                } else {
                    plain.append('`')
                    i++
                }
            }
            else -> {
                plain.append(text[i])
                i++
            }
        }
    }
    val display = plain.toString()
    return buildAnnotatedString {
        append(display)
        addStyle(SpanStyle(color = baseColor), 0, display.length)
        styles.forEach { (s, e, st) -> if (e > s) addStyle(st, s, e) }
        if (foldedQuery.isNotEmpty()) {
            val folded = foldForSearch(display)
            var from = 0
            while (true) {
                val hit = folded.indexOf(foldedQuery, from)
                if (hit < 0) break
                addStyle(
                    SpanStyle(background = highlightBg, color = Color.Black, fontWeight = FontWeight.Bold),
                    hit,
                    hit + foldedQuery.length
                )
                from = hit + foldedQuery.length
            }
        }
    }
}

// --------------------------------------------------------------------------
// UI
// --------------------------------------------------------------------------

/** Card de destaque no Perfil que abre o manual. */
@Composable
internal fun ManualEntryCard(onOpen: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = onOpen,
        shape = stageShape(12.dp),
        color = AccentCyan.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.7f)),
        interactionSource = interaction,
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction, pressedScale = 0.97f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(AccentCyan.copy(alpha = 0.18f), stageShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.MenuBook,
                    contentDescription = null,
                    tint = AccentCyan,
                    modifier = Modifier.size(22.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Manual Oficial do StageReaper",
                    color = TextPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(
                    text = "Guia offline: palco, roteamento L/R, as 7 abas, tela de bloqueio e solução de problemas",
                    color = TextSecondary,
                    fontSize = 11.sp,
                    lineHeight = 14.sp
                )
            }
            Text(text = "ABRIR", color = AccentCyan, fontWeight = FontWeight.Bold, fontSize = 11.sp)
        }
    }
}

/** Atalhos da busca: assuntos do manual atual (o StageV78LockScreenTest confere que todos acham algum trecho). */
internal val ManualQuickSearches = listOf(
    "Interface USB", "Mesa", "Click", "Tela de bloqueio", "Setlist", "Spotify", "Estúdio", "Transcrição", "Stems", "Auto-Sync", "Tempo 1",
    "Afinador", "WAV", "Latência", "In-Ear", "Gaveta de Palco", "Backup", "Token"
)

/** Leitor do manual em tela cheia: busca rápida, capítulos recolhíveis e cores da skin ativa. */
@Composable
internal fun StageManualDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val document by produceState<ManualDocument?>(initialValue = null) {
        value = withContext(Dispatchers.IO) { StageManual.load(context.applicationContext) }
    }
    var query by rememberSaveable { mutableStateOf("") }
    val expanded = remember { mutableStateMapOf<Int, Boolean>() }
    val listState = rememberLazyListState()

    val foldedQuery = foldForSearch(query.trim()).takeIf { it.length >= 2 } ?: ""

    LaunchedEffect(foldedQuery) {
        if (listState.firstVisibleItemIndex > 0) listState.scrollToItem(0)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(stageBackgroundBrush())
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Cabeçalho
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CardDark)
                        .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.MenuBook,
                        contentDescription = null,
                        tint = AccentCyan,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "MANUAL OFICIAL",
                            color = AccentCyan,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            letterSpacing = 1.5.sp
                        )
                        Text(
                            text = "StageReaper Console • consulta offline",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            maxLines = 1
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Fechar manual", tint = TextPrimary)
                    }
                }

                // Busca rápida
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CardDark)
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        placeholder = {
                            Text("Buscar no manual (ex.: Interface USB, Click, WAV)", color = TextSecondary.copy(alpha = 0.7f), fontSize = 13.sp)
                        },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = AccentCyan) },
                        trailingIcon = {
                            if (query.isNotEmpty()) {
                                IconButton(onClick = { query = "" }) {
                                    Icon(Icons.Filled.Close, contentDescription = "Limpar busca", tint = TextSecondary)
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = AccentCyan,
                            unfocusedBorderColor = BorderSubtle,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary,
                            cursorColor = AccentCyan,
                            focusedContainerColor = CardElevated,
                            unfocusedContainerColor = CardElevated
                        ),
                        shape = stageShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ManualQuickSearches.forEach { term ->
                            val active = foldForSearch(term) == foldedQuery
                            Surface(
                                onClick = { query = if (active) "" else term },
                                shape = stageShape(8.dp),
                                color = if (active) AccentCyan else CardElevated,
                                border = BorderStroke(1.dp, if (active) AccentCyan else BorderSubtle)
                            ) {
                                Text(
                                    text = term,
                                    color = if (active) Color.Black else TextPrimary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = BorderSubtle)

                val doc = document
                when {
                    doc == null -> ManualCenteredMessage("Abrindo manual…")
                    doc.loadError != null -> ManualCenteredMessage(doc.loadError)
                    else -> {
                        val results = remember(doc, foldedQuery) { filterManual(doc, foldedQuery) }
                        LazyColumn(
                            state = listState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (foldedQuery.isEmpty()) {
                                item(key = "preface") { ManualPreface(doc) }
                            } else {
                                item(key = "summary") {
                                    val count = results.sumOf { it.sections.size + (if (it.showIntro) 1 else 0) }
                                    Text(
                                        text = if (results.isEmpty()) {
                                            "Nada encontrado para \"${query.trim()}\". Tente outra palavra."
                                        } else {
                                            "$count trecho(s) em ${results.size} capítulo(s) para \"${query.trim()}\""
                                        },
                                        color = if (results.isEmpty()) AccentAmber else TextSecondary,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                }
                            }
                            items(results, key = { "ch_${it.index}" }) { result ->
                                val isOpen = foldedQuery.isNotEmpty() || expanded[result.index] == true
                                ManualChapterCard(
                                    chapter = result.chapter,
                                    showIntro = result.showIntro,
                                    sections = result.sections,
                                    expanded = isOpen,
                                    searching = foldedQuery.isNotEmpty(),
                                    foldedQuery = foldedQuery,
                                    onToggle = {
                                        if (foldedQuery.isEmpty()) expanded[result.index] = !(expanded[result.index] ?: false)
                                    }
                                )
                            }
                            item(key = "footer") {
                                Text(
                                    text = "StageReaper Console • Manual embutido (funciona sem internet)",
                                    color = TextSecondary.copy(alpha = 0.7f),
                                    fontSize = 10.sp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 12.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private data class ManualChapterResult(
    val index: Int,
    val chapter: ManualChapter,
    val showIntro: Boolean,
    val sections: List<ManualSection>
)

private fun filterManual(doc: ManualDocument, foldedQuery: String): List<ManualChapterResult> {
    if (foldedQuery.isEmpty()) {
        return doc.chapters.mapIndexed { i, ch -> ManualChapterResult(i, ch, true, ch.sections) }
    }
    return doc.chapters.mapIndexedNotNull { i, ch ->
        if (ch.titleKey.contains(foldedQuery)) {
            ManualChapterResult(i, ch, true, ch.sections)
        } else {
            val introHit = ch.intro.any { it.searchKey.contains(foldedQuery) }
            val hits = ch.sections.filter { it.matches(foldedQuery) }
            if (introHit || hits.isNotEmpty()) ManualChapterResult(i, ch, introHit, hits) else null
        }
    }
}

@Composable
private fun ManualCenteredMessage(text: String) {
    Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Text(text = text, color = TextSecondary, fontSize = 13.sp)
    }
}

@Composable
private fun ManualPreface(doc: ManualDocument) {
    Surface(
        shape = stageShape(14.dp),
        color = CardDark,
        border = BorderStroke(1.dp, BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = doc.title,
                color = AccentCyan,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                lineHeight = 22.sp
            )
            doc.preface.forEach { ManualBlockView(it, "") }
            Text(
                text = "Toque num capítulo para abrir. Use a busca para achar um botão ou assunto em qualquer aba.",
                color = TextSecondary,
                fontSize = 11.sp,
                lineHeight = 15.sp
            )
        }
    }
}

@Composable
private fun ManualChapterCard(
    chapter: ManualChapter,
    showIntro: Boolean,
    sections: List<ManualSection>,
    expanded: Boolean,
    searching: Boolean,
    foldedQuery: String,
    onToggle: () -> Unit
) {
    val arrowRotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 300f),
        label = "manualArrow"
    )
    Surface(
        shape = stageShape(14.dp),
        color = CardDark,
        border = BorderStroke(1.dp, if (expanded) AccentCyan.copy(alpha = 0.55f) else BorderSubtle),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Surface(
                onClick = onToggle,
                enabled = !searching,
                color = Color.Transparent,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (chapter.number.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .background(
                                    if (expanded) AccentCyan else CardElevated,
                                    stageShape(8.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = chapter.number,
                                color = if (expanded) Color.Black else AccentCyan,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                    Text(
                        text = manualInlineText(
                            chapter.title, foldedQuery, TextPrimary, TextPrimary, AccentGreen,
                            CardElevated, AccentAmber
                        ),
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        modifier = Modifier.weight(1f)
                    )
                    if (!searching) {
                        Icon(
                            imageVector = Icons.Filled.KeyboardArrowDown,
                            contentDescription = if (expanded) "Recolher" else "Expandir",
                            tint = TextSecondary,
                            modifier = Modifier.rotate(arrowRotation)
                        )
                    }
                }
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = 400f)) + fadeIn(),
                exit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = 500f)) + fadeOut()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HorizontalDivider(color = BorderSubtle)
                    if (showIntro) chapter.intro.forEach { ManualBlockView(it, foldedQuery) }
                    sections.forEach { section ->
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(width = 3.dp, height = 16.dp)
                                    .background(AccentCyan, stageShape(2.dp))
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = manualInlineText(
                                    section.title, foldedQuery, AccentCyan, AccentCyan, AccentGreen,
                                    CardElevated, AccentAmber
                                ),
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                lineHeight = 18.sp
                            )
                        }
                        section.blocks.forEach { ManualBlockView(it, foldedQuery) }
                    }
                }
            }
        }
    }
}

@Composable
private fun ManualBlockView(block: ManualBlock, foldedQuery: String) {
    @Composable
    fun styled(text: String, color: Color = TextPrimary): AnnotatedString =
        manualInlineText(text, foldedQuery, color, TextPrimary, AccentGreen, CardElevated, AccentAmber)

    when (block.kind) {
        ManualBlockKind.PARAGRAPH -> Text(
            text = styled(block.text, TextPrimary.copy(alpha = 0.92f)),
            fontSize = 13.sp,
            lineHeight = 19.sp
        )
        ManualBlockKind.SUBHEADING -> Text(
            text = styled(block.text, AccentGreen),
            fontWeight = FontWeight.Bold,
            fontSize = 13.sp,
            lineHeight = 18.sp
        )
        ManualBlockKind.BULLET, ManualBlockKind.NUMBERED -> Row(
            modifier = Modifier.padding(start = (block.indent * 14).dp)
        ) {
            Text(
                text = if (block.kind == ManualBlockKind.BULLET) "•" else block.marker,
                color = AccentCyan,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.widthIn(min = if (block.kind == ManualBlockKind.BULLET) 14.dp else 22.dp)
            )
            Text(
                text = styled(block.text, TextPrimary.copy(alpha = 0.92f)),
                fontSize = 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.weight(1f)
            )
        }
        ManualBlockKind.QUOTE -> Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(AccentAmber.copy(alpha = 0.10f), stageShape(8.dp))
                .padding(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(width = 3.dp, height = 18.dp)
                    .background(AccentAmber, stageShape(2.dp))
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = styled(block.text, TextPrimary),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                modifier = Modifier.weight(1f)
            )
        }
        ManualBlockKind.CODE -> Text(
            text = block.text,
            color = AccentGreen,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            modifier = Modifier
                .fillMaxWidth()
                .background(CardElevated, stageShape(8.dp))
                .padding(10.dp)
        )
        ManualBlockKind.TABLE -> ManualTableView(block, foldedQuery)
    }
}

/** Tabelas curtas viram grade; tabelas largas viram fichas (legíveis na largura do celular em pé). */
@Composable
private fun ManualTableView(block: ManualBlock, foldedQuery: String) {
    val header = block.header
    val compact = header.size <= 3
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CardElevated.copy(alpha = 0.6f), stageShape(10.dp))
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (compact) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                header.forEach { h ->
                    Text(
                        text = manualInlineText(h, foldedQuery, AccentCyan, AccentCyan, AccentGreen, CardElevated, AccentAmber),
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            block.rows.forEach { row ->
                HorizontalDivider(color = BorderSubtle.copy(alpha = 0.6f))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    header.indices.forEach { c ->
                        Text(
                            text = manualInlineText(
                                row.getOrElse(c) { "" }, foldedQuery, TextPrimary.copy(alpha = 0.92f),
                                TextPrimary, AccentGreen, CardDark, AccentAmber
                            ),
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        } else {
            block.rows.forEachIndexed { r, row ->
                if (r > 0) HorizontalDivider(color = BorderSubtle.copy(alpha = 0.6f))
                Text(
                    text = manualInlineText(
                        row.getOrElse(0) { "" }, foldedQuery, AccentCyan, AccentCyan, AccentGreen, CardDark, AccentAmber
                    ),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
                for (c in 1 until header.size) {
                    val value = row.getOrElse(c) { "" }
                    if (value.isBlank()) continue
                    Row {
                        Text(
                            text = stripInlineMarkup(header[c]) + ": ",
                            color = TextSecondary,
                            fontSize = 11.sp,
                            lineHeight = 16.sp
                        )
                        Text(
                            text = manualInlineText(
                                value, foldedQuery, TextPrimary.copy(alpha = 0.92f), TextPrimary, AccentGreen,
                                CardDark, AccentAmber
                            ),
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}
