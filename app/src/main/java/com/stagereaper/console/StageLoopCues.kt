package com.stagereaper.console

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import org.json.JSONArray
import org.json.JSONObject

/**
 * v7.6 — loops quantizados (1, 2, 4 ou 8 compassos) e 4 Hot Cues por áudio, cravados na cabeça do compasso da grade.
 * Estado fora do StageReaperApp/PalcoTab (DEX): o painel MAPA DO VS e o editor de grade leem daqui e falam direto com o
 * motor ([NativeAudioBridge.setVsLoop] / [NativeAudioBridge.seekVs]). Cues salvos por áudio.
 */
object StageLoopCues {
    private const val PREFS = "stage_cues_v76"
    const val SLOTS = 4
    private var appContext: Context? = null

    /** Compassos do loop ativo (0 = desligado) e o trecho em segundos. */
    val loopBars = mutableIntStateOf(0)
    val loopRange = mutableStateOf<Pair<Double, Double>?>(null)
    /** Cues do áudio aberto: segundos por slot (null = vazio). */
    val cues = mutableStateOf<List<Double?>>(List(SLOTS) { null })
    private var cuesPath = ""

    fun attach(context: Context) { appContext = context.applicationContext }

    /** Liga o loop de [bars] compassos no compasso de [posSec]; o mesmo tamanho de novo desliga. */
    fun toggleLoop(g: BeatgridOps.Grid, posSec: Double, bars: Int) {
        if (loopBars.intValue == bars) { clearLoop(); return }
        val r = QuantLoop.range(g, posSec, bars) ?: return
        loopBars.intValue = bars
        loopRange.value = r
        NativeAudioBridge.setVsLoop(true, r.first.toFloat(), r.second.toFloat())
        if (posSec < r.first || posSec >= r.second) NativeAudioBridge.seekVs(r.first.toFloat())
    }

    fun clearLoop() {
        if (loopBars.intValue == 0 && loopRange.value == null) return
        loopBars.intValue = 0
        loopRange.value = null
        NativeAudioBridge.setVsLoop(false, 0f, 0f)
    }

    fun load(pcmPath: String) {
        if (pcmPath == cuesPath) return
        cuesPath = pcmPath
        val raw = appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.getString(key(pcmPath), null)
        cues.value = decode(raw)
    }

    /** Slot vazio grava a cabeça de compasso mais próxima de [posSec]; slot gravado salta para ela. */
    fun tapCue(g: BeatgridOps.Grid, pcmPath: String, slot: Int, posSec: Double) {
        load(pcmPath)
        val cur = cues.value.getOrNull(slot)
        if (cur != null) { NativeAudioBridge.seekVs(cur.toFloat()); return }
        val at = QuantLoop.cueAt(g, posSec) ?: return
        cues.value = cues.value.toMutableList().also { it[slot] = at }
        save(pcmPath)
    }

    fun clearCues(pcmPath: String) {
        load(pcmPath)
        cues.value = List(SLOTS) { null }
        save(pcmPath)
    }

    private fun save(pcmPath: String) {
        appContext?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putString(key(pcmPath), encode(cues.value))?.apply()
    }

    private fun key(path: String) = "cues:" + path.hashCode()

    fun encode(v: List<Double?>): String = JSONObject().put("c", JSONArray().apply { v.forEach { put(it ?: -1.0) } }).toString()

    fun decode(raw: String?): List<Double?> {
        val a = runCatching { JSONObject(raw ?: "").optJSONArray("c") }.getOrNull() ?: return List(SLOTS) { null }
        return List(SLOTS) { i -> a.optDouble(i, -1.0).takeIf { it >= 0.0 } }
    }
}
