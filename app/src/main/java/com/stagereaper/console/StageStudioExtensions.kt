package com.stagereaper.console

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.ExifInterface
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.provider.OpenableColumns
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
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
import kotlin.math.roundToInt

data class HardwareRouteStatus(
    val isUsbConnected: Boolean,
    val usbName: String,
    val usbInputDeviceId: Int,
    val usbOutputDeviceId: Int,
    val builtInMicDeviceId: Int,
    val preferredOutputDeviceId: Int,
    val outputModeBadge: String,
    val inputLabel: String,
    val outputLabel: String,
    val bluetoothName: String
)

data class LyricSearchCandidate(
    val title: String,
    val artist: String,
    val plainLyrics: String,
    val syncedLines: List<SyncedLyricLine>,
    val hasSynced: Boolean
)

data class PitchReadout(
    val noteName: String,
    val octave: Int,
    val cents: Float
)

data class TunerPreset(
    val label: String,
    val noteLabel: String,
    val freqHz: Float
)

sealed class VsImportResult {
    data class Success(val track: VsTrackItem) : VsImportResult()
    data class Error(val message: String) : VsImportResult()
}

class RecordingTimelinePlayer {
    private var mediaPlayer: MediaPlayer? = null

    fun playFile(file: File, onFinished: () -> Unit) {
        stop()
        try {
            mediaPlayer = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                prepare()
                setOnCompletionListener {
                    onFinished()
                }
                start()
            }
        } catch (_: Exception) {
            stop()
            onFinished()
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

    fun isPlaying(): Boolean = try {
        mediaPlayer?.isPlaying == true
    } catch (_: Exception) {
        false
    }
}

object StageStudioExtensions {

    val GUITAR_TARGETS = listOf(
        TunerPreset("Cromático", "A4 = 440Hz", 440.0f),
        TunerPreset("6ª E2", "Mi Grave", 82.41f),
        TunerPreset("5ª A2", "Lá", 110.00f),
        TunerPreset("4ª D3", "Ré", 146.83f),
        TunerPreset("3ª G3", "Sol", 196.00f),
        TunerPreset("2ª B3", "Si", 246.94f),
        TunerPreset("1ª E4", "Mi Aguda", 329.63f),
        TunerPreset("Drop D", "D2 Grave", 73.42f)
    )

    val DRUM_TARGETS = listOf(
        TunerPreset("Bumbo 22\"", "60 Hz (B1)", 60.0f),
        TunerPreset("Surdo 16\"", "82 Hz (E2)", 82.4f),
        TunerPreset("Surdo 14\"", "98 Hz (G2)", 98.0f),
        TunerPreset("Tom 12\"", "130 Hz (C3)", 130.8f),
        TunerPreset("Tom 10\"", "165 Hz (E3)", 164.8f),
        TunerPreset("Caixa 14\"", "196 Hz (G3)", 196.0f)
    )

    private val NOTE_NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    fun analyzePitch(freqHz: Float): PitchReadout? {
        if (freqHz < 27.5f || freqHz > 4200f) return null
        val midiExact = 69.0 + 12.0 * (ln(freqHz.toDouble() / 440.0) / ln(2.0))
        val midiRound = midiExact.roundToInt()
        val cents = ((midiExact - midiRound) * 100.0).toFloat()
        val noteIndex = ((midiRound % 12) + 12) % 12
        val octave = (midiRound / 12) - 1
        return PitchReadout(
            noteName = NOTE_NAMES[noteIndex],
            octave = octave,
            cents = cents
        )
    }

    fun inspectHardware(context: Context): HardwareRouteStatus {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        val inputs = am?.getDevices(AudioManager.GET_DEVICES_INPUTS) ?: emptyArray()
        val outputs = am?.getDevices(AudioManager.GET_DEVICES_OUTPUTS) ?: emptyArray()

        val usbIn = inputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY)
        }
        val builtInMic = inputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC
        }

        val usbOut = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                    it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY)
        }

        val wiredOut = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
        }

        val btOut = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                    (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                            (it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                                    it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                                    it.type == AudioDeviceInfo.TYPE_BLE_BROADCAST))
        }

        val speakerOut = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        }

        val isUsb = usbIn != null || usbOut != null
        val rawUsbName = (usbIn?.productName ?: usbOut?.productName)?.toString()?.trim().orEmpty()
        val cleanUsbName = when {
            rawUsbName.isBlank() || rawUsbName.equals("SM-S931B", ignoreCase = true) -> "Interface USB"
            else -> rawUsbName
        }

        val rawBtName = btOut?.productName?.toString()?.trim().orEmpty()
        val cleanBtName = when {
            rawBtName.isBlank() || rawBtName.equals("SM-S931B", ignoreCase = true) -> "Fone Bluetooth"
            else -> rawBtName
        }

        val inLabel = when {
            usbIn != null -> "USB ($cleanUsbName)"
            else -> "Desligada (Blindada)"
        }

        val outBadge: String
        val outLabel: String
        val preferredOutId: Int

        when {
            usbOut != null -> {
                outBadge = "USB"
                outLabel = "Saída USB ($cleanUsbName)"
                preferredOutId = usbOut.id
            }
            wiredOut != null -> {
                outBadge = "Fone"
                outLabel = "Fone com Fio (P2)"
                preferredOutId = wiredOut.id
            }
            btOut != null -> {
                outBadge = "BT"
                outLabel = "Bluetooth ($cleanBtName)"
                preferredOutId = btOut.id
            }
            else -> {
                outBadge = "S25"
                outLabel = "Alto-falante S25"
                preferredOutId = speakerOut?.id ?: 0
            }
        }

        return HardwareRouteStatus(
            isUsbConnected = isUsb,
            usbName = cleanUsbName,
            usbInputDeviceId = usbIn?.id ?: 0,
            usbOutputDeviceId = usbOut?.id ?: 0,
            builtInMicDeviceId = builtInMic?.id ?: 0,
            preferredOutputDeviceId = preferredOutId,
            outputModeBadge = outBadge,
            inputLabel = inLabel,
            outputLabel = outLabel,
            bluetoothName = cleanBtName
        )
    }

    fun formatDuration(sec: Float): String {
        val total = sec.toInt().coerceAtLeast(0)
        val mins = total / 60
        val secs = total % 60
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }

    fun formatDurationMs(ms: Int): String {
        val totalSec = (ms / 1000).coerceAtLeast(0)
        val mins = totalSec / 60
        val secs = totalSec % 60
        return String.format(Locale.US, "%02d:%02d", mins, secs)
    }

    fun toSpotifyEmbedUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return null

        val uriRegex = Regex("^spotify:(track|album|playlist|episode|show):([a-zA-Z0-9]+)")
        uriRegex.find(trimmed)?.let { m ->
            val type = m.groupValues[1]
            val id = m.groupValues[2]
            return "https://open.spotify.com/embed/$type/$id?utm_source=generator&theme=0"
        }

        val webRegex = Regex("open\\.spotify\\.com/(?:intl-[a-zA-Z-]+/)?(track|album|playlist|episode|show)/([a-zA-Z0-9]+)")
        webRegex.find(trimmed)?.let { m ->
            val type = m.groupValues[1]
            val id = m.groupValues[2]
            return "https://open.spotify.com/embed/$type/$id?utm_source=generator&theme=0"
        }

        return null
    }

    fun toSpotifyNativeUri(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return null
        if (trimmed.startsWith("spotify:")) return trimmed

        val webRegex = Regex("open\\.spotify\\.com/(?:intl-[a-zA-Z-]+/)?(track|album|playlist|episode|show)/([a-zA-Z0-9]+)")
        webRegex.find(trimmed)?.let { m ->
            val type = m.groupValues[1]
            val id = m.groupValues[2]
            return "spotify:$type:$id"
        }
        return null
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

    suspend fun encodeAvatarToBase64(context: Context, uri: Uri): String? = withContext(Dispatchers.IO) {
        try {
            var orientation = ExifInterface.ORIENTATION_NORMAL
            try {
                context.contentResolver.openInputStream(uri)?.use { exifStream ->
                    val exif = ExifInterface(exifStream)
                    orientation = exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                }
            } catch (_: Exception) {
            }

            val input = context.contentResolver.openInputStream(uri) ?: return@withContext null
            val rawBitmap = input.use { BitmapFactory.decodeStream(it) } ?: return@withContext null

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.preScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.preScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    matrix.postRotate(90f)
                    matrix.preScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    matrix.postRotate(270f)
                    matrix.preScale(-1f, 1f)
                }
            }

            val oriented = if (!matrix.isIdentity) {
                Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
            } else {
                rawBitmap
            }

            val maxDim = 256
            val ratio = minOf(maxDim.toFloat() / oriented.width, maxDim.toFloat() / oriented.height, 1f)
            val scaled = Bitmap.createScaledBitmap(
                oriented,
                (oriented.width * ratio).toInt().coerceAtLeast(1),
                (oriented.height * ratio).toInt().coerceAtLeast(1),
                true
            )
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 84, out)
            Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
        } catch (_: Exception) {
            null
        }
    }

    private fun parseLrcInternal(lrcContent: String): List<SyncedLyricLine> {
        if (lrcContent.isBlank()) return emptyList()
        val lineRegex = Regex("\\[(\\d{1,2}):(\\d{2})(?:\\.(\\d{1,3}))?](.*)")
        val parsed = mutableListOf<SyncedLyricLine>()
        for (raw in lrcContent.lines()) {
            val match = lineRegex.find(raw.trim()) ?: continue
            val min = match.groupValues[1].toIntOrNull() ?: 0
            val sec = match.groupValues[2].toIntOrNull() ?: 0
            val fracStr = match.groupValues[3]
            val fracSec = when (fracStr.length) {
                0 -> 0f
                1 -> (fracStr.toIntOrNull() ?: 0) / 10f
                2 -> (fracStr.toIntOrNull() ?: 0) / 100f
                else -> (fracStr.take(3).toIntOrNull() ?: 0) / 1000f
            }
            val text = match.groupValues[4].trim()
            if (text.isNotEmpty()) {
                parsed.add(SyncedLyricLine(timeSec = min * 60f + sec + fracSec, text = text))
            }
        }
        return parsed.sortedBy { it.timeSec }
    }

    suspend fun searchLyricsOnline(title: String, artist: String): List<LyricSearchCandidate> =
        withContext(Dispatchers.IO) {
            val results = mutableListOf<LyricSearchCandidate>()
            try {
                val qTitle = URLEncoder.encode(title.trim(), "UTF-8")
                val qArtist = URLEncoder.encode(artist.trim(), "UTF-8")
                val urlStr = if (artist.isNotBlank()) {
                    "https://lrclib.net/api/search?track_name=$qTitle&artist_name=$qArtist"
                } else {
                    "https://lrclib.net/api/search?q=$qTitle"
                }
                val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 8000
                    readTimeout = 8000
                    setRequestProperty("User-Agent", "StageReaperConsole/1.0")
                }
                if (conn.responseCode == 200) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val arr = JSONArray(body)
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val trackName = obj.optString("trackName", title)
                        val artistName = obj.optString("artistName", "")
                        val plain = obj.optString("plainLyrics", "")
                        val syncedRaw = obj.optString("syncedLyrics", "")
                        val synced = parseLrcInternal(syncedRaw)
                        val effectivePlain = plain.ifBlank {
                            synced.joinToString("\n") { it.text }
                        }
                        if (effectivePlain.isNotBlank()) {
                            results.add(
                                LyricSearchCandidate(
                                    title = trackName,
                                    artist = artistName,
                                    plainLyrics = effectivePlain,
                                    syncedLines = synced,
                                    hasSynced = synced.isNotEmpty()
                                )
                            )
                        }
                    }
                }
                conn.disconnect()
            } catch (_: Exception) {
            }
            results
        }

    suspend fun loadCachedVsToEngine(track: VsTrackItem?): Boolean = withContext(Dispatchers.IO) {
        if (track == null || track.filePath.isBlank()) {
            NativeAudioBridge.unloadVsTrack()
            return@withContext false
        }
        val file = File(track.filePath)
        if (!file.exists()) {
            NativeAudioBridge.unloadVsTrack()
            return@withContext false
        }
        try {
            val totalShorts = (file.length() / 2L).toInt()
            if (totalShorts <= 0) return@withContext false
            val bytes = FileInputStream(file).use { it.readBytes() }
            val shorts = ShortArray(bytes.size / 2)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
            val numFrames = shorts.size / 2
            NativeAudioBridge.loadVsTrack(shorts, numFrames, 2)
            true
        } catch (_: Exception) {
            NativeAudioBridge.unloadVsTrack()
            false
        }
    }

    fun deleteVsCacheFile(track: VsTrackItem) {
        try {
            if (track.filePath.isNotBlank()) {
                val f = File(track.filePath)
                if (f.exists()) f.delete()
            }
        } catch (_: Exception) {
        }
    }

    suspend fun convertRecordingFileToVs(
        context: Context,
        wavFile: File,
        customTitle: String
    ): VsImportResult = withContext(Dispatchers.IO) {
        importAndConvertVs(context, Uri.fromFile(wavFile), customTitle.takeIf { it.isNotBlank() })
    }

    suspend fun importAndConvertVs(
        context: Context,
        uri: Uri,
        overrideTitle: String? = null
    ): VsImportResult =
        withContext(Dispatchers.IO) {
            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            try {
                val displayName = overrideTitle ?: resolveDisplayName(context, uri)
                extractor.setDataSource(context, uri, null)
                var audioTrackIdx = -1
                var format: MediaFormat? = null
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                    if (mime.startsWith("audio/")) {
                        audioTrackIdx = i
                        format = fmt
                        break
                    }
                }
                if (audioTrackIdx < 0 || format == null) {
                    return@withContext VsImportResult.Error("Nenhuma faixa de áudio encontrada neste arquivo.")
                }

                extractor.selectTrack(audioTrackIdx)
                val mime = format.getString(MediaFormat.KEY_MIME)!!
                val srcSampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                val srcChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

                codec = MediaCodec.createDecoderByType(mime).apply {
                    configure(format, null, null, 0)
                    start()
                }

                val pcmChunks = mutableListOf<ShortArray>()
                var totalDecodedShorts = 0
                val bufferInfo = MediaCodec.BufferInfo()
                var sawInputEos = false
                var sawOutputEos = false

                while (!sawOutputEos) {
                    if (!sawInputEos) {
                        val inIdx = codec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)!!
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

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    if (outIdx >= 0) {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && bufferInfo.size > 0) {
                            outBuf.position(bufferInfo.offset)
                            outBuf.limit(bufferInfo.offset + bufferInfo.size)
                            val shortCount = bufferInfo.size / 2
                            val chunk = ShortArray(shortCount)
                            outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(chunk)
                            pcmChunks.add(chunk)
                            totalDecodedShorts += shortCount
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            sawOutputEos = true
                        }
                    }
                }

                if (totalDecodedShorts == 0) {
                    return@withContext VsImportResult.Error("Falha ao decodificar o áudio selecionado.")
                }

                val rawInterleaved = ShortArray(totalDecodedShorts)
                var offset = 0
                for (c in pcmChunks) {
                    c.copyInto(rawInterleaved, offset)
                    offset += c.size
                }

                val stereo48k = convertToStereo48k(rawInterleaved, srcChannels, srcSampleRate)
                val outFrames = stereo48k.size / 2
                val durationSec = outFrames / 48000f

                val vsDir = File(context.filesDir, "vs_cache").apply { mkdirs() }
                val trackId = UUID.randomUUID().toString()
                val outFile = File(vsDir, "$trackId.pcm")

                val byteBuf = ByteBuffer.allocate(stereo48k.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                byteBuf.asShortBuffer().put(stereo48k)
                FileOutputStream(outFile).use { it.write(byteBuf.array()) }

                NativeAudioBridge.loadVsTrack(stereo48k, outFrames, 2)

                VsImportResult.Success(
                    VsTrackItem(
                        id = trackId,
                        title = displayName,
                        filePath = outFile.absolutePath,
                        durationSec = durationSec,
                        sampleRate = 48000,
                        formatInfo = "48 kHz Estéreo"
                    )
                )
            } catch (e: Exception) {
                VsImportResult.Error("Erro ao importar VS: ${e.message ?: "formato não suportado"}")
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

    private fun convertToStereo48k(input: ShortArray, srcChannels: Int, srcRate: Int): ShortArray {
        val ch = srcChannels.coerceAtLeast(1)
        val srcFrames = input.size / ch
        if (srcFrames <= 0) return ShortArray(0)

        val targetRate = 48000
        val outFrames = ((srcFrames.toLong() * targetRate) / srcRate.coerceAtLeast(8000)).toInt().coerceAtLeast(1)
        val output = ShortArray(outFrames * 2)

        for (i in 0 until outFrames) {
            val srcPos = (i.toDouble() * srcRate) / targetRate
            val idx0 = srcPos.toInt().coerceIn(0, srcFrames - 1)
            val idx1 = (idx0 + 1).coerceIn(0, srcFrames - 1)
            val frac = (srcPos - idx0).toFloat()

            val l0 = input[idx0 * ch].toFloat()
            val l1 = input[idx1 * ch].toFloat()
            val r0 = if (ch > 1) input[idx0 * ch + 1].toFloat() else l0
            val r1 = if (ch > 1) input[idx1 * ch + 1].toFloat() else l1

            val lVal = (l0 + (l1 - l0) * frac).roundToInt().coerceIn(-32768, 32767).toShort()
            val rVal = (r0 + (r1 - r0) * frac).roundToInt().coerceIn(-32768, 32767).toShort()

            output[i * 2] = lVal
            output[i * 2 + 1] = rVal
        }
        return output
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        var name: String? = null
        try {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && cursor.moveToFirst()) {
                    name = cursor.getString(idx)
                }
            }
        } catch (_: Exception) {
        }
        val raw = name ?: uri.lastPathSegment ?: "Backing Track"
        return raw.substringBeforeLast('.')
    }

    fun listRecordings(context: Context): List<File> {
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "recordings")
        if (!dir.exists()) return emptyList()
        return dir.listFiles { f -> f.isFile && f.extension.equals("wav", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    suspend fun recordAudioLoop(
        context: Context,
        stereo: Boolean,
        sampleRate: Int,
        onElapsedSec: (Int) -> Unit
    ) = withContext(Dispatchers.IO) {
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "recordings").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val outFile = File(dir, "StageRec_$stamp.wav")
        val channels = if (stereo) 2 else 1
        val safeRate = sampleRate.coerceIn(8000, 96000)

        var totalDataBytes = 0L
        val drainBuf = ShortArray(4096)
        val startMs = System.currentTimeMillis()
        var lastReportedSec = -1

        FileOutputStream(outFile).use { fos ->
            writeWavHeader(fos, safeRate, channels, 0L)

            while (isActive) {
                val pulled = NativeAudioBridge.drainRecordingBuffer(drainBuf, drainBuf.size)
                if (pulled > 0) {
                    val byteBuf = ByteBuffer.allocate(pulled * 2).order(ByteOrder.LITTLE_ENDIAN)
                    for (i in 0 until pulled) {
                        byteBuf.putShort(drainBuf[i])
                    }
                    fos.write(byteBuf.array())
                    totalDataBytes += pulled * 2L
                } else {
                    if (!NativeAudioBridge.isRecording()) break
                    delay(12L)
                }

                val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                if (elapsedSec != lastReportedSec) {
                    lastReportedSec = elapsedSec
                    withContext(Dispatchers.Main) {
                        onElapsedSec(elapsedSec)
                    }
                }
            }
            fos.flush()
        }

        try {
            RandomAccessFile(outFile, "rw").use { raf ->
                val byteRate = safeRate.toLong() * channels * 2L
                val blockAlign = (channels * 2).toShort()
                val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                    put("RIFF".toByteArray(Charsets.US_ASCII))
                    putInt((36L + totalDataBytes).toInt())
                    put("WAVE".toByteArray(Charsets.US_ASCII))
                    put("fmt ".toByteArray(Charsets.US_ASCII))
                    putInt(16)
                    putShort(1)
                    putShort(channels.toShort())
                    putInt(safeRate)
                    putInt(byteRate.toInt())
                    putShort(blockAlign)
                    putShort(16)
                    put("data".toByteArray(Charsets.US_ASCII))
                    putInt(totalDataBytes.toInt())
                }
                raf.seek(0L)
                raf.write(header.array())
            }
        } catch (_: Exception) {
        }
    }

    private fun writeWavHeader(fos: FileOutputStream, sampleRate: Int, channels: Int, dataLen: Long) {
        val byteRate = sampleRate.toLong() * channels * 2L
        val blockAlign = (channels * 2).toShort()
        val buf = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt((36L + dataLen).toInt())
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16)
            putShort(1)
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(byteRate.toInt())
            putShort(blockAlign)
            putShort(16)
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataLen.toInt())
        }
        fos.write(buf.array())
    }
}
