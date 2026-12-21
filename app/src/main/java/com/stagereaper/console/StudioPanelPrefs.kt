package com.stagereaper.console

import android.content.Context

/**
 * V7.5 (S25 G3) — escolhas do painel de transcrição que precisam sobreviver a fechar e abrir o painel: aceleração do
 * ONNX Runtime (Auto/CPU/NNAPI, usada também em "Separar faixas" e na grade do Palco) e o motor escolhido à mão por
 * pista. Antes o painel voltava para Auto e reaplicava a sugestão do perfil a cada abertura (só "Restaurar sugestão do
 * perfil" deve fazer isso).
 */
object StudioPanelPrefs {
    private const val PREFS = "stagereaper_studio_prefs"
    private const val KEY_ACCEL = "onnx_accel"
    private const val KEY_ENGINES = "engines_by_part"

    fun accel(context: Context): StudioAccel =
        parseAccel(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ACCEL, null))

    fun saveAccel(context: Context, a: StudioAccel) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ACCEL, a.name).apply()
    }

    fun parseAccel(name: String?): StudioAccel = StudioAccel.entries.firstOrNull { it.name == name } ?: StudioAccel.AUTO

    /** Motores salvos por pista (vazio = nunca escolhidos: o painel usa a sugestão do perfil). */
    fun engines(context: Context): Map<StudioTranscriber.Part, TxEngine> =
        decodeEngines(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ENGINES, null))

    fun saveEngines(context: Context, engines: Map<StudioTranscriber.Part, TxEngine>) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_ENGINES, encodeEngines(engines)).apply()
    }

    fun encodeEngines(engines: Map<StudioTranscriber.Part, TxEngine>): String =
        engines.entries.sortedBy { it.key.ordinal }.joinToString(";") { "${it.key.name}=${it.value.name}" }

    fun decodeEngines(raw: String?): Map<StudioTranscriber.Part, TxEngine> {
        if (raw.isNullOrBlank()) return emptyMap()
        val out = LinkedHashMap<StudioTranscriber.Part, TxEngine>()
        for (pair in raw.split(';')) {
            val (k, v) = pair.split('=').takeIf { it.size == 2 } ?: continue
            val p = StudioTranscriber.Part.entries.firstOrNull { it.name == k } ?: continue
            val e = TxEngine.entries.firstOrNull { it.name == v } ?: continue
            out[p] = e
        }
        return out
    }

    /** Motor do painel ao abrir: o salvo (se ainda disponível) ou a sugestão do perfil. */
    fun <E> resolve(saved: E?, available: (E) -> Boolean, preset: () -> E): E = saved?.takeIf(available) ?: preset()
}
