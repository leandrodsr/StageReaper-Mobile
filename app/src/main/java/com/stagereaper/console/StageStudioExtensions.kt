package com.stagereaper.console

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

data class LyricSearchCandidate(
    val id: Int,
    val title: String,
    val artist: String,
    val album: String,
    val durationSec: Int,
    val plainLyrics: String,
    val syncedLines: List<SyncedLyricLine>
) {
    val hasSynced: Boolean get() = syncedLines.isNotEmpty()
}

data class HardwareRouteStatus(
    val isUsbConnected: Boolean,
    val usbName: String,
    val isWiredHeadset: Boolean,
    val isBluetooth: Boolean,
    val inputLabel: String,
    val outputLabel: String
)

data class PitchReadout(
    val noteName: String,
    val octave: Int,
    val cents: Float,
    val targetHz: Float
)

data class TunerTargetPreset(
    val label: String,
    val noteLabel: String,
    val freqHz: Float
)

sealed class VsImportResult {
    data class Success(val track: VsTrackItem) : VsImportResult()
    data class Error(val message: String) : VsImportResult()
}

object StageStudioExtensions {

    val GUITAR_TARGETS = listOf(
        TunerTargetPreset("6ª E", "E2", 82.41f),
        TunerTargetPreset("5ª A", "A2", 110.00f),
        TunerTargetPreset("4ª D", "D3", 146.83f),
        TunerTargetPreset("3ª G", "G3", 196.00f),
        TunerTargetPreset("2ª B", "B3", 246.94f),
        TunerTargetPreset("1ª e", "E4", 329.63f)
    )

    val DRUM_TARGETS = listOf(
        TunerTargetPreset("Bumbo", "B1 • 60 Hz", 60.0f),
        TunerTargetPreset("Surdo", "F2 • 85 Hz", 85.0f),
        TunerTargetPreset("Tom 2", "A2 • 110 Hz", 110.0f),
        TunerTargetPreset("Tom 1", "D3 • 145 Hz", 145.0f),
        TunerTargetPreset("Caixa", "G3 • 196 Hz", 196.0f)
    )

    private val NOTE_NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    fun analyzePitch(freqHz: Float): PitchReadout? {
        if (freqHz < 35f || freqHz > 1200f) return null
        val midiFloat = 69.0 + 12.0 * (ln(freqHz / 440.0) / ln(2.0))
        val midiNearest = midiFloat.roundToInt()
        val cents = ((midiFloat - midiNearest) * 100.0).toFloat().coerceIn(-50f, 50f)
        val noteIdx = ((midiNearest % 12) + 12) % 12
        val octave = (midiNearest / 12) - 1
        val targetHz = (440.0 * 2.0.pow((midiNearest - 69) / 12.0)).toFloat()
        return PitchReadout(
            noteName = NOTE_NAMES[noteIdx],
            octave = octave,
            cents = cents,
            targetHz = targetHz
        )
    }

    fun inspectHardware(context: Context): HardwareRouteStatus {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        var usbOutName: String? = null
        var usbInName: String? = null
        var wired = false
        var bt = false

        if (am != null) {
            val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            for (dev in outputs) {
                when (dev.type) {
                    AudioDeviceInfo.TYPE_USB_DEVICE,
                    AudioDeviceInfo.TYPE_USB_HEADSET,
                    AudioDeviceInfo.TYPE_USB_ACCESSORY -> {
                        usbOutName = dev.productName?.toString()?.takeIf { it.isNotBlank() } ?: "USB Momix"
                    }
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> wired = true
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> bt = true
                }
            }
            val inputs = am.getDevices(AudioManager.GET_DEVICES_INPUTS)
            for (dev in inputs) {
                if (dev.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    dev.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    dev.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
                ) {
                    usbInName = dev.productName?.toString()?.takeIf { it.isNotBlank() } ?: "USB Momix"
                }
            }
        }

        val usbConnected = usbOutName != null || usbInName != null
        val cleanUsb = (usbOutName ?: usbInName ?: "USB Momix").trim()
        val shortUsbTag = if (cleanUsb.contains("momix", ignoreCase = true)) {
            "USB Momix"
        } else {
            "Áudio USB"
        }
        val inLabel = if (usbConnected) shortUsbTag else "Mic S25"
        val outLabel = when {
            usbConnected -> shortUsbTag
            wired -> "Fone P2/USB-C"
            bt -> "Bluetooth"
            else -> "Falante S25"
        }

        return HardwareRouteStatus(
            isUsbConnected = usbConnected,
            usbName = cleanUsb,
            isWiredHeadset = wired,
            isBluetooth = bt,
            inputLabel = inLabel,
            outputLabel = outLabel
        )
    }

    // Converte link do Spotify (incluindo /intl-pt/ e spotify:track:) para URL Embed
    fun toSpotifyEmbedUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return null

        if (trimmed.startsWith("spotify:", ignoreCase = true)) {
            val parts = trimmed.split(":")
            if (parts.size >= 3) {
                val type = parts[1].lowercase(Locale.US)
                val id = parts[2].substringBefore("?")
                if (type in listOf("track", "album", "playlist", "episode") && id.isNotBlank()) {
                    return "https://open.spotify.com/embed/$type/$id?utm_source=generator&theme=0"
                }
            }
            return null
        }

        val cleanNoLocale = trimmed.replace(Regex("""open\.spotify\.com/intl-[a-zA-Z-]+/"""), "open.spotify.com/")
        val regex = Regex("""open\.spotify\.com/(embed/)?(track|album|playlist|episode)/([a-zA-Z0-9]+)""")
        val match = regex.find(cleanNoLocale) ?: return null
        val type = match.groupValues[2].lowercase(Locale.US)
        val id = match.groupValues[3]
        return "https://open.spotify.com/embed/$type/$id?utm_source=generator&theme=0"
    }

    // Foto de Perfil -> Base64 compacta (256x256 JPEG)
    suspend fun encodeAvatarToBase64(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            val rawBytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext null
            val original = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return@withContext null
            val maxDim = 256
            val ratio = minOf(maxDim.toFloat() / original.width, maxDim.toFloat() / original.height, 1f)
            val w = maxOf(1, (original.width * ratio).roundToInt())
            val h = maxOf(1, (original.height * ratio).roundToInt())
            val scaled = Bitmap.createScaledBitmap(original, w, h, true)
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }

    fun decodeBase64ToImageBitmap(base64: String?): ImageBitmap? {
        if (base64.isNullOrBlank()) return null
        return try {
            val bytes = Base64.decode(base64, Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        } catch (_: Exception) {
            null
        }
    }

    // Busca inteligente em 2 etapas na API LRCLIB (Título+Artista -> fallback só Título)
    suspend fun searchLyricsOnline(titleRaw: String, artistRaw: String): List<LyricSearchCandidate> =
        withContext(Dispatchers.IO) {
            val title = titleRaw.trim()
            val artist = artistRaw.trim()
            if (title.isBlank()) return@withContext emptyList()

            val primary = if (artist.isNotBlank()) {
                queryLrclib(trackName = title, artistName = artist)
            } else {
                emptyList()
            }

            val results = primary.ifEmpty {
                queryLrclib(trackName = title, artistName = null)
            }

            results.distinctBy { "${it.title.lowercase()}|${it.artist.lowercase()}|${it.hasSynced}" }
        }

    private fun queryLrclib(trackName: String, artistName: String?): List<LyricSearchCandidate> {
        return try {
            val encTrack = URLEncoder.encode(trackName, "UTF-8")
            val urlStr = if (!artistName.isNullOrBlank()) {
                val encArtist = URLEncoder.encode(artistName, "UTF-8")
                "https://lrclib.net/api/search?track_name=$encTrack&artist_name=$encArtist"
            } else {
                "https://lrclib.net/api/search?q=$encTrack"
            }

            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 7000
                readTimeout = 7000
                setRequestProperty("User-Agent", "StageReaper-Android/1.0")
            }

            if (conn.responseCode != 200) return emptyList()
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val arr = JSONArray(body)
            val list = mutableListOf<LyricSearchCandidate>()

            for (i in 0 until minOf(arr.length(), 15)) {
                val obj = arr.optJSONObject(i) ?: continue
                val tName = obj.optString("trackName", "").trim()
                val aName = obj.optString("artistName", "").trim()
                val album = obj.optString("albumName", "").trim()
                val dur = obj.optDouble("duration", 0.0).toInt()
                val syncedRaw = obj.optString("syncedLyrics", "").takeIf { it != "null" } ?: ""
                val plainRaw = obj.optString("plainLyrics", "").takeIf { it != "null" } ?: ""

                val parsedSynced = parseLrcLines(syncedRaw)
                val cleanPlain = plainRaw.ifBlank {
                    parsedSynced.joinToString("\n") { it.text }
                }.trim()

                if (tName.isNotBlank() && (cleanPlain.isNotBlank() || parsedSynced.isNotEmpty())) {
                    list.add(
                        LyricSearchCandidate(
                            id = obj.optInt("id", i),
                            title = tName,
                            artist = aName,
                            album = album,
                            durationSec = dur,
                            plainLyrics = cleanPlain,
                            syncedLines = parsedSynced
                        )
                    )
                }
            }
            list.sortedByDescending { it.hasSynced }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun parseLrcLines(lrcText: String): List<SyncedLyricLine> {
        if (lrcText.isBlank()) return emptyList()
        val regex = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?](.*)""")
        val lines = mutableListOf<SyncedLyricLine>()

        for (raw in lrcText.lines()) {
            val match = regex.find(raw.trim()) ?: continue
            val min = match.groupValues[1].toFloatOrNull() ?: 0f
            val sec = match.groupValues[2].toFloatOrNull() ?: 0f
            val fracStr = match.groupValues[3]
            val frac = when (fracStr.length) {
                1 -> (fracStr.toFloatOrNull() ?: 0f) / 10f
                2 -> (fracStr.toFloatOrNull() ?: 0f) / 100f
                3 -> (fracStr.toFloatOrNull() ?: 0f) / 1000f
                else -> 0f
            }
            val lyric = match.groupValues[4].trim()
            if (lyric.isNotBlank()) {
                lines.add(SyncedLyricLine(timeSec = min * 60f + sec + frac, text = lyric))
            }
        }
        return lines.sortedBy { it.timeSec }
    }

    // Importa áudio (MP3/WAV/M4A/OGG/OPUS), decodifica e salva em 48kHz Estéreo PCM
    suspend fun importAndConvertVs(context: Context, uri: Uri): VsImportResult =
        withContext(Dispatchers.IO) {
            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            try {
                extractor.setDataSource(context, uri, null)
                var audioTrackIndex = -1
                var inputFormat: MediaFormat? = null
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("audio/")) {
                        audioTrackIndex = i
                        inputFormat = fmt
                        break
                    }
                }
                if (audioTrackIndex < 0 || inputFormat == null) {
                    return@withContext VsImportResult.Error("Nenhuma faixa de áudio encontrada no arquivo.")
                }

                extractor.selectTrack(audioTrackIndex)
                val mime = inputFormat.getString(MediaFormat.KEY_MIME)
                    ?: return@withContext VsImportResult.Error("Formato de áudio não reconhecido.")

                var srcSampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                } else 44100

                var srcChannels = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                    inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else 2

                codec = MediaCodec.createDecoderByType(mime)
                codec.configure(inputFormat, null, null, 0)
                codec.start()

                val pcmOut = ByteArrayOutputStream()
                val bufferInfo = MediaCodec.BufferInfo()
                var sawInputEos = false
                var sawOutputEos = false

                while (!sawOutputEos) {
                    if (!sawInputEos) {
                        val inIdx = codec.dequeueInputBuffer(10_000)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                val sampleSize = extractor.readSampleData(inBuf, 0)
                                if (sampleSize < 0) {
                                    codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    sawInputEos = true
                                } else {
                                    codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                    extractor.advance()
                                }
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000)
                    if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            val chunk = ByteArray(bufferInfo.size)
                            outBuf.position(bufferInfo.offset)
                            outBuf.get(chunk)
                            pcmOut.write(chunk)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            sawOutputEos = true
                        }
                    } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val newFmt = codec.outputFormat
                        if (newFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            srcSampleRate = newFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (newFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            srcChannels = newFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                    }
                }

                val rawBytes = pcmOut.toByteArray()
                val totalShorts = rawBytes.size / 2
                if (totalShorts <= 0) {
                    return@withContext VsImportResult.Error("O arquivo selecionado está vazio ou sem dados PCM.")
                }

                val rawShorts = ShortArray(totalShorts)
                ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(rawShorts)

                val safeChannels = maxOf(1, srcChannels)
                val safeRate = maxOf(8000, srcSampleRate)
                val srcFrames = totalShorts / safeChannels
                if (srcFrames <= 0) {
                    return@withContext VsImportResult.Error("Falha ao calcular quadros do áudio.")
                }

                // Padroniza para Estéreo 48.000 Hz
                val targetRate = 48000
                val dstFrames = ((srcFrames.toLong() * targetRate) / safeRate).toInt()
                val stereo48k = ShortArray(dstFrames * 2)
                val ratio = srcFrames.toDouble() / maxOf(1, dstFrames).toDouble()

                for (i in 0 until dstFrames) {
                    val pos = i * ratio
                    val idx0 = pos.toInt().coerceIn(0, srcFrames - 1)
                    val idx1 = (idx0 + 1).coerceIn(0, srcFrames - 1)
                    val frac = (pos - idx0).toFloat()

                    val l0 = rawShorts[idx0 * safeChannels].toFloat()
                    val l1 = rawShorts[idx1 * safeChannels].toFloat()
                    val r0 = if (safeChannels > 1) rawShorts[idx0 * safeChannels + 1].toFloat() else l0
                    val r1 = if (safeChannels > 1) rawShorts[idx1 * safeChannels + 1].toFloat() else l1

                    stereo48k[i * 2] = (l0 + (l1 - l0) * frac).toInt().coerceIn(-32768, 32767).toShort()
                    stereo48k[i * 2 + 1] = (r0 + (r1 - r0) * frac).toInt().coerceIn(-32768, 32767).toShort()
                }

                val vsDir = File(context.filesDir, "vs_cache").apply { mkdirs() }
                val id = UUID.randomUUID().toString()
                val outFile = File(vsDir, "$id.pcm")
                val outByteBuffer = ByteBuffer.allocate(stereo48k.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                outByteBuffer.asShortBuffer().put(stereo48k)
                FileOutputStream(outFile).use { it.write(outByteBuffer.array()) }

                val displayName = resolveDisplayName(context, uri)
                    .substringBeforeLast('.')
                    .ifBlank { "Faixa VS" }
                val durationSec = dstFrames.toFloat() / targetRate.toFloat()

                VsImportResult.Success(
                    VsTrackItem(
                        id = id,
                        title = displayName,
                        filePath = outFile.absolutePath,
                        durationSec = durationSec,
                        sampleRate = targetRate,
                        formatInfo = "48 kHz Estéreo"
                    )
                )
            } catch (e: Exception) {
                VsImportResult.Error("Erro ao decodificar áudio: ${e.message ?: "formato incompatível"}")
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

    suspend fun loadCachedVsToEngine(track: VsTrackItem?): Boolean = withContext(Dispatchers.IO) {
        if (track == null) {
            NativeAudioBridge.unloadVsTrack()
            return@withContext false
        }
        val file = File(track.filePath)
        if (!file.exists() || file.length() <= 0L) {
            NativeAudioBridge.unloadVsTrack()
            return@withContext false
        }
        return@withContext try {
            val bytes = file.readBytes()
            val shorts = ShortArray(bytes.size / 2)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
            val frames = shorts.size / 2
            NativeAudioBridge.loadVsTrack(shorts, frames, 2)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (nameIdx >= 0 && cursor.moveToFirst()) {
                    return cursor.getString(nameIdx) ?: "Faixa VS"
                }
            }
        }
        return uri.lastPathSegment ?: "Faixa VS"
    }

    // Gravação WAV em background drenando o RingBuffer do C++ na taxa real da entrada
    suspend fun recordAudioLoop(
        context: Context,
        stereo: Boolean,
        sampleRate: Int,
        onElapsedSec: (Int) -> Unit
    ): File? = withContext(Dispatchers.IO) {
        val recDir = File(context.filesDir, "recordings").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val wavFile = File(recDir, "REC_$stamp.wav")
        val channels = if (stereo) 2 else 1
        val safeRate = maxOf(8000, sampleRate)

        var totalDataBytes = 0L
        val tempBuf = ShortArray(4096)
        val byteBuf = ByteBuffer.allocate(tempBuf.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        val startTime = System.currentTimeMillis()
        var lastReportedSec = -1

        try {
            FileOutputStream(wavFile).use { fos ->
                fos.write(ByteArray(44))

                while (currentCoroutineContext().isActive && NativeAudioBridge.isRecording()) {
                    val count = NativeAudioBridge.drainRecordingBuffer(tempBuf, tempBuf.size)
                    if (count > 0) {
                        byteBuf.clear()
                        for (i in 0 until count) {
                            byteBuf.putShort(tempBuf[i])
                        }
                        val bytesWritten = count * 2
                        fos.write(byteBuf.array(), 0, bytesWritten)
                        totalDataBytes += bytesWritten
                    } else {
                        delay(15)
                    }

                    val elapsed = ((System.currentTimeMillis() - startTime) / 1000L).toInt()
                    if (elapsed != lastReportedSec) {
                        lastReportedSec = elapsed
                        withContext(Dispatchers.Main) { onElapsedSec(elapsed) }
                    }
                }

                while (true) {
                    val count = NativeAudioBridge.drainRecordingBuffer(tempBuf, tempBuf.size)
                    if (count <= 0) break
                    byteBuf.clear()
                    for (i in 0 until count) byteBuf.putShort(tempBuf[i])
                    val bytesWritten = count * 2
                    fos.write(byteBuf.array(), 0, bytesWritten)
                    totalDataBytes += bytesWritten
                }
            }

            writeWavHeader(wavFile, totalDataBytes, safeRate, channels, 16)
            wavFile
        } catch (_: Exception) {
            null
        }
    }

    private fun writeWavHeader(
        file: File,
        totalAudioLen: Long,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int
    ) {
        val totalDataLen = totalAudioLen + 36
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8

        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(totalDataLen.toInt())
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate)
            putShort(blockAlign.toShort())
            putShort(bitsPerSample.toShort())
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(totalAudioLen.toInt())
        }

        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(0)
            raf.write(header.array())
        }
    }

    fun listRecordings(context: Context): List<File> {
        val recDir = File(context.filesDir, "recordings")
        if (!recDir.exists()) return emptyList()
        return recDir.listFiles { f -> f.isFile && f.extension.equals("wav", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    fun formatDuration(seconds: Float): String {
        val total = maxOf(0, seconds.toInt())
        val m = total / 60
        val s = total % 60
        return String.format(Locale.US, "%02d:%02d", m, s)
    }

    fun formatDurationMs(ms: Int): String = formatDuration(ms / 1000f)
}

class RecordingTimelinePlayer {
    private var mediaPlayer: MediaPlayer? = null
    var activeFilePath: String? = null
        private set

    fun playFile(file: File, onCompleted: () -> Unit) {
        if (activeFilePath == file.absolutePath && mediaPlayer != null) {
            mediaPlayer?.start()
            return
        }
        stop()
        try {
            val mp = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                setOnCompletionListener {
                    onCompleted()
                }
                start()
            }
            mediaPlayer = mp
            activeFilePath = file.absolutePath
        } catch (_: Exception) {
            stop()
        }
    }

    fun pause() {
        try {
            if (mediaPlayer?.isPlaying == true) {
                mediaPlayer?.pause()
            }
        } catch (_: Exception) {
        }
    }

    fun stop() {
        try {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        } catch (_: Exception) {
        }
        mediaPlayer = null
        activeFilePath = null
    }

    fun isPlaying(): Boolean = try {
        mediaPlayer?.isPlaying == true
    } catch (_: Exception) {
        false
    }

    fun getCurrentMs(): Int = try {
        mediaPlayer?.currentPosition ?: 0
    } catch (_: Exception) {
        0
    }

    fun getDurationMs(): Int = try {
        mediaPlayer?.duration ?: 0
    } catch (_: Exception) {
        0
    }

    fun seekToMs(ms: Int) {
        try {
            val dur = getDurationMs()
            if (dur > 0) {
                mediaPlayer?.seekTo(ms.coerceIn(0, dur))
            }
        } catch (_: Exception) {
        }
    }

    fun skipByMs(deltaMs: Int) {
        seekToMs(getCurrentMs() + deltaMs)
    }
}
