package com.stagereaper.console

import alphaTab.model.Score
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.os.SystemClock
import android.util.Log
import java.io.File

/**
 * V7.7.3 — marcos de tempo da carga da partitura no Estúdio (logcat, tag "AlphaTabPerf"), medidos desde a entrada na aba.
 *
 * Os 4 marcos pedidos: createWebView (a AlphaTabView nativa — o alphaTab do app NÃO usa WebView), alphaTabReady
 * (playerReady), soundFontLoaded (runtime TinySoundFont do Estúdio pronto) e renderFinished (partitura desenhada).
 * Extra: scoreParsed (arquivo lido) e scoreCacheHit (partitura reaproveitada da visita anterior).
 */
internal object AlphaTabPerf {
    const val TAG = "AlphaTabPerf"
    const val CREATE_VIEW = "createWebView"
    const val READY = "alphaTabReady"
    const val SOUNDFONT = "soundFontLoaded"
    const val RENDERED = "renderFinished"
    const val PARSED = "scoreParsed"
    const val LOADING_TEXT = "Carregando partitura..."

    @Volatile private var t0 = 0L

    /** Entrada na aba do Estúdio (zera o relógio). */
    fun start() { t0 = SystemClock.elapsedRealtime() }

    fun line(name: String, sinceMs: Long, detail: String = ""): String =
        "$name +${sinceMs} ms" + if (detail.isBlank()) "" else " ($detail)"

    fun mark(name: String, detail: String = "") {
        val since = if (t0 == 0L) 0L else SystemClock.elapsedRealtime() - t0
        runCatching { Log.d(TAG, line(name, since, detail)) }
    }
}

/**
 * V7.7.3 — a última partitura lida fica na memória entre as visitas ao Estúdio (voltar do Palco não relê nem reparseia o
 * arquivo). Uma só, chaveada por caminho + tamanho + data do arquivo (qualquer edição salva muda a chave); o sistema
 * pedindo memória (onTrimMemory ≥ UI_HIDDEN: app em segundo plano ou pressão) e onLowMemory a liberam. Nada é pré-carregado no boot nem no Palco.
 */
internal object ScoreCache {
    private var key: String? = null
    private var score: Score? = null
    @Volatile private var registered = false

    fun keyOf(file: File): String? = if (!file.isFile) null else "${file.absolutePath}|${file.length()}|${file.lastModified()}"

    @Synchronized fun get(k: String?): Score? = if (k != null && k == key) score else null

    @Synchronized fun put(k: String?, s: Score?) {
        if (k == null || s == null) return
        key = k
        score = s
    }

    @Synchronized fun clear() { key = null; score = null }

    /** Libera ao ir para segundo plano ou sob pressão do sistema (≥ UI_HIDDEN = 20; os níveis RUNNING_* são obsoletos). */
    fun shouldRelease(level: Int): Boolean = level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN

    fun register(context: Context) {
        if (registered) return
        registered = true
        context.applicationContext.registerComponentCallbacks(object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) { if (shouldRelease(level)) clear() }
            override fun onConfigurationChanged(newConfig: Configuration) {}
            @Deprecated("Deprecated in Java")
            override fun onLowMemory() = clear()
        })
    }
}
