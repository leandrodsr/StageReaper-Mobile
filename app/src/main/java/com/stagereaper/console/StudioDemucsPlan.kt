package com.stagereaper.console

import android.content.Context

/**
 * V7.5 (S25) — plano do separador (Kotlin puro, testado na JVM). HD (6 stems) usa sobreposição de 50% (costuras mais
 * suaves; no S25 ~146 s → ~3m40s numa música de 3:41). "HD Ultra" (opcional) roda cada janela 2× — normal e com L/R
 * invertidos — e tira a média (sem reexportar o ONNX; ~2× o tempo do HD). O pacote Rápido segue o separate.py (25%).
 */
internal object DemucsPlan {
    const val PREFS = "stagereaper_studio_prefs"
    const val KEY_ULTRA = "demucs_hd_ultra"
    const val ULTRA_LABEL = "HD Ultra (L/R · 2× tempo)"

    fun overlapHalf(pack: StudioModelStore.Pack): Boolean = pack == StudioModelStore.Pack.HD

    /** Passadas por janela: 2 só no HD com Ultra ligado. */
    fun passes(pack: StudioModelStore.Pack, ultra: Boolean): Int = if (ultra && pack == StudioModelStore.Pack.HD) 2 else 1

    /** A 2ª passada inverte L/R; só a última passada da última janela fecha o arquivo. */
    fun swapLR(pass: Int): Boolean = pass == 1
    fun finalPass(pass: Int, passes: Int): Boolean = pass == passes - 1

    fun overlapLabel(pack: StudioModelStore.Pack, ultra: Boolean): String = when {
        passes(pack, ultra) == 2 -> "overlap 50% + L/R (2 passadas)"
        overlapHalf(pack) -> "overlap 50%"
        else -> "overlap 25%"
    }

    fun isUltra(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ULTRA, false)

    fun setUltra(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ULTRA, on).apply()
    }
}
