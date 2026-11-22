package com.stagereaper.console

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class HardwarePresetType(val title: String, val subtitle: String) {
    MIXER_MOMIX("Mesa X12 + Joyo Momix", "Padrão S25: USB Dual-Mono, HPF 40Hz, DSP Mesa"),
    PHONE_MIC("Mic Celular (Galaxy S25)", "Captação de sala: Gate, HPF 80Hz e Compressor"),
    EXTERNAL_MIC("Mic Externo / Captador", "Ganho limpo +6dB, HPF 65Hz e Compressor"),
    PRACTICE_VS("Prática (Só VS + Click)", "Entrada mutada, Click L e VS R para estudo")
}

enum class RecFormatMode(val code: Int, val label: String, val detail: String) {
    STUDIO_24_STEREO(0, "Estúdio 24-bit Estéreo", "48kHz • Máxima fidelidade (~17 MB/min)"),
    STANDARD_16_STEREO(1, "Show 16-bit Estéreo", "48kHz • Qualidade CD (~11,5 MB/min)"),
    COMPACT_16_MONO(2, "Show Longo 16-bit Mono", "48kHz • Ideal p/ Momix (~5,7 MB/min)")
}

data class SongSection(
    val label: String,
    val timeSec: Float? = null,
    val lineIndex: Int = 0
)

data class SongItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val artist: String = "",
    val musicalKey: String = "Em",
    val bpm: Float = 120f,
    val beatsPerBar: Int = 4,
    val subdivision: Int = 1,
    val lyricsAndChords: String = "",
    val drumCues: String = "",
    val vsUri: String = "",
    val spotifyUrl: String = "",
    val autoBpm: Boolean = true,
    val autoVs: Boolean = true,
    val autoScroll: Boolean = false,
    val scrollSpeed: Float = 1.0f,
    val preRollSec: Int = 4,
    val loopStartSec: Float = 0f,
    val loopEndSec: Float = 0f
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("title", title)
        put("artist", artist)
        put("musicalKey", musicalKey)
        put("bpm", bpm.toDouble())
        put("beatsPerBar", beatsPerBar)
        put("subdivision", subdivision)
        put("lyricsAndChords", lyricsAndChords)
        put("drumCues", drumCues)
        put("vsUri", vsUri)
        put("spotifyUrl", spotifyUrl)
        put("autoBpm", autoBpm)
        put("autoVs", autoVs)
        put("autoScroll", autoScroll)
        put("scrollSpeed", scrollSpeed.toDouble())
        put("preRollSec", preRollSec)
        put("loopStartSec", loopStartSec.toDouble())
        put("loopEndSec", loopEndSec.toDouble())
    }

    companion object {
        fun fromJson(obj: JSONObject): SongItem = SongItem(
            id = obj.optString("id", UUID.randomUUID().toString()),
            title = obj.optString("title", "Sem Título"),
            artist = obj.optString("artist", ""),
            musicalKey = obj.optString("musicalKey", "Em"),
            bpm = obj.optDouble("bpm", 120.0).toFloat(),
            beatsPerBar = obj.optInt("beatsPerBar", 4),
            subdivision = obj.optInt("subdivision", 1),
            lyricsAndChords = obj.optString("lyricsAndChords", ""),
            drumCues = obj.optString("drumCues", ""),
            vsUri = obj.optString("vsUri", ""),
            spotifyUrl = obj.optString("spotifyUrl", ""),
            autoBpm = obj.optBoolean("autoBpm", true),
            autoVs = obj.optBoolean("autoVs", true),
            autoScroll = obj.optBoolean("autoScroll", false),
            scrollSpeed = obj.optDouble("scrollSpeed", 1.0).toFloat(),
            preRollSec = obj.optInt("preRollSec", 4),
            loopStartSec = obj.optDouble("loopStartSec", 0.0).toFloat(),
            loopEndSec = obj.optDouble("loopEndSec", 0.0).toFloat()
        )
    }
}

data class BandProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val styleTag: String = "Rock / Metal",
    val logoBase64: String = "",
    val inputTrimDb: Float = 0f,
    val gateEnabled: Boolean = false,
    val gateThresholdDb: Float = -48f,
    val hpfEnabled: Boolean = true,
    val hpfFreqHz: Float = 40f,
    val eqEnabled: Boolean = false,
    val eqGains: List<Float> = listOf(0f, 0f, 0f, 0f, 0f),
    val compEnabled: Boolean = false,
    val compThresholdDb: Float = -14f,
    val compRatio: Float = 3.0f,
    val compMakeupDb: Float = 0f,
    val songs: List<SongItem> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("styleTag", styleTag)
        put("logoBase64", logoBase64)
        put("inputTrimDb", inputTrimDb.toDouble())
        put("gateEnabled", gateEnabled)
        put("gateThresholdDb", gateThresholdDb.toDouble())
        put("hpfEnabled", hpfEnabled)
        put("hpfFreqHz", hpfFreqHz.toDouble())
        put("eqEnabled", eqEnabled)
        put("eqGains", JSONArray().apply { eqGains.forEach { put(it.toDouble()) } })
        put("compEnabled", compEnabled)
        put("compThresholdDb", compThresholdDb.toDouble())
        put("compRatio", compRatio.toDouble())
        put("compMakeupDb", compMakeupDb.toDouble())
        put("songs", JSONArray().apply { songs.forEach { put(it.toJson()) } })
    }

    companion object {
        fun fromJson(obj: JSONObject): BandProfile {
            val eqArr = obj.optJSONArray("eqGains")
            val gains = if (eqArr != null && eqArr.length() == 5) {
                List(5) { idx -> eqArr.optDouble(idx, 0.0).toFloat() }
            } else {
                listOf(0f, 0f, 0f, 0f, 0f)
            }
            val songsArr = obj.optJSONArray("songs")
            val parsedSongs = mutableListOf<SongItem>()
            if (songsArr != null) {
                for (i in 0 until songsArr.length()) {
                    songsArr.optJSONObject(i)?.let { parsedSongs.add(SongItem.fromJson(it)) }
                }
            }
            return BandProfile(
                id = obj.optString("id", UUID.randomUUID().toString()),
                name = obj.optString("name", "Banda"),
                styleTag = obj.optString("styleTag", "Rock"),
                logoBase64 = obj.optString("logoBase64", ""),
                inputTrimDb = obj.optDouble("inputTrimDb", 0.0).toFloat(),
                gateEnabled = obj.optBoolean("gateEnabled", false),
                gateThresholdDb = obj.optDouble("gateThresholdDb", -48.0).toFloat(),
                hpfEnabled = obj.optBoolean("hpfEnabled", true),
                hpfFreqHz = obj.optDouble("hpfFreqHz", 40.0).toFloat(),
                eqEnabled = obj.optBoolean("eqEnabled", false),
                eqGains = gains,
                compEnabled = obj.optBoolean("compEnabled", false),
                compThresholdDb = obj.optDouble("compThresholdDb", -14.0).toFloat(),
                compRatio = obj.optDouble("compRatio", 3.0).toFloat(),
                compMakeupDb = obj.optDouble("compMakeupDb", 0.0).toFloat(),
                songs = parsedSongs
            )
        }
    }
}

object StageRepository {
    private const val PREFS_NAME = "stagereaper_console_v2"
    private const val KEY_BANDS = "bands_json"
    private const val KEY_SELECTED_BAND = "selected_band_id"
    private const val KEY_PRO_MODE = "is_pro_mode"
    private const val KEY_REC_FORMAT = "rec_format_mode"

    fun defaultBands(): List<BandProfile> = listOf(
        BandProfile(
            id = "band_pieta_noir",
            name = "Pietà Noir",
            styleTag = "Heavy Metal / Autoral",
            songs = listOf(
                SongItem(
                    title = "Torre de Paineira",
                    artist = "Pietà Noir",
                    musicalKey = "Dm",
                    bpm = 112f,
                    beatsPerBar = 4,
                    drumCues = "Intro atmosférica • Entra virada caixa/surdo no 0:32 • Bumbo dobrado no refrão",
                    lyricsAndChords = "[00:00 Intro]\nDm        Bb        Gm        A7\n(Teclado + Violão aço — preparar baquetas)\n\n[00:32 Verso 1]\nDm                 Bb\nSob a sombra antiga onde o vento cala\nGm                 A7\nAs raízes guardam o que o tempo fala\n\n[01:10 Refrão]\nDm        Bb        F         C\nErguida no vale, firme contra o céu\nGm        Dm        A7        Dm\nA torre de paineira rasga o próprio véu"
                ),
                SongItem(
                    title = "Ecos do Vale",
                    artist = "Pietà Noir",
                    musicalKey = "Em",
                    bpm = 136f,
                    beatsPerBar = 4,
                    drumCues = "Intro Hammond + Coral • Virada seca para riff rápido • Convenção no fim do solo",
                    lyricsAndChords = "[00:00 Intro]\nEm        C        D        Em\n(Órgão Hammond + Coral etéreo)\n\n[00:28 Verso 1]\nEm                  C\nDas montanhas descem vozes sem nome\nD                   Bm\nO aço ressoa quando a noite some\n\n[01:05 Refrão]\nEm        C         G         D\nSão os ecos do vale chamando outra vez\nC         Am        B7        Em\nNa batida do ferro ninguém volta atrás"
                )
            )
        ),
        BandProfile(
            id = "band_lunna_rock",
            name = "Lunna Rock",
            styleTag = "Classic & Hard Rock",
            songs = listOf(
                SongItem(
                    title = "Highway Star",
                    artist = "Deep Purple",
                    musicalKey = "Gm",
                    bpm = 172f,
                    beatsPerBar = 4,
                    drumCues = "Condução rápida no chimbal/condução • Atenção na entrada do solo de teclado e guitarra"
                )
            )
        ),
        BandProfile(
            id = "band_blackburn",
            name = "Blackburn",
            styleTag = "Hard Rock / Heavy",
            songs = listOf(
                SongItem(
                    title = "Holy Diver",
                    artist = "Dio",
                    musicalKey = "Cm",
                    bpm = 104f,
                    beatsPerBar = 4,
                    drumCues = "Intro longa de sintetizador • Virada pesada de entrada na caixa"
                )
            )
        ),
        BandProfile(
            id = "band_trinca_rock",
            name = "Trinca do Rock",
            styleTag = "Rock Nacional & Internacional",
            songs = listOf(
                SongItem(
                    title = "Tempo Perdido",
                    artist = "Legião Urbana",
                    musicalKey = "Em",
                    bpm = 126f,
                    beatsPerBar = 4,
                    drumCues = "Entrada na condução • Crescendo antes do último refrão"
                )
            )
        )
    )

    fun loadBands(context: Context): List<BandProfile> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_BANDS, null) ?: return defaultBands()
        return try {
            val arr = JSONArray(raw)
            val list = mutableListOf<BandProfile>()
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { list.add(BandProfile.fromJson(it)) }
            }
            if (list.isEmpty()) defaultBands() else list
        } catch (_: Exception) {
            defaultBands()
        }
    }

    fun saveBands(context: Context, bands: List<BandProfile>) {
        val arr = JSONArray().apply { bands.forEach { put(it.toJson()) } }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_BANDS, arr.toString())
            .apply()
    }

    fun getSelectedBandId(context: Context): String =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SELECTED_BAND, "band_pieta_noir") ?: "band_pieta_noir"

    fun setSelectedBandId(context: Context, id: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SELECTED_BAND, id)
            .apply()
    }

    fun isProMode(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_PRO_MODE, false)

    fun setProMode(context: Context, pro: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_PRO_MODE, pro)
            .apply()
    }

    fun getRecFormatMode(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_REC_FORMAT, RecFormatMode.STANDARD_16_STEREO.code)

    fun setRecFormatMode(context: Context, mode: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_REC_FORMAT, mode)
            .apply()
    }

    fun exportFullBackupJson(bands: List<BandProfile>, selectedBandId: String): String {
        return JSONObject().apply {
            put("app", "StageReaper")
            put("version", 2)
            put("selectedBandId", selectedBandId)
            put("bands", JSONArray().apply { bands.forEach { put(it.toJson()) } })
        }.toString(2)
    }

    fun importFullBackupJson(rawJson: String): Pair<List<BandProfile>, String?>? {
        return try {
            val root = JSONObject(rawJson)
            val arr = root.optJSONArray("bands") ?: return null
            val list = mutableListOf<BandProfile>()
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { list.add(BandProfile.fromJson(it)) }
            }
            if (list.isEmpty()) null
            else Pair(list, root.optString("selectedBandId").takeIf { it.isNotBlank() })
        } catch (_: Exception) {
            null
        }
    }
}
