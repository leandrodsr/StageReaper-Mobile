package com.stagereaper.console

import java.util.Calendar
import java.util.Locale

/**
 * v7.8e — nome das gravações. O arquivo continua `StageRec_AAAAMMDD_HHMMSS.wav` (é a identidade usada pelo vínculo com a
 * música, pelo reparo e pelo Backup) e nunca é renomeado; o que muda e pode ser editado à vontade é o nome de exibição,
 * em [RecordingMetadata.customTitle].
 */
internal object RecNames {
    private val LEGACY = Regex("^StageRec_(\\d{4})(\\d{2})(\\d{2})_(\\d{2})(\\d{2})\\d{2}(?:_parte(\\d+))?$")
    private val INVALID = Regex("[/\\\\:*?\"<>|\\p{Cntrl}]+")
    private const val MAX_FILE_CHARS = 100

    /** "Thriller — YMCA (29/12 11h30)"; sem música ativa, "Gravação (29/12 11h30)". */
    fun auto(band: String?, song: String?, at: Calendar): String {
        val name = song?.trim().orEmpty()
        val head = if (name.isEmpty()) "Gravação" else listOf(band?.trim().orEmpty(), name).filter { it.isNotEmpty() }.joinToString(" — ")
        return head + String.format(Locale.US, " (%02d/%02d %02dh%02d)", at.get(Calendar.DAY_OF_MONTH), at.get(Calendar.MONTH) + 1,
            at.get(Calendar.HOUR_OF_DAY), at.get(Calendar.MINUTE))
    }

    /** Duas gravações no mesmo minuto: "… (2)". */
    fun unique(name: String, taken: Collection<String>): String {
        val used = taken.map { it.lowercase() }.toSet()
        if (name.lowercase() !in used) return name
        return generateSequence(2) { it + 1 }.map { "$name ($it)" }.first { it.lowercase() !in used }
    }

    /** "StageRec_20261218_220603" → "18/12/2026 · 22:06"; null se o nome não é o automático antigo. */
    fun legacy(baseName: String): String? {
        val (y, mo, d, h, mi, part) = LEGACY.find(baseName)?.destructured ?: return null
        return "$d/$mo/$y · $h:$mi" + if (part.isEmpty()) "" else " · parte $part"
    }

    /** O nome na tela. Versões antigas gravavam o próprio nome do arquivo como título ao salvar: também sai legível. */
    fun display(fileName: String, customTitle: String?): String {
        val base = fileName.substringBeforeLast('.')
        val title = customTitle?.trim().orEmpty().ifEmpty { base }
        return legacy(title) ?: title
    }

    fun display(fileName: String, metas: List<RecordingMetadata>): String =
        display(fileName, metas.firstOrNull { it.fileName == fileName }?.customTitle)

    /** O nome já diz o dia? (então a linha de detalhes não repete a data) */
    fun hasDate(title: String): Boolean = Regex("\\d{2}/\\d{2}").containsMatchIn(title)

    /** Nome de exibição → nome de arquivo aceito em Android, Windows e nuvens (usado ao compartilhar). */
    fun fileSafe(title: String): String = title.replace(INVALID, "-").replace(Regex("\\s+"), " ").trim(' ', '.', '-')
        .take(MAX_FILE_CHARS).trim(' ', '.').ifEmpty { "Gravação" }
}

/** v7.8e — o que muda no projeto ao gravar, renomear, vincular ou excluir. O vínculo é sempre pelo nome do arquivo. */
internal object RecLinks {
    /** Música desta gravação: a dos metadados ou a que aponta para o arquivo (vínculo feito na edição do Setlist). */
    fun songIdOf(fileName: String, meta: RecordingMetadata?, songs: List<SetlistSong>): String? =
        meta?.linkedSongId ?: songs.firstOrNull { it.linkedRecordingFileName == fileName }?.id

    /** Gravação nova: todas as partes ganham o nome automático. Nenhuma música é vinculada. */
    fun withNew(w: StageWorkspace, files: List<String>, title: String): StageWorkspace {
        val known = w.recordingsMeta.map { it.fileName }.toSet()
        val fresh = files.filter { it !in known }
        if (fresh.isEmpty()) return w
        val name = RecNames.unique(title, w.recordingsMeta.map { it.customTitle })
        return w.copy(recordingsMeta = w.recordingsMeta + fresh.mapIndexed { i, f ->
            RecordingMetadata(fileName = f, customTitle = if (i == 0) name else "$name · parte ${i + 1}", qualityLabel = "")
        })
    }

    /**
     * Salva nome, anotações e vínculo numa troca só. O vínculo é o que o músico escolheu na tela: antes, um nome parecido
     * com o de uma música vinculava a gravação a ela sozinho. Música de outra banda (que esta tela não lista) fica como está.
     */
    fun save(w: StageWorkspace, bandId: String?, meta: RecordingMetadata): StageWorkspace {
        val band = w.bands.firstOrNull { it.id == bandId }
        val song = band?.songs?.firstOrNull { it.id == meta.linkedSongId }
        val elsewhere = meta.linkedSongId != null && song == null
        val metas = w.recordingsMeta.filterNot { it.fileName == meta.fileName } + meta.copy(linkedSongTitle = song?.title ?: if (elsewhere) meta.linkedSongTitle else "")
        if (band == null || elsewhere) return w.copy(recordingsMeta = metas)
        val songs = band.songs.map { s ->
            when {
                s.id == song?.id -> s.copy(linkedRecordingFileName = meta.fileName)
                s.linkedRecordingFileName == meta.fileName -> s.copy(linkedRecordingFileName = null)
                else -> s
            }
        }
        return w.copy(bands = w.bands.map { if (it.id == band.id) it.copy(songs = songs) else it }, recordingsMeta = metas)
    }

    fun without(w: StageWorkspace, fileName: String): StageWorkspace = w.copy(
        bands = w.bands.map { b ->
            b.copy(songs = b.songs.map { s -> if (s.linkedRecordingFileName == fileName) s.copy(linkedRecordingFileName = null) else s })
        },
        recordingsMeta = w.recordingsMeta.filterNot { it.fileName == fileName }
    )
}

/** v7.8e — textos e regras da cabine (aba Gravar). */
internal object RecBooth {
    /** Alturas usadas na tela e conferidas em [StageLayout.essentials]; com texto, a conta é pela altura de linha. */
    const val HEAD_LINE_SP = 15
    const val SONG_LINE_SP = 17
    const val TINY_LINE_SP = 13
    const val LABEL_LINE_SP = 19
    const val FX_DP = 32
    /** "Gravações salvas" e a 1ª gravação inteira, em pé: respiro, título, respiro e a linha de 54 dp. */
    const val LIST_PEEK_DP = 24 + 54
    fun padDp(compact: Boolean): Int = if (compact) 8 else 10
    fun gapDp(compact: Boolean): Int = if (compact) 6 else 8
    fun visorDp(compact: Boolean): Int = if (compact) 82 else 166
    fun visorPadDp(compact: Boolean): Int = if (compact) 6 else 8
    fun waveDp(compact: Boolean): Int = if (compact) 11 else 18
    fun clockSp(compact: Boolean): Int = if (compact) 27 else 42
    fun clockLineSp(sizeSp: Int): Int = (sizeSp * 1.12f).toInt()
    fun sourcesDp(compact: Boolean): Int = if (compact) 40 else 44
    fun recSizeDp(compact: Boolean): Float = if (compact) 64f else 84f
    fun recDp(compact: Boolean): Int = RecButtonSpec.outerDp(recSizeDp(compact)).toInt() + if (compact) 0 else LABEL_LINE_SP
    fun formatDp(compact: Boolean): Int = if (compact) 34 else 36

    /** Altura da cabine inteira, com o FX recolhido (deitado, aberto ela não cresce). */
    fun cabinDp(compact: Boolean): Int = 2 * padDp(compact) + visorDp(compact) + sourcesDp(compact) + recDp(compact) + formatDp(compact) +
        3 * gapDp(compact) + if (compact) 0 else FX_DP + gapDp(false)

    /** Deitado, a cabine fica centrada na altura que sobra; sem caber inteira, volta a rolar. */
    fun cabinFixed(compact: Boolean, twoPane: Boolean, heightDp: Float): Boolean = compact && twoPane && heightDp >= cabinDp(true) + 4

    /** Parado, o relógio mostra zero: o tempo da gravação anterior não é o da próxima. */
    fun shownSec(recording: Boolean, elapsedSec: Int): Int = if (recording) elapsedSec else 0

    fun freeLabel(bytes: Long): String {
        val gb = bytes / 1_000_000_000.0
        return if (gb >= 1.0) String.format(Locale.forLanguageTag("pt-BR"), "%.1f GB livres", gb) else "${bytes / 1_000_000} MB livres"
    }

    fun lowSpace(bytes: Long): Boolean = bytes < 1_000_000_000L

    /** "64 GB" sem casas, em 2 linhas, ao lado do REC. */
    fun freeShort(bytes: Long): String = if (bytes >= 10_000_000_000L) "${bytes / 1_000_000_000L} GB\nlivres" else freeLabel(bytes).replace(" livres", "\nlivres")

    /** "Pronto · 48,2 GB livres" ou "Pronto · música": curto, para o nome da música não ser cortado. */
    fun header(recording: Boolean, freeBytes: Long?, song: String?): String =
        listOfNotNull(if (recording) "Gravando" else "Pronto", freeBytes?.let { freeLabel(it) }, song?.trim()?.ifEmpty { null }).joinToString(" · ")

    /** Aviso embaixo das fontes; null = nada a dizer. */
    fun sourceWarning(input: Boolean, vs: Boolean, click: Boolean, vsLoaded: Boolean): String? = when {
        !input && !vs && !click -> "Ligue pelo menos uma fonte: Entrada, VS ou Click."
        vs && !vsLoaded -> "VS ligado, mas nenhum VS carregado: ele não vai sair na gravação."
        else -> null
    }

    /** O mesmo aviso em 1 linha, no lugar do estado, deitado (a cabine fixa não tem onde crescer). */
    fun sourceWarningShort(input: Boolean, vs: Boolean, click: Boolean, vsLoaded: Boolean): String? = when {
        sourceWarning(input, vs, click, vsLoaded) == null -> null
        vs -> "VS ligado, mas sem VS carregado"
        else -> "Ligue Entrada, VS ou Click"
    }

    fun percent(v: Float): String = String.format(Locale.US, "%.0f%%", v * 100)
    fun fxLabel(mixed: Boolean, mix: Float, room: Float): String =
        if (mixed) "FX: Rev ${percent(mix)} • Sala ${percent(room)}" else "FX só no Mixado"
    fun sliderAt(x: Float, width: Float): Float = if (width <= 0f) 0f else ((x / width - 0.02f) / 0.96f).coerceIn(0f, 1f)

    /** Ocupa o rótulo do medidor enquanto vale; vazio = mostra o nome do medidor. */
    fun recHint(recording: Boolean, sourceInput: Boolean, inputOn: Boolean): String =
        if (!recording && sourceInput && !inputOn) "O REC liga a entrada" else ""

    const val MIXED_HELP = "EQ e dinâmica do Mixer + Reverb/Sala + Limiter −1 dB, só no arquivo (WAV e vídeo); o fone não muda."

    fun showsReverb(mode: Int): Boolean = mode == StageRecPrefs.MODE_MIXED

    /** A música vinculada na frente dos detalhes, só quando o nome da gravação ainda não a diz. */
    fun withSong(details: String, title: String, song: String?): String {
        val name = song?.trim().orEmpty()
        return if (name.isEmpty() || title.contains(name, ignoreCase = true)) details else "♫ $name · $details"
    }

    /** "12:22 · VS · ST · 03:21 · 36,5 MB": hora (ou a data, se o nome não a traz), fontes do take, duração e tamanho. */
    fun details(title: String, fileName: String, durationMs: Int, bytes: Long, take: String? = null): String {
        val full = RecNames.legacy(fileName.substringBeforeLast('.'))
        val at = if (RecNames.hasDate(title)) full?.split(" · ")?.getOrNull(1) else full
        val time = if (durationMs > 0) StageStudioExtensions.formatDurationMs(durationMs) else "--:--"
        return listOfNotNull(at, take, time, String.format(Locale.forLanguageTag("pt-BR"), "%.1f MB", bytes / (1024.0 * 1024.0))).joinToString(" · ")
    }
}
