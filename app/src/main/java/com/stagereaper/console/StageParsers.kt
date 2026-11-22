package com.stagereaper.console

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteOrder

data class DecodedPcmData(
    val pcmStereo: ShortArray,
    val numFrames: Int,
    val sampleRate: Int
)

object StageParsers {

    private val NOTES_SHARP = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    private val FLAT_TO_SHARP = mapOf(
        "Db" to "C#", "Eb" to "D#", "Gb" to "F#", "Ab" to "G#", "Bb" to "A#"
    )
    private val CHORD_TOKEN_REGEX = Regex(
        "^[A-G](#|b)?(m|maj|min|dim|aug|sus|add)?[0-9]{0,2}(\\((#|b)?[0-9]{1,2}\\))?(/[A-G](#|b)?)?$"
    )
    private val SECTION_HEADER_REGEX = Regex(
        "^\\[(?:(\\d{1,2}):(\\d{2})\\s+)?(.+?)\\]$"
    )

    // --- 1. Importador de Playlist Pública do Spotify ---
    suspend fun importFromSpotifyUrl(playlistUrl: String): Result<List<SongItem>> = withContext(Dispatchers.IO) {
        try {
            val cleanUrl = playlistUrl.trim()
            val idMatch = Regex("playlist/([a-zA-Z0-9]+)").find(cleanUrl)
                ?: return@withContext Result.failure(Exception("Link inválido. Cole o link completo de uma playlist pública do Spotify."))

            val playlistId = idMatch.groupValues[1]
            val embedUrl = "https://open.spotify.com/embed/playlist/$playlistId"

            val conn = (URL(embedUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10000
                readTimeout = 10000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15; Galaxy S25)")
            }

            val html = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()

            val items = mutableListOf<SongItem>()
            val nextDataRegex = Regex("<script id=\"__NEXT_DATA__\" type=\"application/json\">(.*?)</script>", RegexOption.DOT_MATCHES_ALL)
            val jsonMatch = nextDataRegex.find(html)

            if (jsonMatch != null) {
                val root = JSONObject(jsonMatch.groupValues[1])
                val entity = root.optJSONObject("props")
                    ?.optJSONObject("pageProps")
                    ?.optJSONObject("state")
                    ?.optJSONObject("data")
                    ?.optJSONObject("entity")
                val trackList = entity?.optJSONArray("trackList")

                if (trackList != null) {
                    for (i in 0 until trackList.length()) {
                        val tr = trackList.optJSONObject(i) ?: continue
                        val title = tr.optString("title").trim()
                        val subtitle = tr.optString("subtitle").trim()
                        val uri = tr.optString("uri", "")
                        val trackId = uri.substringAfterLast(":", "")
                        val link = if (trackId.isNotBlank()) "https://open.spotify.com/track/$trackId" else cleanUrl

                        if (title.isNotBlank()) {
                            items.add(
                                SongItem(
                                    title = title,
                                    artist = subtitle,
                                    spotifyUrl = link
                                )
                            )
                        }
                    }
                }
            }

            if (items.isEmpty()) {
                return@withContext Result.failure(
                    Exception("Não foi possível ler as faixas. Verifique se a playlist está marcada como Pública no Spotify.")
                )
            }
            Result.success(items)
        } catch (e: Exception) {
            Result.failure(Exception("Erro ao acessar Spotify: ${e.message ?: "verifique sua conexão"}"))
        }
    }

    // --- 2. Importador de Setlist em Texto (WhatsApp / Notas) ---
    fun importFromPlainText(rawText: String): List<SongItem> {
        return rawText.lines()
            .map { it.trim().replace(Regex("^\\d+[.)\\-\\s]+"), "") }
            .filter { it.isNotBlank() }
            .map { line ->
                val parts = line.split(" - ", " – ", " | ", limit = 2)
                if (parts.size == 2) {
                    SongItem(title = parts[0].trim(), artist = parts[1].trim())
                } else {
                    SongItem(title = line)
                }
            }
    }

    // --- 3. Parser Inteligente do Cifra Club (Alinhamento + Transposição + Seções) ---
    fun isChordLine(line: String): Boolean {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.startsWith("[") && trimmed.endsWith("]")) return false
        if (trimmed.any { it == ',' || it == '.' || it == '!' || it == '?' }) return false

        val tokens = trimmed.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) return false

        val chordCount = tokens.count { CHORD_TOKEN_REGEX.matches(it) }
        return chordCount > 0 && (chordCount.toFloat() / tokens.size.toFloat()) >= 0.65f
    }

    fun transposeChordToken(token: String, semitones: Int): String {
        if (semitones == 0 || !CHORD_TOKEN_REGEX.matches(token)) return token
        val slashParts = token.split("/")
        val mainTransposed = transposeSingleRoot(slashParts[0], semitones)
        return if (slashParts.size == 2) {
            "$mainTransposed/${transposeSingleRoot(slashParts[1], semitones)}"
        } else {
            mainTransposed
        }
    }

    private fun transposeSingleRoot(chordPart: String, semitones: Int): String {
        if (chordPart.isEmpty()) return chordPart
        val hasAccidental = chordPart.length >= 2 && (chordPart[1] == '#' || chordPart[1] == 'b')
        val rootRaw = if (hasAccidental) chordPart.substring(0, 2) else chordPart.substring(0, 1)
        val suffix = chordPart.substring(rootRaw.length)

        val normalizedRoot = FLAT_TO_SHARP[rootRaw] ?: rootRaw
        val idx = NOTES_SHARP.indexOf(normalizedRoot)
        if (idx < 0) return chordPart

        val newIdx = ((idx + semitones) % 12 + 12) % 12
        return NOTES_SHARP[newIdx] + suffix
    }

    fun transposeChordLinePreserveSpacing(line: String, semitones: Int): String {
        if (semitones == 0) return line
        val regex = Regex("\\S+")
        return regex.replace(line) { match ->
            transposeChordToken(match.value, semitones)
        }
    }

    fun formatLyricsForDisplay(
        rawText: String,
        showChords: Boolean,
        transposeSemitones: Int
    ): List<Pair<String, Boolean>> {
        val result = mutableListOf<Pair<String, Boolean>>()
        for (line in rawText.lines()) {
            val chordLine = isChordLine(line)
            if (chordLine) {
                if (showChords) {
                    result.add(transposeChordLinePreserveSpacing(line, transposeSemitones) to true)
                }
            } else {
                result.add(line to false)
            }
        }
        return result
    }

    fun extractSections(rawText: String): List<SongSection> {
        val sections = mutableListOf<SongSection>()
        rawText.lines().forEachIndexed { index, line ->
            val trimmed = line.trim()
            val match = SECTION_HEADER_REGEX.find(trimmed)
            if (match != null) {
                val minStr = match.groupValues[1]
                val secStr = match.groupValues[2]
                val label = match.groupValues[3].trim()
                val timeSec = if (minStr.isNotBlank() && secStr.isNotBlank()) {
                    (minStr.toIntOrNull() ?: 0) * 60f + (secStr.toIntOrNull() ?: 0)
                } else {
                    null
                }
                sections.add(SongSection(label = label, timeSec = timeSec, lineIndex = index))
            }
        }
        return sections
    }

    // --- 4. Decodificador de VS / Takes para PCM Estéreo C++ ---
    suspend fun decodeAudioUriToPcm(context: Context, uri: Uri, maxDurationSec: Int = 1200): Result<DecodedPcmData> =
        withContext(Dispatchers.IO) {
            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            try {
                extractor.setDataSource(context, uri, null)
                var audioTrackIndex = -1
                var format: MediaFormat? = null

                for (i in 0 until extractor.trackCount) {
                    val f = extractor.getTrackFormat(i)
                    val mime = f.getString(MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("audio/")) {
                        audioTrackIndex = i
                        format = f
                        break
                    }
                }

                if (audioTrackIndex < 0 || format == null) {
                    return@withContext Result.failure(Exception("Nenhuma faixa de áudio encontrada neste arquivo."))
                }

                extractor.selectTrack(audioTrackIndex)
                val mime = format.getString(MediaFormat.KEY_MIME)!!
                val sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                val channelCount = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

                codec = MediaCodec.createDecoderByType(mime)
                codec.configure(format, null, null, 0)
                codec.start()

                val bufferInfo = MediaCodec.BufferInfo()
                val outStream = ByteArrayOutputStream()
                val maxBytes = sampleRate * 2 * 2 * maxDurationSec
                var inputDone = false
                var outputDone = false

                while (!outputDone && outStream.size() < maxBytes) {
                    if (!inputDone) {
                        val inIdx = codec.dequeueInputBuffer(10000)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)!!
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10000)
                    if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val chunk = ByteArray(bufferInfo.size)
                            outBuf.get(chunk)
                            outStream.write(chunk)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }

                val rawBytes = outStream.toByteArray()
                val shortBuf = java.nio.ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                val totalSamples = shortBuf.remaining()

                val stereoShorts = if (channelCount >= 2) {
                    val frames = totalSamples / channelCount
                    ShortArray(frames * 2).also { dst ->
                        for (f in 0 until frames) {
                            dst[f * 2] = shortBuf.get(f * channelCount)
                            dst[f * 2 + 1] = shortBuf.get(f * channelCount + 1)
                        }
                    }
                } else {
                    ShortArray(totalSamples * 2).also { dst ->
                        for (f in 0 until totalSamples) {
                            val s = shortBuf.get(f)
                            dst[f * 2] = s
                            dst[f * 2 + 1] = s
                        }
                    }
                }

                Result.success(
                    DecodedPcmData(
                        pcmStereo = stereoShorts,
                        numFrames = stereoShorts.size / 2,
                        sampleRate = sampleRate
                    )
                )
            } catch (e: Exception) {
                Result.failure(Exception("Falha ao decodificar áudio: ${e.message}"))
            } finally {
                try { codec?.stop(); codec?.release() } catch (_: Exception) {}
                try { extractor.release() } catch (_: Exception) {}
            }
        }
}
