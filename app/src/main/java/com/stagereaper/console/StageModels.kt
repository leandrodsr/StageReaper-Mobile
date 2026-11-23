package com.stagereaper.console

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class MusicianProfile(
    val name: String = "Músico",
    val instrument: String = "Bateria",
    val avatarBase64: String = "",
    val drumTuningsNote: String = "Caixa: 196 Hz (G3) • Bumbo: 60 Hz • Tom 1: 145 Hz"
)

data class SongSection(
    val label: String = "",
    val timeSec: Float? = 0f,
    val lineIndex: Int = 0,
    val name: String = "",
    val content: String = "",
    val bars: Int = 4
)

data class SongItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val artist: String = "",
    val spotifyUrl: String = "",
    val musicalKey: String = "Em",
    val bpm: Float = 120f,
    val beatsPerBar: Int = 4,
    val subdivision: Int = 1,
    val drumCues: String = "",
    val lyricsAndChords: String = "",
    val sections: List<SongSection> = emptyList(),
    val vsUri: String = "",
    val autoBpm: Boolean = true,
    val autoVs: Boolean = true
)

data class BandProfile(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val styleTag: String = "Rock",
    val logoBase64: String = "",
    val songs: List<SongItem> = emptyList()
)

enum class RecFormatMode(val code: Int, val label: String) {
    STUDIO_24BIT(0, "Estúdio 24-bit Estéreo"),
    SHOW_16BIT(1, "Show 16-bit Estéreo")
}

object StageRepository {
    private const val PREFS_NAME = "stagereaper_v2_clean_store"
    private const val KEY_BANDS = "bands_json"
    private const val KEY_SELECTED_BAND = "selected_band_id"
    private const val KEY_MUSICIAN = "musician_profile_json"
    private const val KEY_REC_FORMAT = "rec_format_mode"

    fun loadMusicianProfile(context: Context): MusicianProfile {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_MUSICIAN, null) ?: return MusicianProfile()
        return try {
            val o = JSONObject(raw)
            MusicianProfile(
                name = o.optString("name", "Músico"),
                instrument = o.optString("instrument", "Bateria"),
                avatarBase64 = o.optString("avatarBase64", ""),
                drumTuningsNote = o.optString("drumTuningsNote", "Caixa: 196 Hz (G3) • Bumbo: 60 Hz")
            )
        } catch (_: Throwable) {
            MusicianProfile()
        }
    }

    fun saveMusicianProfile(context: Context, profile: MusicianProfile) {
        val o = JSONObject().apply {
            put("name", profile.name)
            put("instrument", profile.instrument)
            put("avatarBase64", profile.avatarBase64)
            put("drumTuningsNote", profile.drumTuningsNote)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_MUSICIAN, o.toString())
            .apply()
    }

    fun loadBands(context: Context): List<BandProfile> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_BANDS, null) ?: return emptyList()
        return try {
            parseBandsArray(JSONArray(raw))
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun saveBands(context: Context, bands: List<BandProfile>) {
        val arr = serializeBandsArray(bands)
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_BANDS, arr.toString())
            .apply()
    }

    fun getSelectedBandId(context: Context): String {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SELECTED_BAND, "") ?: ""
    }

    fun setSelectedBandId(context: Context, id: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SELECTED_BAND, id)
            .apply()
    }

    fun getRecFormatMode(context: Context): Int {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_REC_FORMAT, 0)
    }

    fun setRecFormatMode(context: Context, mode: Int) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_REC_FORMAT, mode)
            .apply()
    }

    fun exportFullBackupJson(context: Context): String {
        val musician = loadMusicianProfile(context)
        val bands = loadBands(context)
        val root = JSONObject().apply {
            put("app", "StageReaper")
            put("version", 2)
            put("musician", JSONObject().apply {
                put("name", musician.name)
                put("instrument", musician.instrument)
                put("avatarBase64", musician.avatarBase64)
                put("drumTuningsNote", musician.drumTuningsNote)
            })
            put("bands", serializeBandsArray(bands))
        }
        return root.toString(2)
    }

    fun importFullBackupJson(context: Context, jsonStr: String): Result<Int> {
        return try {
            val root = JSONObject(jsonStr)
            if (root.has("musician")) {
                val m = root.getJSONObject("musician")
                saveMusicianProfile(
                    context,
                    MusicianProfile(
                        name = m.optString("name", "Músico"),
                        instrument = m.optString("instrument", "Bateria"),
                        avatarBase64 = m.optString("avatarBase64", ""),
                        drumTuningsNote = m.optString("drumTuningsNote", "")
                    )
                )
            }
            val importedBands = if (root.has("bands")) {
                parseBandsArray(root.getJSONArray("bands"))
            } else {
                emptyList()
            }
            saveBands(context, importedBands)
            if (importedBands.isNotEmpty()) {
                setSelectedBandId(context, importedBands.first().id)
            }
            Result.success(importedBands.size)
        } catch (t: Throwable) {
            Result.failure(Exception("Arquivo de backup inválido: ${t.message}"))
        }
    }

    private fun serializeBandsArray(bands: List<BandProfile>): JSONArray {
        val arr = JSONArray()
        bands.forEach { b ->
            val songsArr = JSONArray()
            b.songs.forEach { s ->
                songsArr.put(JSONObject().apply {
                    put("id", s.id)
                    put("title", s.title)
                    put("artist", s.artist)
                    put("spotifyUrl", s.spotifyUrl)
                    put("musicalKey", s.musicalKey)
                    put("bpm", s.bpm.toDouble())
                    put("beatsPerBar", s.beatsPerBar)
                    put("subdivision", s.subdivision)
                    put("drumCues", s.drumCues)
                    put("lyricsAndChords", s.lyricsAndChords)
                    put("vsUri", s.vsUri)
                    put("autoBpm", s.autoBpm)
                    put("autoVs", s.autoVs)
                })
            }
            arr.put(JSONObject().apply {
                put("id", b.id)
                put("name", b.name)
                put("styleTag", b.styleTag)
                put("logoBase64", b.logoBase64)
                put("songs", songsArr)
            })
        }
        return arr
    }

    private fun parseBandsArray(arr: JSONArray): List<BandProfile> {
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val sArr = o.optJSONArray("songs") ?: JSONArray()
                val songs = buildList {
                    for (j in 0 until sArr.length()) {
                        val so = sArr.getJSONObject(j)
                        add(
                            SongItem(
                                id = so.optString("id", UUID.randomUUID().toString()),
                                title = so.optString("title", "Sem Título"),
                                artist = so.optString("artist", ""),
                                spotifyUrl = so.optString("spotifyUrl", ""),
                                musicalKey = so.optString("musicalKey", "Em"),
                                bpm = so.optDouble("bpm", 120.0).toFloat(),
                                beatsPerBar = so.optInt("beatsPerBar", 4),
                                subdivision = so.optInt("subdivision", 1),
                                drumCues = so.optString("drumCues", ""),
                                lyricsAndChords = so.optString("lyricsAndChords", ""),
                                vsUri = so.optString("vsUri", ""),
                                autoBpm = so.optBoolean("autoBpm", true),
                                autoVs = so.optBoolean("autoVs", true)
                            )
                        )
                    }
                }
                add(
                    BandProfile(
                        id = o.optString("id", UUID.randomUUID().toString()),
                        name = o.optString("name", "Banda"),
                        styleTag = o.optString("styleTag", "Rock"),
                        logoBase64 = o.optString("logoBase64", ""),
                        songs = songs
                    )
                )
            }
        }
    }
}
