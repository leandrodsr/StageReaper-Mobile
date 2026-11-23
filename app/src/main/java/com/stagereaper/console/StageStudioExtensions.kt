package com.stagereaper.console

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

data class MixerPresetConfig(
    val id: String,
    val name: String,
    val subtitle: String,
    val hpfEnabled: Boolean,
    val hpfFreq: Float,
    val eqLowDb: Float,
    val eqMidDb: Float,
    val eqHighDb: Float,
    val gateEnabled: Boolean,
    val gateThreshDb: Float,
    val compEnabled: Boolean,
    val compThreshDb: Float,
    val compRatio: Float,
    val limiterEnabled: Boolean,
    val limiterCeilingDb: Float
)

val STAGE_MIXER_PRESETS = listOf(
    MixerPresetConfig(
        id = "direto",
        name = "Direto (Momix / X12)",
        subtitle = "Sinal flat sem filtro • Ideal vindo da mesa",
        hpfEnabled = false,
        hpfFreq = 50f,
        eqLowDb = 0f,
        eqMidDb = 0f,
        eqHighDb = 0f,
        gateEnabled = false,
        gateThreshDb = -55f,
        compEnabled = false,
        compThreshDb = -16f,
        compRatio = 2.5f,
        limiterEnabled = true,
        limiterCeilingDb = -1.0f
    ),
    MixerPresetConfig(
        id = "show",
        name = "Show (In-Ear)",
        subtitle = "Gate suave + Limiter rígido -3 dB no fone",
        hpfEnabled = true,
        hpfFreq = 60f,
        eqLowDb = 1.0f,
        eqMidDb = 1.5f,
        eqHighDb = 2.0f,
        gateEnabled = true,
        gateThreshDb = -48f,
        compEnabled = true,
        compThreshDb = -14f,
        compRatio = 3.5f,
        limiterEnabled = true,
        limiterCeilingDb = -3.0f
    ),
    MixerPresetConfig(
        id = "ensaio",
        name = "Ensaio (Mic S25)",
        subtitle = "Segura grave e picos de sala no celular",
        hpfEnabled = true,
        hpfFreq = 85f,
        eqLowDb = -2.5f,
        eqMidDb = 1.0f,
        eqHighDb = 1.5f,
        gateEnabled = false,
        gateThreshDb = -52f,
        compEnabled = true,
        compThreshDb = -18f,
        compRatio = 4.0f,
        limiterEnabled = true,
        limiterCeilingDb = -2.0f
    ),
    MixerPresetConfig(
        id = "bateria",
        name = "Bateria (Kit)",
        subtitle = "Corte 45Hz + Punch médio e ataque controlado",
        hpfEnabled = true,
        hpfFreq = 45f,
        eqLowDb = 2.5f,
        eqMidDb = -1.5f,
        eqHighDb = 3.0f,
        gateEnabled = true,
        gateThreshDb = -46f,
        compEnabled = true,
        compThreshDb = -15f,
        compRatio = 3.5f,
        limiterEnabled = true,
        limiterCeilingDb = -1.5f
    )
)

data class DecodedVsAudio(
    val stereoPcm: FloatArray,
    val numFrames: Int,
    val sampleRate: Int,
    val durationSec: Float,
    val formatInfo: String
)

data class OnlineLyricsResult(
    val plainLyrics: String,
    val syncedLines: List<SyncedLyricLine>
)

object UniversalVsAudioLoader {

    suspend fun importAndDecode(
        context: Context,
        uri: Uri,
        onProgress: (String) -> Unit = {}
    ): Result<Pair<VsTrackItem, DecodedVsAudio>> = withContext(Dispatchers.IO) {
        try {
            val originalName = resolveDisplayName(context, uri)
            val cleanTitle = originalName.substringBeforeLast(".").ifBlank { "Faixa_VS" }
            val ext = originalName.substringAfterLast(".", "audio").lowercase()

            val vsDir = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "StageReaper_VS")
            if (!vsDir.exists()) vsDir.mkdirs()

            val safeFileName = "${System.currentTimeMillis()}_${cleanTitle.replace(Regex("[^a-zA-Z0-9._-]"), "_")}.$ext"
            val destFile = File(vsDir, safeFileName)

            onProgress("Copiando arquivo para biblioteca...")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(destFile).use { output ->
                    input.copyTo(output, bufferSize = 32768)
                }
            } ?: return@withContext Result.failure(IllegalStateException("Não foi possível ler o arquivo selecionado."))

            onProgress("Decodificando áudio...")
            val decoded = decodeFile(destFile).getOrElse { err ->
                destFile.delete()
                return@withContext Result.failure(err)
            }

            val item = VsTrackItem(
                title = cleanTitle,
                filePath = destFile.absolutePath,
                durationSec = decoded.durationSec,
                sampleRate = decoded.sampleRate,
                formatInfo = decoded.formatInfo
            )
            Result.success(item to decoded)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun decodeFromPath(filePath: String): Result<DecodedVsAudio> = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (!file.exists()) {
            return@withContext Result.failure(IllegalStateException("Arquivo VS não encontrado no aparelho."))
        }
        decodeFile(file)
    }

    private fun decodeFile(file: File): Result<DecodedVsAudio> {
        // 1. Tenta leitor WAV nativo direto (16-bit, 24-bit, 32-bit Int/Float, ignorando chunks extras)
        if (isWavRiffFile(file)) {
            val wavRes = decodeWavDirect(file)
            if (wavRes.isSuccess) return wavRes
        }
        // 2. Fallback universal via MediaCodec (MP3, M4A, AAC, OGG, FLAC, WAV comprimido)
        return decodeViaMediaCodec(file)
    }

    private fun isWavRiffFile(file: File): Boolean {
        if (file.length() < 44) return false
        return try {
            FileInputStream(file).use { fis ->
                val header = ByteArray(12)
                if (fis.read(header) < 12) return false
                val riff = String(header, 0, 4, Charsets.US_ASCII)
                val wave = String(header, 8, 4, Charsets.US_ASCII)
                riff == "RIFF" && wave == "WAVE"
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun decodeWavDirect(file: File): Result<DecodedVsAudio> {
        return try {
            FileInputStream(file).use { fis ->
                val riffHeader = ByteArray(12)
                if (fis.read(riffHeader) < 12) {
                    return Result.failure(IllegalStateException("Cabeçalho WAV incompleto."))
                }

                var audioFormat = 1
                var numChannels = 2
                var sampleRate = 48000
                var bitsPerSample = 16
                var foundFmt = false

                val chunkHeader = ByteArray(8)
                while (true) {
                    val read = fis.read(chunkHeader)
                    if (read < 8) break

                    val chunkId = String(chunkHeader, 0, 4, Charsets.US_ASCII)
                    val chunkSize = ByteBuffer.wrap(chunkHeader, 4, 4)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .int.toLong() and 0xFFFFFFFFL

                    if (chunkId == "fmt ") {
                        val fmtBytes = ByteArray(chunkSize.toInt().coerceAtLeast(16))
                        val got = fis.read(fmtBytes)
                        if (got >= 16) {
                            val bb = ByteBuffer.wrap(fmtBytes).order(ByteOrder.LITTLE_ENDIAN)
                            audioFormat = bb.short.toInt() and 0xFFFF
                            numChannels = bb.short.toInt() and 0xFFFF
                            sampleRate = bb.int
                            bb.int // byteRate
                            bb.short // blockAlign
                            bitsPerSample = bb.short.toInt() and 0xFFFF

                            // WAVE_FORMAT_EXTENSIBLE (0xFFFE)
                            if (audioFormat == 0xFFFE && got >= 26) {
                                val subFormat = bb.getShort(24).toInt() and 0xFFFF
                                audioFormat = subFormat
                            }
                            foundFmt = true
                        }
                        if (chunkSize % 2L == 1L) fis.skip(1)
                    } else if (chunkId == "data" && foundFmt) {
                        if (audioFormat != 1 && audioFormat != 3) {
                            return Result.failure(IllegalStateException("WAV comprimido (formato $audioFormat), delegando ao MediaCodec."))
                        }
                        if (numChannels <= 0 || bitsPerSample <= 0) {
                            return Result.failure(IllegalStateException("Canais ou bits inválidos no WAV."))
                        }

                        val bytesPerSample = bitsPerSample / 8
                        val bytesPerFrame = bytesPerSample * numChannels
                        val availableBytes = minOf(chunkSize, file.length())
                        val totalFrames = (availableBytes / bytesPerFrame).toInt()
                        if (totalFrames <= 0) {
                            return Result.failure(IllegalStateException("WAV sem quadros de áudio."))
                        }

                        val stereoOut = FloatArray(totalFrames * 2)
                        val rawBuf = ByteArray(65536 - (65536 % bytesPerFrame))
                        val bb = ByteBuffer.wrap(rawBuf).order(ByteOrder.LITTLE_ENDIAN)

                        var frameIdx = 0
                        var remaining = availableBytes
                        while (remaining > 0 && frameIdx < totalFrames) {
                            val toRead = minOf(rawBuf.size.toLong(), remaining).toInt()
                            val n = fis.read(rawBuf, 0, toRead)
                            if (n <= 0) break
                            remaining -= n

                            val framesInChunk = n / bytesPerFrame
                            bb.position(0)

                            for (f in 0 until framesInChunk) {
                                if (frameIdx >= totalFrames) break
                                var left = 0f
                                var right = 0f
                                for (c in 0 until numChannels) {
                                    val s = readWavSample(bb, audioFormat, bitsPerSample)
                                    if (c == 0) left = s
                                    if (c == 1) right = s
                                }
                                if (numChannels == 1) right = left
                                stereoOut[frameIdx * 2] = left
                                stereoOut[frameIdx * 2 + 1] = right
                                frameIdx++
                            }
                        }

                        val dur = frameIdx.toFloat() / sampleRate.coerceAtLeast(1).toFloat()
                        val fmtDesc = "WAV ${bitsPerSample}-bit ${if (numChannels == 1) "Mono" else "Estéreo"}"
                        return Result.success(
                            DecodedVsAudio(
                                stereoPcm = stereoOut,
                                numFrames = frameIdx,
                                sampleRate = sampleRate,
                                durationSec = dur,
                                formatInfo = fmtDesc
                            )
                        )
                    } else {
                        // Pula chunks extras (LIST, INFO, bext, JUNK, cue, etc.)
                        val skipBytes = chunkSize + (chunkSize % 2L)
                        var skipped = 0L
                        while (skipped < skipBytes) {
                            val s = fis.skip(skipBytes - skipped)
                            if (s <= 0) break
                            skipped += s
                        }
                    }
                }
                Result.failure(IllegalStateException("Bloco 'data' não encontrado no arquivo WAV."))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun readWavSample(bb: ByteBuffer, audioFormat: Int, bitsPerSample: Int): Float {
        return when {
            audioFormat == 3 && bitsPerSample == 32 -> bb.float.coerceIn(-1f, 1f)
            bitsPerSample == 16 -> bb.short.toFloat() / 32768f
            bitsPerSample == 24 -> {
                val b0 = bb.get().toInt() and 0xFF
                val b1 = bb.get().toInt() and 0xFF
                val b2 = bb.get().toInt() // signed MSB
                val v = (b2 shl 16) or (b1 shl 8) or b0
                (v.toFloat() / 8388608f).coerceIn(-1f, 1f)
            }
            bitsPerSample == 32 -> (bb.int.toFloat() / 2147483648f).coerceIn(-1f, 1f)
            bitsPerSample == 8 -> ((bb.get().toInt() and 0xFF) - 128) / 128f
            else -> 0f
        }
    }

    private fun decodeViaMediaCodec(file: File): Result<DecodedVsAudio> {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            extractor.setDataSource(file.absolutePath)
            var audioTrackIndex = -1
            var trackFormat: MediaFormat? = null

            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    trackFormat = fmt
                    break
                }
            }

            if (audioTrackIndex < 0 || trackFormat == null) {
                return Result.failure(IllegalStateException("Nenhuma faixa de áudio encontrada no arquivo."))
            }

            extractor.selectTrack(audioTrackIndex)
            val mime = trackFormat.getString(MediaFormat.KEY_MIME)!!
            var sampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channelCount = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val durationUs = if (trackFormat.containsKey(MediaFormat.KEY_DURATION)) {
                trackFormat.getLong(MediaFormat.KEY_DURATION)
            } else {
                0L
            }

            val estimatedFrames = if (durationUs > 0) {
                ((durationUs / 1_000_000.0) * sampleRate).toInt() + sampleRate * 2
            } else {
                sampleRate * 300 // pré-aloca 5 min se duração desconhecida
            }

            var stereoBuffer = FloatArray(estimatedFrames.coerceAtLeast(48000) * 2)
            var writeFrame = 0

            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(trackFormat, null, null, 0)
            codec.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var isFloatPcm = false

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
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
                }

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val outFmt = codec.outputFormat
                    if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        isFloatPcm = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
                    }
                } else if (outIdx >= 0) {
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && bufferInfo.size > 0) {
                        outBuf.position(bufferInfo.offset)
                        outBuf.limit(bufferInfo.offset + bufferInfo.size)
                        val chunk = outBuf.slice().order(ByteOrder.LITTLE_ENDIAN)

                        val ch = channelCount.coerceAtLeast(1)
                        val framesInChunk = if (isFloatPcm) {
                            bufferInfo.size / (4 * ch)
                        } else {
                            bufferInfo.size / (2 * ch)
                        }

                        if ((writeFrame + framesInChunk) * 2 >= stereoBuffer.size) {
                            stereoBuffer = stereoBuffer.copyOf((stereoBuffer.size * 2) + framesInChunk * 2)
                        }

                        for (f in 0 until framesInChunk) {
                            var l = 0f
                            var r = 0f
                            for (c in 0 until ch) {
                                val s = if (isFloatPcm) {
                                    chunk.float.coerceIn(-1f, 1f)
                                } else {
                                    chunk.short.toFloat() / 32768f
                                }
                                if (c == 0) l = s
                                if (c == 1) r = s
                            }
                            if (ch == 1) r = l
                            stereoBuffer[writeFrame * 2] = l
                            stereoBuffer[writeFrame * 2 + 1] = r
                            writeFrame++
                        }
                    }

                    codec.releaseOutputBuffer(outIdx, false)
                    if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                }
            }

            if (writeFrame <= 0) {
                return Result.failure(IllegalStateException("O codec não retornou amostras de áudio ($mime)."))
            }

            val trimmed = if (writeFrame * 2 < stereoBuffer.size) {
                stereoBuffer.copyOf(writeFrame * 2)
            } else {
                stereoBuffer
            }
            val durSec = writeFrame.toFloat() / sampleRate.coerceAtLeast(1).toFloat()
            val extLabel = file.extension.uppercase().ifBlank { "ÁUDIO" }
            Result.success(
                DecodedVsAudio(
                    stereoPcm = trimmed,
                    numFrames = writeFrame,
                    sampleRate = sampleRate,
                    durationSec = durSec,
                    formatInfo = "$extLabel • ${sampleRate / 1000}kHz"
                )
            )
        } catch (e: Exception) {
            Result.failure(IllegalStateException("Falha ao decodificar (${e.message ?: "formato não suportado"})."))
        } finally {
            try {
                codec?.stop()
                codec?.release()
            } catch (_: Exception) {
            }
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && cursor.moveToFirst()) {
                val name = cursor.getString(idx)
                if (!name.isNullOrBlank()) return name
            }
        }
        return uri.lastPathSegment?.substringAfterLast("/") ?: "VS_Importado.wav"
    }
}

object OnlineLyricsService {

    suspend fun searchLyricsWithSync(title: String, artist: String): Result<OnlineLyricsResult> = withContext(Dispatchers.IO) {
        try {
            val qTitle = URLEncoder.encode(title.trim(), "UTF-8")
            val qArtist = URLEncoder.encode(artist.trim(), "UTF-8")
            val urlStr = if (artist.isNotBlank()) {
                "https://lrclib.net/api/search?track_name=$qTitle&artist_name=$qArtist"
            } else {
                "https://lrclib.net/api/search?q=$qTitle"
            }

            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8000
                readTimeout = 8000
                setRequestProperty("User-Agent", "StageReaperConsole/2.0")
            }

            if (conn.responseCode != 200) {
                return@withContext Result.failure(IllegalStateException("Servidor de letras indisponível (${conn.responseCode})."))
            }

            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONArray(body)
            if (arr.length() == 0) {
                return@withContext Result.failure(IllegalStateException("Nenhuma letra encontrada para \"$title\"."))
            }

            var bestObj: JSONObject? = null
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                if (item.optString("syncedLyrics", "").isNotBlank()) {
                    bestObj = item
                    break
                }
                if (bestObj == null && item.optString("plainLyrics", "").isNotBlank()) {
                    bestObj = item
                }
            }

            if (bestObj == null) {
                return@withContext Result.failure(IllegalStateException("Letra vazia retornada pela busca."))
            }

            val plain = bestObj.optString("plainLyrics", "").trim()
            val syncedRaw = bestObj.optString("syncedLyrics", "").trim()
            val parsedSynced = parseLrcString(syncedRaw)
            val finalPlain = plain.ifBlank {
                parsedSynced.joinToString("\n") { it.text }
            }

            Result.success(OnlineLyricsResult(plainLyrics = finalPlain, syncedLines = parsedSynced))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun parseLrcString(lrc: String): List<SyncedLyricLine> {
        if (lrc.isBlank()) return emptyList()
        val regex = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?](.*)""")
        val list = mutableListOf<SyncedLyricLine>()
        lrc.lines().forEach { line ->
            val m = regex.find(line.trim())
            if (m != null) {
                val min = m.groupValues[1].toFloatOrNull() ?: 0f
                val sec = m.groupValues[2].toFloatOrNull() ?: 0f
                val msStr = m.groupValues[3]
                val frac = when (msStr.length) {
                    1 -> (msStr.toFloatOrNull() ?: 0f) / 10f
                    2 -> (msStr.toFloatOrNull() ?: 0f) / 100f
                    3 -> (msStr.toFloatOrNull() ?: 0f) / 1000f
                    else -> 0f
                }
                val text = m.groupValues[4].trim()
                if (text.isNotBlank()) {
                    list.add(SyncedLyricLine(timeSec = min * 60f + sec + frac, text = text))
                }
            }
        }
        return list.sortedBy { it.timeSec }
    }
}

object RecordingStorageHelper {

    fun getRecordingsDir(context: Context): File {
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_MUSIC), "StageReaper_Takes")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun listWavFiles(context: Context): List<File> {
        val dir = getRecordingsDir(context)
        return dir.listFiles { f -> f.isFile && f.extension.equals("wav", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    fun shareFile(context: Context, file: File, mimeType: String = "audio/wav", targetWhatsApp: Boolean = false) {
        try {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (targetWhatsApp) {
                    setPackage("com.whatsapp")
                }
            }
            val chooser = if (targetWhatsApp) intent else Intent.createChooser(intent, "Compartilhar ${file.name}")
            chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(chooser)
        } catch (_: Exception) {
            if (targetWhatsApp) {
                shareFile(context, file, mimeType, targetWhatsApp = false)
            }
        }
    }

    fun formatDuration(sec: Float): String {
        val total = sec.toInt().coerceAtLeast(0)
        val m = total / 60
        val s = total % 60
        return "%02d:%02d".format(m, s)
    }

    fun formatSizeKb(bytes: Long): String {
        val kb = bytes / 1024.0
        return if (kb >= 1024.0) "%.1f MB".format(kb / 1024.0) else "%.0f KB".format(kb)
    }

    fun centsOffset(detectedHz: Float, targetHz: Float): Float {
        if (detectedHz <= 0f || targetHz <= 0f) return 0f
        return (1200.0 * kotlin.math.ln(detectedHz.toDouble() / targetHz.toDouble()) / kotlin.math.ln(2.0)).toFloat()
    }

    fun nearestChromaticNote(freqHz: Float): Triple<String, Float, Float> {
        if (freqHz <= 15f) return Triple("--", 0f, 0f)
        val noteNames = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
        val midiFloat = 69.0 + 12.0 * (kotlin.math.ln(freqHz / 440.0) / kotlin.math.ln(2.0))
        val midiNearest = kotlin.math.round(midiFloat).toInt()
        val targetHz = (440.0 * Math.pow(2.0, (midiNearest - 69) / 12.0)).toFloat()
        val cents = ((midiFloat - midiNearest) * 100.0).toFloat()
        val noteIdx = ((midiNearest % 12) + 12) % 12
        val octave = (midiNearest / 12) - 1
        val display = if (abs(cents) < 50f) "${noteNames[noteIdx]}$octave" else noteNames[noteIdx]
        return Triple(display, cents, targetHz)
    }
}
