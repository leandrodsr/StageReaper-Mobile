package com.stagereaper.console

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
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
import android.os.Environment
import android.provider.OpenableColumns
import android.util.Base64
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class HardwareRouteStatus(
    val isUsbConnected: Boolean,
    val usbName: String,
    val inputLabel: String,
    val outputLabel: String
)

data class LyricSearchCandidate(
    val title: String,
    val artist: String,
    val plainLyrics: String,
    val syncedLines: List<SyncedLyricLine>,
    val hasSynced: Boolean
)

data class SpotifyImportedTrack(
    val title: String,
    val artist: String,
    val trackUrl: String,
    val referenceBpm: Float? = null
)

sealed class SpotifyPlaylistImportResult {
    data class Success(
        val playlistTitle: String,
        val tracks: List<SpotifyImportedTrack>
    ) : SpotifyPlaylistImportResult()

    data class Error(val message: String) : SpotifyPlaylistImportResult()
}

data class VsRankedCandidate(
    val track: VsTrackItem,
    val similarity: Float,
    val isSuggestedTopMatch: Boolean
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

/**
 * Resultado explícito da espera pela prontidão do beatmap do VS.
 * Estados pendentes (timeout/análise sem mapa) nunca são reportados como concluídos.
 */
sealed class VsBeatMapAwaitResult {
    data class Ready(val analysis: VsBeatMapAnalysis) : VsBeatMapAwaitResult()
    object TimedOut : VsBeatMapAwaitResult()
    object AnalysisFailed : VsBeatMapAwaitResult()
    object NoTrack : VsBeatMapAwaitResult()
    object EngineUnavailable : VsBeatMapAwaitResult()

    val analysisOrNull: VsBeatMapAnalysis?
        get() = (this as? Ready)?.analysis
}

sealed class VsImportResult {
    data class Success(val track: VsTrackItem) : VsImportResult()
    data class Error(val message: String) : VsImportResult()
}

data class FullBackupExportResult(
    val backupFile: File,
    val vsFilesCount: Int,
    val wavFilesCount: Int,
    val mp4FilesCount: Int
)

data class FullBackupUriExportResult(
    val vsFilesCount: Int,
    val wavFilesCount: Int,
    val mp4FilesCount: Int
)

data class FullBackupImportResult(
    val workspace: StageWorkspace,
    val restoredVsCount: Int,
    val restoredWavCount: Int,
    val restoredMp4Count: Int
)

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
    private val SPOTIFY_BASE62_ID_REGEX = Regex("^[a-zA-Z0-9]{22}$")

    fun hasEnoughStorage(context: Context, minRequiredBytes: Long = 50L * 1024L * 1024L): Boolean {
        return try {
            val targetDir = context.getExternalFilesDir(null) ?: context.filesDir
            targetDir.usableSpace >= minRequiredBytes
        } catch (_: Exception) {
            true
        }
    }

    fun readWavDurationMs(file: File): Int {
        if (!file.exists() || file.length() <= 44L) return 0
        return try {
            RandomAccessFile(file, "r").use { raf ->
                val riffHeader = ByteArray(12)
                if (raf.read(riffHeader) < 12) return 0
                val riffTag = String(riffHeader, 0, 4, Charsets.US_ASCII)
                val waveTag = String(riffHeader, 8, 4, Charsets.US_ASCII)
                if (riffTag != "RIFF" || waveTag != "WAVE") return 0

                var byteRate = 0
                var dataBytes = 0L
                val fileLen = raf.length()
                val chunkHeader = ByteArray(8)

                while (raf.filePointer + 8L <= fileLen) {
                    if (raf.read(chunkHeader) < 8) break
                    val chunkId = String(chunkHeader, 0, 4, Charsets.US_ASCII)
                    val chunkSize = ByteBuffer.wrap(chunkHeader, 4, 4)
                        .order(ByteOrder.LITTLE_ENDIAN)
                        .int
                        .toLong() and 0xFFFFFFFFL

                    if (chunkId == "fmt " && chunkSize >= 16L && raf.filePointer + 16L <= fileLen) {
                        val fmtBytes = ByteArray(16)
                        raf.readFully(fmtBytes)
                        byteRate = ByteBuffer.wrap(fmtBytes, 8, 4)
                            .order(ByteOrder.LITTLE_ENDIAN)
                            .int
                        val remaining = chunkSize - 16L
                        if (remaining > 0L) {
                            raf.seek((raf.filePointer + remaining).coerceAtMost(fileLen))
                        }
                    } else if (chunkId == "data") {
                        val availableData = (fileLen - raf.filePointer).coerceAtLeast(0L)
                        dataBytes = if (chunkSize in 1L..availableData) chunkSize else availableData
                        break
                    } else {
                        val paddedSize = if (chunkSize % 2L == 1L) chunkSize + 1L else chunkSize
                        val nextPos = raf.filePointer + paddedSize
                        if (nextPos > fileLen || nextPos <= raf.filePointer) break
                        raf.seek(nextPos)
                    }
                }

                if (byteRate > 0 && dataBytes > 0L) {
                    ((dataBytes * 1000L) / byteRate.toLong()).toInt()
                } else {
                    0
                }
            }
        } catch (_: Exception) {
            0
        }
    }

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

    // =========================================================================
    // NORMALIZAÇÃO, SIMILARIDADE E RANKING MANUAL DE VS (>= 80% NO TOPO)
    // =========================================================================

    fun normalizeTitleForMatch(raw: String): String {
        if (raw.isBlank()) return ""
        var text = Normalizer.normalize(raw.lowercase(Locale.getDefault()), Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        text = text.replace(Regex("\\.(wav|mp3|m4a|aac|ogg|flac|pcm)$"), "")
        text = text.replace(Regex("^stagerec[_\\s-]*\\d*[_\\s-]*"), "")
        text = text.replace(Regex("^\\d{1,3}\\s*[-._)]\\s*"), "")
        text = text.replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
        text = text.replace(Regex("\\b\\d{2,3}\\s*bpm\\b"), " ")
        text = text.replace(
            Regex("\\b(vs|click|backing\\s*track|playback|master|ensaio|gravacao|demo|instrumental|ao\\s*vivo|live|stereo|mono|48khz|44khz|bpm)\\b"),
            " "
        )
        text = text.replace(Regex("[^a-z0-9\\s]"), " ")
        return text.trim().replace(Regex("\\s+"), " ")
    }

    fun computeTitleSimilarity(a: String, b: String): Float {
        val normA = normalizeTitleForMatch(a)
        val normB = normalizeTitleForMatch(b)
        if (normA.length < 2 || normB.length < 2) return 0f
        if (normA == normB) return 1.0f

        val maxLen = maxOf(normA.length, normB.length)
        val dist = levenshteinDistance(normA, normB)
        val editSim = (1.0f - (dist.toFloat() / maxLen.toFloat())).coerceIn(0f, 1f)

        val tokensA = normA.split(' ').filter { it.length >= 2 }
        val tokensB = normB.split(' ').filter { it.length >= 2 }
        if (tokensA.isEmpty() || tokensB.isEmpty()) return editSim

        val setA = tokensA.toSet()
        val setB = tokensB.toSet()
        val intersectionCount = setA.intersect(setB).size
        val minTokenCount = minOf(setA.size, setB.size)

        val containmentBonus = if (minTokenCount >= 2 && intersectionCount == minTokenCount) {
            0.85f + (0.15f * (minTokenCount.toFloat() / maxOf(setA.size, setB.size).toFloat()))
        } else if (minTokenCount == 1 && intersectionCount == 1 && (normB.contains(normA) || normA.contains(normB))) {
            0.82f
        } else {
            val unionCount = setA.union(setB).size.coerceAtLeast(1)
            (intersectionCount.toFloat() / unionCount.toFloat())
        }

        return maxOf(editSim, containmentBonus).coerceIn(0f, 1f)
    }

    fun rankVsCandidatesForSong(
        songTitle: String,
        vsLibrary: List<VsTrackItem>,
        topThreshold: Float = 0.80f
    ): List<VsRankedCandidate> {
        if (vsLibrary.isEmpty()) return emptyList()
        return vsLibrary.map { vs ->
            val score = if (songTitle.isBlank()) {
                0f
            } else {
                maxOf(
                    computeTitleSimilarity(songTitle, vs.title),
                    computeTitleSimilarity(songTitle, vs.originalFileName)
                )
            }
            VsRankedCandidate(
                track = vs,
                similarity = score,
                isSuggestedTopMatch = score >= topThreshold
            )
        }.sortedWith(
            compareByDescending<VsRankedCandidate> { it.isSuggestedTopMatch }
                .thenByDescending { if (it.isSuggestedTopMatch) it.similarity else 0f }
                .thenBy { it.track.title.lowercase(Locale.getDefault()) }
        )
    }

    fun getRankedVsForSong(song: SetlistSong, band: BandProfile): List<VsRankedCandidate> {
        return rankVsCandidatesForSong(song.title, band.vsLibrary, topThreshold = 0.80f)
    }

    fun <T> findBestStrictMatch(
        queryTitle: String,
        candidates: List<T>,
        titleSelector: (T) -> String,
        minSimilarity: Float = 0.85f
    ): T? {
        if (queryTitle.isBlank() || candidates.isEmpty()) return null
        var bestItem: T? = null
        var bestScore = 0f
        for (item in candidates) {
            val score = computeTitleSimilarity(queryTitle, titleSelector(item))
            if (score >= minSimilarity && score > bestScore) {
                bestScore = score
                bestItem = item
            }
        }
        return bestItem
    }

    private fun levenshteinDistance(s1: String, s2: String): Int {
        val m = s1.length
        val n = s2.length
        val dp = IntArray(n + 1) { it }
        for (i in 1..m) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..n) {
                val temp = dp[j]
                val cost = if (s1[i - 1] == s2[j - 1]) 0 else 1
                dp[j] = minOf(
                    dp[j] + 1,
                    dp[j - 1] + 1,
                    prev + cost
                )
                prev = temp
            }
        }
        return dp[n]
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
        val usbOut = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET ||
                (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY)
        }

        val wiredOut = outputs.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET || it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES
        }

        val isUsb = usbIn != null || usbOut != null
        val rawUsbName = (usbIn?.productName ?: usbOut?.productName)?.toString()?.trim().orEmpty()
        val cleanUsbName = when {
            rawUsbName.isBlank() || rawUsbName.equals("SM-S931B", ignoreCase = true) -> "Interface USB"
            else -> rawUsbName
        }

        val inLabel = if (usbIn != null) "USB Momix" else "Mic S25"
        val outLabel = when {
            usbOut != null -> "Saída USB"
            wiredOut != null -> "Fone P2"
            else -> "Alto-falante"
        }

        return HardwareRouteStatus(
            isUsbConnected = isUsb,
            usbName = cleanUsbName,
            inputLabel = inLabel,
            outputLabel = outLabel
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

    // =========================================================================
    // SPOTIFY: LINKS DE FAIXAS, IMPORTAÇÃO DE PLAYLIST E BPM BASELINE
    // =========================================================================

    fun toSpotifyEmbedUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return null

        val uriRegex = Regex("^spotify:(?:user:[^:]+:)?(track|album|playlist|episode|show):([a-zA-Z0-9]+)")
        uriRegex.find(trimmed)?.let { m ->
            val type = m.groupValues[1]
            val id = m.groupValues[2]
            return "https://open.spotify.com/embed/$type/$id?utm_source=generator&theme=0"
        }

        val webRegex = Regex("open\\.spotify\\.com/(?:intl-[a-zA-Z-]+/)?(?:user/[^/]+/)?(track|album|playlist|episode|show)/([a-zA-Z0-9]+)")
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

        val webRegex = Regex("open\\.spotify\\.com/(?:intl-[a-zA-Z-]+/)?(?:user/[^/]+/)?(track|album|playlist|episode|show)/([a-zA-Z0-9]+)")
        webRegex.find(trimmed)?.let { m ->
            val type = m.groupValues[1]
            val id = m.groupValues[2]
            return "spotify:$type:$id"
        }
        return null
    }

    private fun extractSpotifyIdAndType(rawUrl: String): Pair<String, String>? {
        val trimmed = rawUrl.trim()
        Regex("^spotify:(?:user:[^:]+:)?(playlist|album|track):([a-zA-Z0-9]+)").find(trimmed)?.let {
            return it.groupValues[1] to it.groupValues[2]
        }
        Regex("open\\.spotify\\.com/(?:intl-[a-zA-Z-]+/)?(?:user/[^/]+/)?(playlist|album|track)/([a-zA-Z0-9]+)").find(trimmed)?.let {
            return it.groupValues[1] to it.groupValues[2]
        }
        return null
    }

    private fun extractSpotifyTrackId(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) return null
        if (SPOTIFY_BASE62_ID_REGEX.matches(trimmed)) return trimmed
        Regex("spotify:track:([a-zA-Z0-9]{22})").find(trimmed)?.let {
            return it.groupValues[1]
        }
        Regex("open\\.spotify\\.com/(?:intl-[a-zA-Z-]+/)?track/([a-zA-Z0-9]{22})").find(trimmed)?.let {
            return it.groupValues[1]
        }
        return null
    }

    private fun decodeHtmlEntities(raw: String): String {
        return raw
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&#x27;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("\\u0026", "&")
            .replace("\\/", "/")
            .trim()
    }

    private fun findEntityObjectRecursive(node: Any?): JSONObject? {
        when (node) {
            is JSONObject -> {
                if (node.has("trackList") && node.optJSONArray("trackList") != null) {
                    return node
                }
                val keys = node.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val found = findEntityObjectRecursive(node.opt(key))
                    if (found != null) return found
                }
            }
            is JSONArray -> {
                for (i in 0 until node.length()) {
                    val found = findEntityObjectRecursive(node.opt(i))
                    if (found != null) return found
                }
            }
        }
        return null
    }

    private fun extractArtistsLabel(item: JSONObject): String {
        val direct = decodeHtmlEntities(
            item.optString("subtitle", "")
                .ifBlank { item.optString("artist", "") }
                .ifBlank { item.optString("artistName", "") }
        )
        if (direct.isNotBlank()) return direct

        val artistsArr = item.optJSONArray("artists") ?: return ""
        val names = mutableListOf<String>()
        for (i in 0 until artistsArr.length()) {
            val aObj = artistsArr.optJSONObject(i)
            val aName = if (aObj != null) {
                aObj.optString("name", "")
            } else {
                artistsArr.optString(i, "")
            }
            val clean = decodeHtmlEntities(aName)
            if (clean.isNotBlank()) names.add(clean)
        }
        return names.joinToString(", ")
    }

    private fun resolveTrackIdFromItem(item: JSONObject): String? {
        val candidates = listOf(
            item.optString("uri", ""),
            item.optString("href", ""),
            item.optString("url", ""),
            item.optJSONObject("external_urls")?.optString("spotify", "").orEmpty(),
            item.optString("id", ""),
            item.optString("uid", "")
        )
        for (c in candidates) {
            val id = extractSpotifyTrackId(c)
            if (!id.isNullOrBlank()) return id
        }
        return null
    }

    private fun queryDeezerBpm(query: String): Float? {
        return try {
            val encodedQ = URLEncoder.encode(query, "UTF-8")
            val url = URL("https://api.deezer.com/search?q=$encodedQ&limit=4")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 3500
                readTimeout = 3500
                setRequestProperty("User-Agent", "StageReaperConsole/1.0")
            }
            if (conn.responseCode != 200) {
                conn.disconnect()
                return null
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            conn.disconnect()

            val data = JSONObject(body).optJSONArray("data") ?: return null
            for (i in 0 until data.length()) {
                val trackObj = data.optJSONObject(i) ?: continue
                val bpm = trackObj.optDouble("bpm", 0.0).toFloat()
                if (bpm in 40f..280f) {
                    return bpm.roundToInt().toFloat()
                }
            }
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun lookupReferenceBpmOnline(title: String, artist: String): Float? {
        if (title.isBlank()) return null
        val cleanTitle = title
            .replace(Regex("\\([^)]*\\)|\\[[^]]*]"), " ")
            .replace(Regex("\\s-\\s.*$"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val cleanArtist = artist.substringBefore(',').trim()
        val strictQuery = if (cleanArtist.isNotBlank()) {
            "track:\"$cleanTitle\" artist:\"$cleanArtist\""
        } else {
            "\"$cleanTitle\""
        }
        queryDeezerBpm(strictQuery)?.let { return it }

        if (cleanArtist.isNotBlank()) {
            queryDeezerBpm("$cleanTitle $cleanArtist")?.let { return it }
        }
        return queryDeezerBpm(cleanTitle)
    }

    fun createSetlistSongsFromSpotify(
        tracks: List<SpotifyImportedTrack>,
        defaultBpm: Float = 120f,
        defaultTimeSigNum: Int = 4,
        defaultTimeSigDen: Int = 4
    ): List<SetlistSong> {
        val safeDefaultBpm = defaultBpm.coerceIn(30f, 300f)
        val safeNum = defaultTimeSigNum.coerceIn(2, 12)
        val safeDen = if (defaultTimeSigDen == 8) 8 else 4
        return tracks.map { track ->
            SetlistSong(
                title = track.title.trim(),
                artist = track.artist.trim(),
                bpm = (track.referenceBpm ?: safeDefaultBpm).coerceIn(30f, 300f),
                timeSigNum = safeNum,
                timeSigDen = safeDen,
                spotifyUrl = track.trackUrl.trim(),
                vsTrackId = null
            )
        }
    }

    suspend fun importSpotifyPlaylist(rawUrl: String): SpotifyPlaylistImportResult =
        withContext(Dispatchers.IO) {
            val trimmed = rawUrl.trim()
            if (trimmed.isBlank()) {
                return@withContext SpotifyPlaylistImportResult.Error("Cole o link de uma playlist pública do Spotify.")
            }

            var resolvedUrl = trimmed
            if (resolvedUrl.contains("spotify.link") || resolvedUrl.contains("spoti.fi") || resolvedUrl.contains("spotify.app.link")) {
                try {
                    val conn = (URL(resolvedUrl).openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = true
                        connectTimeout = 8000
                        readTimeout = 8000
                        setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36")
                    }
                    conn.responseCode
                    resolvedUrl = conn.url.toString()
                    conn.disconnect()
                } catch (_: Exception) {
                }
            }

            val (collectionType, collectionId) = extractSpotifyIdAndType(resolvedUrl)
                ?: return@withContext SpotifyPlaylistImportResult.Error("Link inválido. Cole o link de uma playlist ou álbum do Spotify.")

            try {
                val embedUrl = "https://open.spotify.com/embed/$collectionType/$collectionId?utm_source=generator"
                val conn = (URL(embedUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 10000
                    readTimeout = 10000
                    setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36")
                    setRequestProperty("Accept-Language", "pt-BR,pt;q=0.9,en-US;q=0.8")
                }

                if (conn.responseCode != 200) {
                    val code = conn.responseCode
                    conn.disconnect()
                    return@withContext SpotifyPlaylistImportResult.Error("Spotify retornou código $code. Verifique se a playlist está pública.")
                }

                val html = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val rawTracks = mutableListOf<SpotifyImportedTrack>()
                val seenKeys = mutableSetOf<String>()
                var playlistTitle = "Playlist Spotify"

                val scriptJsonRegex = Regex("""<script[^>]*type="application/json"[^>]*>(.*?)</script>""", RegexOption.DOT_MATCHES_ALL)
                for (scriptMatch in scriptJsonRegex.findAll(html)) {
                    try {
                        val root = JSONObject(scriptMatch.groupValues[1])
                        val entity = findEntityObjectRecursive(root) ?: continue
                        val pName = decodeHtmlEntities(entity.optString("name", "").ifBlank { entity.optString("title", "") })
                        if (pName.isNotBlank()) playlistTitle = pName

                        val trackList = entity.optJSONArray("trackList") ?: JSONArray()
                        for (i in 0 until trackList.length()) {
                            val item = trackList.optJSONObject(i) ?: continue
                            val title = decodeHtmlEntities(item.optString("title", "").ifBlank { item.optString("name", "") })
                            val artist = extractArtistsLabel(item)
                            val trackId = resolveTrackIdFromItem(item)
                            val rawTempo = item.optDouble("tempo", item.optDouble("bpm", 0.0)).toFloat()
                            val refBpm = rawTempo.takeIf { it in 40f..280f }?.roundToInt()?.toFloat()

                            if (title.isNotBlank()) {
                                val fullTrackUrl = if (!trackId.isNullOrBlank()) {
                                    "https://open.spotify.com/track/$trackId"
                                } else {
                                    "https://open.spotify.com/$collectionType/$collectionId"
                                }
                                val uniqueKey = if (!trackId.isNullOrBlank()) {
                                    "id:$trackId"
                                } else {
                                    "meta:${title.lowercase()}|${artist.lowercase()}"
                                }
                                if (seenKeys.add(uniqueKey)) {
                                    rawTracks.add(
                                        SpotifyImportedTrack(
                                            title = title,
                                            artist = artist,
                                            trackUrl = fullTrackUrl,
                                            referenceBpm = refBpm
                                        )
                                    )
                                }
                            }
                        }
                        if (rawTracks.isNotEmpty()) break
                    } catch (_: Exception) {
                    }
                }

                if (rawTracks.isEmpty()) {
                    val itemBlockRegex = Regex("""\{[^{}]*"uri"\s*:\s*"spotify:track:([a-zA-Z0-9]{22})"[^{}]*\}""")
                    val titleFieldRegex = Regex("""(?:"title"|"name")\s*:\s*"([^"]+)"""")
                    val subtitleFieldRegex = Regex("""(?:"subtitle"|"artist")\s*:\s*"([^"]*)"""")

                    for (blockMatch in itemBlockRegex.findAll(html)) {
                        val block = blockMatch.value
                        val id = blockMatch.groupValues[1]
                        val title = titleFieldRegex.find(block)?.groupValues?.get(1)?.let { decodeHtmlEntities(it) }.orEmpty()
                        val artist = subtitleFieldRegex.find(block)?.groupValues?.get(1)?.let { decodeHtmlEntities(it) }.orEmpty()
                        val fullTrackUrl = "https://open.spotify.com/track/$id"
                        if (title.isNotBlank() && seenKeys.add("id:$id")) {
                            rawTracks.add(
                                SpotifyImportedTrack(
                                    title = title,
                                    artist = artist,
                                    trackUrl = fullTrackUrl,
                                    referenceBpm = null
                                )
                            )
                        }
                    }
                }

                if (rawTracks.isEmpty()) {
                    return@withContext SpotifyPlaylistImportResult.Error("Nenhuma música encontrada. Confira se a playlist é pública.")
                }

                val semaphore = Semaphore(4)
                val enrichedTracks = coroutineScope {
                    rawTracks.mapIndexed { index, track ->
                        async {
                            if (track.referenceBpm != null || index >= 40) {
                                track
                            } else {
                                semaphore.withPermit {
                                    val foundBpm = lookupReferenceBpmOnline(track.title, track.artist)
                                    if (foundBpm != null) track.copy(referenceBpm = foundBpm) else track
                                }
                            }
                        }
                    }.awaitAll()
                }

                SpotifyPlaylistImportResult.Success(
                    playlistTitle = playlistTitle,
                    tracks = enrichedTracks
                )
            } catch (e: Exception) {
                SpotifyPlaylistImportResult.Error("Falha ao importar playlist: ${e.message ?: "verifique a internet"}")
            }
        }

    // =========================================================================
    // ANALISADOR OFFLINE EM 3 PASSADAS (PONTE COM SMARTBEATFLYWHEEL C++ + FALLBACK)
    // =========================================================================

    fun buildBeatMapPayloadJson(
        bpm: Float,
        durationSec: Float,
        timeSigNum: Int = 4,
        timeSigDen: Int = 4,
        subdivision: Int = 1,
        firstBeatSample: Long = 0L,
        sampleRate: Int = 48000
    ): String {
        if (bpm !in 30f..300f || durationSec <= 0f) return ""
        return try {
            val safeSr = sampleRate.coerceAtLeast(8000)
            val safeFirstSample = firstBeatSample.coerceAtLeast(0L)
            val firstBeatSec = safeFirstSample.toDouble() / safeSr.toDouble()
            // Pulso do clique (BPM em semínimas; 6/8 em colcheias = meia semínima) — mesma regra do motor
            val beatIntervalSec = (60.0 / bpm.toDouble()) *
                BeatMapReviewEditor.pulseUnitQuarters(timeSigNum, timeSigDen, NativeAudioBridge.SIX_EIGHT_SIX_EIGHTHS)
            val playableSec = (durationSec.toDouble() - firstBeatSec).coerceAtLeast(0.0)
            val totalBeats = (playableSec / beatIntervalSec).toInt().coerceIn(0, 4096)
            val beatsArr = JSONArray()
            for (b in 0 until totalBeats) {
                val timeSec = firstBeatSec + (b * beatIntervalSec)
                val beatInBar = (b % timeSigNum.coerceAtLeast(1)) + 1
                beatsArr.put(
                    JSONObject().apply {
                        put("index", b)
                        put("timeSec", String.format(Locale.US, "%.4f", timeSec).toDouble())
                        put("beatInBar", beatInBar)
                        put("downbeat", beatInBar == 1)
                    }
                )
            }
            JSONObject().apply {
                put("version", 2)
                put("primaryBpm", bpm.toDouble())
                put("bpm", bpm.toDouble())
                put("primaryTimeSigNumerator", timeSigNum)
                put("primaryTimeSigDenominator", timeSigDen)
                put("timeSigNum", timeSigNum)
                put("timeSigDen", timeSigDen)
                put("detectedSubdivision", subdivision)
                put("subdivision", subdivision)
                put("firstBeatSample", safeFirstSample)
                put("durationSec", durationSec.toDouble())
                put("beats", beatsArr)
            }.toString()
        } catch (_: Exception) {
            ""
        }
    }

    /**
     * Fallback offline de 3 passadas em Kotlin puro (0% a 100% da faixa, pulando silêncio inicial
     * e com prova anti-2x/0.5x) usado apenas se a biblioteca nativa C++ não estiver carregada.
     */
    private fun detectBpmFromStereo48k(stereo48k: ShortArray): Float? {
        val totalShorts = stereo48k.size
        val totalFrames = totalShorts / 2
        if (totalFrames < 48000 * 4) return null

        val sampleRate = 48000
        val hop = 480
        val envRate = sampleRate / hop // 100 Hz
        val envLen = totalFrames / hop
        if (envLen < 400) return null

        // Passada 1: Varredura completa (0% a 100%) e detecção do início/fim audível
        val env = FloatArray(envLen)
        var maxEnv = 0f
        for (i in 0 until envLen) {
            var sum = 0f
            val base = i * hop * 2
            var k = 0
            while (k < hop * 2 && base + k + 1 < totalShorts) {
                val mono = (abs(stereo48k[base + k].toInt()) + abs(stereo48k[base + k + 1].toInt())) * 0.5f
                sum += mono
                k += 8
            }
            env[i] = sum
            if (sum > maxEnv) maxEnv = sum
        }
        if (maxEnv <= 1e-4f) return null

        val silenceThresh = maxEnv * 0.035f
        var startHop = 0
        while (startHop < envLen - 300 && env[startHop] < silenceThresh) {
            startHop++
        }
        var endHop = envLen - 1
        while (endHop > startHop + 300 && env[endHop] < silenceThresh) {
            endHop--
        }

        val activeLen = endHop - startHop + 1
        if (activeLen < 300) return null

        val onset = FloatArray(activeLen)
        for (i in 1 until activeLen) {
            val diff = env[startHop + i] - env[startHop + i - 1]
            onset[i] = if (diff > 0f) diff else 0f
        }

        // Passada 2: Autocorrelação multi-lag na faixa audível inteira + prova anti-dobro/metade
        val minLag = (envRate * 60f / 200f).roundToInt().coerceAtLeast(1)
        val maxLag = (envRate * 60f / 58f).roundToInt().coerceAtMost(activeLen / 2)
        if (maxLag <= minLag) return null

        val rawCorr = FloatArray(maxLag + 1)
        var bestLag = 0
        var bestScore = -1f

        for (lag in minLag..maxLag) {
            var dot = 0.0
            var normA = 0.0
            var normB = 0.0
            val limit = activeLen - lag
            for (i in 0 until limit) {
                val a = onset[i].toDouble()
                val b = onset[i + lag].toDouble()
                dot += a * b
                normA += a * a
                normB += b * b
            }
            val normCorr = (dot / (sqrt(normA * normB) + 1e-12)).toFloat()
            rawCorr[lag] = normCorr

            val candBpm = (60f * envRate) / lag.toFloat()
            val z = (candBpm - 116f) / 36f
            val prior = exp(-0.5f * z * z)
            val weighted = normCorr * (0.64f + 0.36f * prior)

            if (weighted > bestScore) {
                bestScore = weighted
                bestLag = lag
            }
        }

        if (bestLag <= 0) return null

        val initialBpm = (60f * envRate) / bestLag.toFloat()
        if (initialBpm > 154f) {
            val doubleLag = bestLag * 2
            if (doubleLag <= maxLag) {
                val lo = maxOf(minLag, doubleLag - 1)
                val hi = minOf(maxLag, doubleLag + 1)
                var subBest = lo
                for (k in (lo + 1)..hi) {
                    if (rawCorr[k] > rawCorr[subBest]) subBest = k
                }
                if (rawCorr[subBest] >= 0.72f * rawCorr[bestLag]) {
                    bestLag = subBest
                }
            }
        } else if (initialBpm < 76f) {
            val halfLag = (bestLag * 0.5f).roundToInt()
            if (halfLag >= minLag) {
                val lo = maxOf(minLag, halfLag - 1)
                val hi = minOf(maxLag, halfLag + 1)
                var subBest = lo
                for (k in (lo + 1)..hi) {
                    if (rawCorr[k] > rawCorr[subBest]) subBest = k
                }
                if (rawCorr[subBest] >= 0.82f * rawCorr[bestLag]) {
                    bestLag = subBest
                }
            }
        }

        var detected = (60f * envRate) / bestLag.toFloat()
        while (detected < 62f) detected *= 2f
        while (detected > 190f) detected *= 0.5f
        return (detected * 10f).roundToInt() / 10f
    }

    /**
     * Aguarda, fora da UI thread e com timeout/cancelamento, que o mapa do VS seja publicado
     * pelo analisador offline em 3 passadas do motor nativo:
     * 1. Varredura 0%..100% (pulando silêncio inicial, percussivo + melódico)
     * 2. Prova real de BPM (anti-dobro / anti-metade)
     * 3. Fórmula de compasso (4/4, 3/4, 6/8) e Ponto Zero (Tempo 1)
     *
     * `loadVsTrack` só inicia o carregamento/análise; leitura, exportação e salvamento do mapa
     * devem passar por aqui. Retorna cedo se a análise terminar sem mapa ou o VS for descarregado.
     */
    suspend fun awaitVsBeatMapReady(
        timeoutMs: Long = 60_000L,
        waitForCurrentAnalysis: Boolean = false
    ): VsBeatMapAwaitResult = withContext(Dispatchers.IO) {
        val deadlineNanos = System.nanoTime() + timeoutMs.coerceAtLeast(0L) * 1_000_000L
        var result: VsBeatMapAwaitResult? = null
        while (result == null) {
            ensureActive()
            result = when (NativeAudioBridge.getVsBeatMapReadiness()) {
                VsBeatMapReadiness.ENGINE_UNAVAILABLE -> VsBeatMapAwaitResult.EngineUnavailable
                VsBeatMapReadiness.NO_TRACK -> VsBeatMapAwaitResult.NoTrack
                VsBeatMapReadiness.FAILED -> VsBeatMapAwaitResult.AnalysisFailed
                VsBeatMapReadiness.READY -> {
                    val stillAnalyzing = waitForCurrentAnalysis && NativeAudioBridge.isVsBeatMapAnalysisBusy()
                    // Se o mapa for trocado entre a checagem e a leitura, a análise vem null e segue aguardando.
                    if (stillAnalyzing) null else NativeAudioBridge.getVsBeatMapAnalysis()?.let {
                        VsBeatMapAwaitResult.Ready(it)
                    }
                }
                VsBeatMapReadiness.ANALYZING -> null
            }
            if (result == null) {
                if (System.nanoTime() >= deadlineNanos) {
                    result = VsBeatMapAwaitResult.TimedOut
                } else {
                    delay(25L)
                }
            }
        }
        result
    }

    /**
     * Atalho compatível: retorna a análise somente quando o mapa estiver realmente pronto,
     * ou null em timeout/falha/cancelamento de estado (nunca um mapa pendente).
     */
    suspend fun awaitVsBeatMapAnalysis(
        timeoutMs: Long = 60_000L,
        waitForCurrentAnalysis: Boolean = false
    ): VsBeatMapAnalysis? = awaitVsBeatMapReady(timeoutMs, waitForCurrentAnalysis).analysisOrNull

    suspend fun analyzeVsTrackThreePass(
        track: VsTrackItem?,
        forceVariableMap: Boolean = false
    ): VsBeatMapAnalysis? = withContext(Dispatchers.IO) {
        if (track == null || track.filePath.isBlank()) return@withContext null
        val loaded = loadCachedVsToEngine(track)
        if (!loaded || !NativeAudioBridge.isLoaded) return@withContext null

        if (forceVariableMap) {
            NativeAudioBridge.reanalyzeCurrentVs(true)
        }
        awaitVsBeatMapAnalysis(waitForCurrentAnalysis = forceVariableMap)
    }

    suspend fun detectBpmFromVsFile(track: VsTrackItem?): Float? = withContext(Dispatchers.IO) {
        if (track == null || track.filePath.isBlank()) return@withContext null
        val savedTempoTrusted = runCatching {
            val savedMap = if (track.beatMapPayload.isNotBlank()) JSONObject(track.beatMapPayload) else JSONObject()
            savedMap.optBoolean("isUserVerified", false) || savedMap.optBoolean("rhythmicConfidenceHigh", false)
        }.getOrDefault(false)
        if (savedTempoTrusted && track.detectedBpm in 30f..300f) return@withContext track.detectedBpm

        val threePass = analyzeVsTrackThreePass(track, forceVariableMap = false)
        if (threePass != null) {
            return@withContext threePass.bpm.takeIf {
                (threePass.isConfidenceHigh || threePass.isUserVerified) && it in 30f..300f
            }
        }

        val file = File(track.filePath)
        if (!file.exists()) return@withContext null
        try {
            val bytes = FileInputStream(file).use { it.readBytes() }
            val shorts = ShortArray(bytes.size / 2)
            ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
            detectBpmFromStereo48k(shorts)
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
                Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true).also {
                    if (it !== rawBitmap) rawBitmap.recycle()
                }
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
            if (scaled !== oriented) {
                oriented.recycle()
            }
            val out = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 84, out)
            scaled.recycle()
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

            // Apenas INICIA o carregamento: o PCM entra no motor e o analisador offline em 3 passadas
            // roda em thread própria no C++. O mapa só pode ser lido após awaitVsBeatMapReady().
            NativeAudioBridge.loadVsTrack(shorts, numFrames, 2)

            // Se o músico já conferiu e salvou um mapa manual (.beatmap.json), restaura esse ajuste fino.
            // O import publica o mapa verificado e descarta a análise automática em andamento.
            if (isUserVerifiedBeatMapPayload(track.beatMapPayload)) {
                NativeAudioBridge.importVsBeatMapJson(track.beatMapPayload)
            }
            true
        } catch (_: Exception) {
            NativeAudioBridge.unloadVsTrack()
            false
        }
    }

    /** Lê o payload salvo como JSON (o C++ exporta `"isUserVerified": true` com espaço). */
    private fun isUserVerifiedBeatMapPayload(payload: String): Boolean {
        if (payload.isBlank()) return false
        return runCatching { JSONObject(payload).optBoolean("isUserVerified", false) }.getOrDefault(false)
    }

    suspend fun loadRecordingFileToEngine(context: Context, wavFile: File?): Boolean =
        withContext(Dispatchers.IO) {
            if (wavFile == null || !wavFile.exists()) {
                NativeAudioBridge.unloadVsTrack()
                return@withContext false
            }
            val decoded = decodeUriToStereo48k(context, Uri.fromFile(wavFile))
            if (decoded == null || decoded.isEmpty()) {
                NativeAudioBridge.unloadVsTrack()
                return@withContext false
            }
            val frames = decoded.size / 2
            NativeAudioBridge.loadVsTrack(decoded, frames, 2)
            true
        }

    fun deleteVsCacheFile(track: VsTrackItem) {
        try {
            if (track.filePath.isBlank()) return
            val f = File(track.filePath)
            if (f.exists()) f.delete()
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
            try {
                if (!hasEnoughStorage(context, 40L * 1024L * 1024L)) {
                    return@withContext VsImportResult.Error("Espaço insuficiente no celular para importar o VS (mínimo 40 MB livres).")
                }

                runCatching {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
                val rawFileName = resolveRawFileName(context, uri)
                val displayName = overrideTitle ?: rawFileName.substringBeforeLast('.')
                val stereo48k = decodeUriToStereo48k(context, uri)
                    ?: return@withContext VsImportResult.Error("Falha ao decodificar o áudio selecionado.")

                val outFrames = stereo48k.size / 2
                val durationSec = outFrames / 48000f

                val vsDir = File(context.filesDir, "vs_cache").apply { mkdirs() }
                val trackId = UUID.randomUUID().toString()
                val outFile = File(vsDir, "$trackId.pcm")

                val byteBuf = ByteBuffer.allocate(stereo48k.size * 2).order(ByteOrder.LITTLE_ENDIAN)
                byteBuf.asShortBuffer().put(stereo48k)
                FileOutputStream(outFile).use { it.write(byteBuf.array()) }

                // Carrega no motor nativo e inicia o Analisador Offline em 3 Passadas (SmartBeatFlywheel C++)
                NativeAudioBridge.loadVsTrack(stereo48k, outFrames, 2)

                // Só lê/exporta o mapa depois da prontidão real; timeout ou falha resultam em payload vazio,
                // nunca em um mapa pendente salvo como concluído.
                val threePassAnalysis = awaitVsBeatMapReady().analysisOrNull
                val nativeJsonPayload = if (threePassAnalysis != null) {
                    NativeAudioBridge.exportVsBeatMapJson()
                } else {
                    ""
                }

                val trustedAnalysis = threePassAnalysis?.takeIf {
                    it.isConfidenceHigh || it.isUserVerified
                }
                val resolvedBpm = trustedAnalysis?.bpm?.takeIf { it in 30f..300f } ?: 0f
                val resolvedTimeSigNum = trustedAnalysis?.timeSigNumerator?.takeIf { it in 1..16 } ?: 4
                val resolvedTimeSigDen = if (trustedAnalysis?.timeSigDenominator == 8) 8 else 4
                val resolvedSubdivision = trustedAnalysis?.subdivision?.takeIf { it in 1..4 } ?: 1
                val resolvedFirstBeatSample = trustedAnalysis?.firstBeatSample ?: 0L

                val beatMapPayload = when {
                    trustedAnalysis != null && nativeJsonPayload.isNotBlank() -> nativeJsonPayload
                    resolvedBpm in 30f..300f -> buildBeatMapPayloadJson(
                        bpm = resolvedBpm,
                        durationSec = durationSec,
                        timeSigNum = resolvedTimeSigNum,
                        timeSigDen = resolvedTimeSigDen,
                        subdivision = resolvedSubdivision,
                        firstBeatSample = resolvedFirstBeatSample,
                        sampleRate = 48000
                    )
                    else -> ""
                }

                VsImportResult.Success(
                    VsTrackItem(
                        id = trackId,
                        title = displayName,
                        filePath = outFile.absolutePath,
                        originalFileName = rawFileName,
                        durationSec = durationSec,
                        sampleRate = 48000,
                        formatInfo = "48 kHz Estéreo",
                        detectedBpm = resolvedBpm,
                        detectedTimeSigNum = resolvedTimeSigNum,
                        detectedTimeSigDen = resolvedTimeSigDen,
                        detectedSubdivision = resolvedSubdivision,
                        beatMapPayload = beatMapPayload
                    )
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                VsImportResult.Error("Erro ao importar VS: ${e.message ?: "formato não suportado"}")
            }
        }

    private fun decodeUriToStereo48k(context: Context, uri: Uri): ShortArray? {
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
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
            if (audioTrackIdx < 0 || format == null) return null

            extractor.selectTrack(audioTrackIdx)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            var srcSampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var srcChannels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)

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
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf == null) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            sawInputEos = true
                        } else {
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

                val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    val outFmt = codec.outputFormat
                    if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                        srcSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    }
                    if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                        srcChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                    }
                } else if (outIdx >= 0) {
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

            if (totalDecodedShorts == 0) return null

            val rawInterleaved = ShortArray(totalDecodedShorts)
            var offset = 0
            for (c in pcmChunks) {
                c.copyInto(rawInterleaved, offset)
                offset += c.size
            }

            convertToStereo48k(rawInterleaved, srcChannels, srcSampleRate)
        } catch (_: Exception) {
            null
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

    private fun resolveRawFileName(context: Context, uri: Uri): String {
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
        return name ?: uri.lastPathSegment ?: "Backing_Track.wav"
    }

    fun listRecordings(context: Context): List<File> {
        val dir = File(context.getExternalFilesDir(null) ?: context.filesDir, "recordings")
        if (!dir.exists()) return emptyList()
        return dir.listFiles { f -> f.isFile && f.extension.equals("wav", ignoreCase = true) }
            ?.sortedByDescending { it.lastModified() }
            ?: emptyList()
    }

    fun listRecordedVideos(context: Context): List<File> {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
        val dir = File(base, "StageReaperVideos")
        if (!dir.exists()) return emptyList()
        return dir.listFiles { f ->
            f.isFile && f.extension.equals("mp4", ignoreCase = true) && !f.name.startsWith("RAW_")
        }?.sortedByDescending { it.lastModified() } ?: emptyList()
    }

    suspend fun recordAudioLoop(
        context: Context,
        stereo: Boolean,
        sampleRate: Int,
        onElapsedSec: (Int) -> Unit,
        onStorageLowWarning: (() -> Unit)? = null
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
        var warnedLowSpace = false

        try {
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
                        delay(15L)
                    }

                    val elapsedSec = ((System.currentTimeMillis() - startMs) / 1000L).toInt()
                    if (elapsedSec != lastReportedSec) {
                        lastReportedSec = elapsedSec
                        if (!warnedLowSpace && elapsedSec % 15 == 0 && !hasEnoughStorage(context, 30L * 1024L * 1024L)) {
                            warnedLowSpace = true
                            withContext(Dispatchers.Main) {
                                onStorageLowWarning?.invoke()
                            }
                        }
                        withContext(Dispatchers.Main) {
                            onElapsedSec(elapsedSec)
                        }
                    }
                }
                fos.flush()
            }
        } finally {
            withContext(NonCancellable) {
                finalizeWavHeaderSafe(outFile, safeRate, channels, totalDataBytes)
            }
        }
    }

    private fun finalizeWavHeaderSafe(outFile: File, sampleRate: Int, channels: Int, totalDataBytes: Long) {
        if (!outFile.exists()) return
        if (totalDataBytes <= 0L) {
            runCatching { outFile.delete() }
            return
        }
        try {
            RandomAccessFile(outFile, "rw").use { raf ->
                val byteRate = sampleRate.toLong() * channels * 2L
                val blockAlign = (channels * 2).toShort()
                val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                    put("RIFF".toByteArray(Charsets.US_ASCII))
                    putInt((36L + totalDataBytes).toInt())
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

    // =========================================================================
    // BACKUP COMPLETO (.ZIP COM WORKSPACE JSON + VS + GRAVAÇÕES WAV + VÍDEOS MP4)
    // =========================================================================

    private fun writeBackupZipToStream(
        context: Context,
        workspace: StageWorkspace,
        outputStream: OutputStream,
        includeVideos: Boolean
    ): Triple<Int, Int, Int> {
        var vsCount = 0
        var wavCount = 0
        var mp4Count = 0

        ZipOutputStream(BufferedOutputStream(outputStream)).use { zos ->
            val jsonBytes = workspace.toJsonString().toByteArray(Charsets.UTF_8)
            zos.putNextEntry(ZipEntry("workspace.json"))
            zos.write(jsonBytes)
            zos.closeEntry()

            val addedVsNames = mutableSetOf<String>()
            val vsCacheDir = File(context.filesDir, "vs_cache")
            if (vsCacheDir.exists()) {
                vsCacheDir.listFiles()?.forEach { f ->
                    if (f.isFile && addedVsNames.add(f.name)) {
                        writeFileToZip(zos, f, "vs_cache/${f.name}")
                        vsCount++
                    }
                }
            }
            workspace.bands.forEach { band ->
                band.vsLibrary.forEach { vs ->
                    val f = File(vs.filePath)
                    if (f.exists() && f.isFile && addedVsNames.add(f.name)) {
                        writeFileToZip(zos, f, "vs_cache/${f.name}")
                        vsCount++
                    }
                }
            }

            listRecordings(context).forEach { wav ->
                if (wav.exists() && wav.isFile) {
                    writeFileToZip(zos, wav, "recordings/${wav.name}")
                    wavCount++
                }
            }

            if (includeVideos) {
                listRecordedVideos(context).forEach { mp4 ->
                    if (mp4.exists() && mp4.isFile) {
                        writeFileToZip(zos, mp4, "videos/${mp4.name}")
                        mp4Count++
                    }
                }
            }
        }

        return Triple(vsCount, wavCount, mp4Count)
    }

    suspend fun exportCompleteWorkspaceBackup(
        context: Context,
        workspace: StageWorkspace,
        includeVideos: Boolean = true
    ): Result<FullBackupExportResult> = withContext(Dispatchers.IO) {
        try {
            val backupDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "Backups").apply {
                mkdirs()
            }
            backupDir.listFiles()?.forEach { old ->
                if (old.name.startsWith("StageReaper_FullBackup_")) {
                    runCatching { old.delete() }
                }
            }

            val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
            val outZip = File(backupDir, "StageReaper_FullBackup_$stamp.zip")

            val (vsCount, wavCount, mp4Count) = FileOutputStream(outZip).use { fos ->
                writeBackupZipToStream(context, workspace, fos, includeVideos)
            }

            Result.success(
                FullBackupExportResult(
                    backupFile = outZip,
                    vsFilesCount = vsCount,
                    wavFilesCount = wavCount,
                    mp4FilesCount = mp4Count
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun exportCompleteWorkspaceBackupToUri(
        context: Context,
        workspace: StageWorkspace,
        targetUri: Uri,
        includeVideos: Boolean = true
    ): Result<FullBackupUriExportResult> = withContext(Dispatchers.IO) {
        try {
            val outStream = context.contentResolver.openOutputStream(targetUri)
                ?: return@withContext Result.failure(Exception("Não foi possível gravar no destino selecionado."))

            val (vsCount, wavCount, mp4Count) = outStream.use { os ->
                writeBackupZipToStream(context, workspace, os, includeVideos)
            }

            Result.success(
                FullBackupUriExportResult(
                    vsFilesCount = vsCount,
                    wavFilesCount = wavCount,
                    mp4FilesCount = mp4Count
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun importCompleteWorkspaceBackup(
        context: Context,
        uri: Uri
    ): Result<FullBackupImportResult> = withContext(Dispatchers.IO) {
        try {
            val header = ByteArray(4)
            val readLen = context.contentResolver.openInputStream(uri)?.use { it.read(header) } ?: 0
            val isZip = readLen == 4 &&
                header[0] == 0x50.toByte() &&
                header[1] == 0x4B.toByte() &&
                header[2] == 0x03.toByte() &&
                header[3] == 0x04.toByte()

            if (!isZip) {
                val rawJson = context.contentResolver.openInputStream(uri)
                    ?.bufferedReader()
                    ?.use { it.readText() }
                    ?: return@withContext Result.failure(Exception("Não foi possível ler o arquivo de backup."))

                val parsed = StageWorkspace.fromJsonString(rawJson).relinkMissingFiles(context)
                if (parsed.bands.isEmpty() && parsed.profile.name.isBlank()) {
                    return@withContext Result.failure(Exception("Arquivo JSON inválido ou vazio."))
                }
                return@withContext Result.success(
                    FullBackupImportResult(
                        workspace = parsed,
                        restoredVsCount = 0,
                        restoredWavCount = 0,
                        restoredMp4Count = 0
                    )
                )
            }

            val vsCacheDir = File(context.filesDir, "vs_cache").apply { mkdirs() }
            val recordingsDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "recordings").apply { mkdirs() }
            val moviesBase = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
            val videosDir = File(moviesBase, "StageReaperVideos").apply { mkdirs() }

            var workspaceJsonText: String? = null
            var restoredVs = 0
            var restoredWav = 0
            var restoredMp4 = 0

            val inputStream = context.contentResolver.openInputStream(uri)
                ?: return@withContext Result.failure(Exception("Não foi possível abrir o pacote ZIP."))

            ZipInputStream(BufferedInputStream(inputStream)).use { zis ->
                var entry: ZipEntry? = zis.nextEntry
                val buffer = ByteArray(16 * 1024)
                while (entry != null) {
                    if (!entry.isDirectory) {
                        val entryName = entry.name.replace('\\', '/')
                        val safeFileName = File(entryName).name
                        when {
                            entryName == "workspace.json" || (!entryName.contains('/') && entryName.endsWith(".json")) -> {
                                val baos = ByteArrayOutputStream()
                                while (true) {
                                    val count = zis.read(buffer)
                                    if (count <= 0) break
                                    baos.write(buffer, 0, count)
                                }
                                workspaceJsonText = baos.toString(Charsets.UTF_8.name())
                            }
                            entryName.startsWith("vs_cache/") && safeFileName.isNotBlank() && safeFileName != "." && safeFileName != ".." -> {
                                val target = File(vsCacheDir, safeFileName)
                                FileOutputStream(target).use { fos ->
                                    while (true) {
                                        val count = zis.read(buffer)
                                        if (count <= 0) break
                                        fos.write(buffer, 0, count)
                                    }
                                }
                                restoredVs++
                            }
                            (entryName.startsWith("recordings/") || entryName.startsWith("StageReaper_Recordings/")) &&
                                safeFileName.isNotBlank() && safeFileName != "." && safeFileName != ".." -> {
                                val target = File(recordingsDir, safeFileName)
                                FileOutputStream(target).use { fos ->
                                    while (true) {
                                        val count = zis.read(buffer)
                                        if (count <= 0) break
                                        fos.write(buffer, 0, count)
                                    }
                                }
                                restoredWav++
                            }
                            (entryName.startsWith("videos/") || entryName.startsWith("StageReaperVideos/")) &&
                                safeFileName.isNotBlank() && safeFileName != "." && safeFileName != ".." -> {
                                val target = File(videosDir, safeFileName)
                                FileOutputStream(target).use { fos ->
                                    while (true) {
                                        val count = zis.read(buffer)
                                        if (count <= 0) break
                                        fos.write(buffer, 0, count)
                                    }
                                }
                                restoredMp4++
                            }
                        }
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }

            val rawJson = workspaceJsonText
                ?: return@withContext Result.failure(Exception("O pacote ZIP não contém o arquivo workspace.json."))

            val restoredWorkspace = StageWorkspace.fromJsonString(rawJson).relinkMissingFiles(context)
            Result.success(
                FullBackupImportResult(
                    workspace = restoredWorkspace,
                    restoredVsCount = restoredVs,
                    restoredWavCount = restoredWav,
                    restoredMp4Count = restoredMp4
                )
            )
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun writeFileToZip(zos: ZipOutputStream, file: File, entryPath: String) {
        zos.putNextEntry(ZipEntry(entryPath))
        BufferedInputStream(FileInputStream(file)).use { bis ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = bis.read(buf)
                if (read <= 0) break
                zos.write(buf, 0, read)
            }
        }
        zos.closeEntry()
    }
}
