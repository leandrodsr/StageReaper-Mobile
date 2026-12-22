package com.stagereaper.console

import android.content.Context
import android.os.Build
import android.os.PowerManager
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

/**
 * V7.5 (S25) — modo térmico do Estúdio escolhido pelo usuário (salvo nas preferências do Estúdio).
 * FRIO: até 6 threads, sem spin, corta cedo. SUSTENTADO (padrão): N−1 threads no topo, corta pelo headroom do ADPF.
 * MÁXIMO: até N threads com spin, corta só perto do limite do sistema.
 */
enum class StudioThermalMode(val label: String, val hint: String) {
    FRIO("Frio", "Até 6 threads sem spin; desce cedo. Mais lento, aparelho mais frio."),
    SUSTENTADO("Sustentado", "Topo em N−1 threads; desce 7→6→5→4 pelo headroom térmico do sistema."),
    MAXIMO("Máximo", "Até N threads com spin; desce só perto do limite térmico do sistema.");

    companion object {
        const val PREFS = "stagereaper_studio_prefs"
        const val KEY = "thermal_mode"

        /** Modo da transcrição em curso (lido no início do job; [StudioOnnx] e o MuScriptor consultam). */
        @Volatile var active: StudioThermalMode = SUSTENTADO

        fun parse(name: String?): StudioThermalMode = entries.firstOrNull { it.name == name } ?: SUSTENTADO

        fun load(context: Context): StudioThermalMode =
            parse(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null))

        fun save(context: Context, mode: StudioThermalMode) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, mode.name).apply()
            active = mode
        }

        /**
         * Teto de threads dos demais modelos ONNX (HTDemucs, ADTOF, Transkun…) no Estúdio HD. SUSTENTADO mantém o teto
         * medido do perfil (6); MÁXIMO libera todos os núcleos; FRIO 4. Perfis Leve/Equilibrado não mudam.
         */
        fun onnxCap(tier: PerfTier, cores: Int, mode: StudioThermalMode = active): Int =
            if (tier != PerfTier.ESTUDIO_HD) tier.maxThreads
            else when (mode) {
                FRIO -> min(4, tier.maxThreads)
                SUSTENTADO -> tier.maxThreads
                MAXIMO -> max(tier.maxThreads, cores)
            }
    }
}

/**
 * V7.5 (S25) — governador por headroom térmico (ADPF, `PowerManager.getThermalHeadroom`). O bug "blocos por threads —
 * 6: 44" do relatório vinha de a bateria (sensor atrasado) já estar ≥ 43,5 °C quando o MuScriptor começa, logo depois
 * do HTDemucs: o governador entrava em WARM no 1º bloco e só voltava abaixo de 42,5 °C — a música inteira a 6 threads
 * sem calibrar. O headroom do sistema mede o chip (com previsão) e volta assim que ele alivia.
 *
 * Degraus: topo (calibrado entre as candidatas do modo) → 6 → 5 → 4, com histerese de [HYST] para subir um degrau de
 * cada vez. O status térmico do sistema serve de conferência (MODERATE → no máx. 2º degrau; SEVERE+ → piso) e a bateria
 * ([MuThreads.Governor]) é o fallback quando o aparelho não informa headroom.
 */
object ThermalLadder {
    /** Histerese para subir um degrau (headroom precisa ficar este tanto abaixo do limiar de descida). */
    const val HYST = 0.08f
    /** Intervalo mínimo entre leituras do headroom (a API devolve NaN se consultada com frequência demais). */
    const val POLL_MS = 10_000L

    /** Candidatas do benchmark do MuScriptor por modo (6/7/8 num aparelho de 8 núcleos). */
    fun candidates(cores: Int, tier: PerfTier, mode: StudioThermalMode): List<Int> {
        if (tier != PerfTier.ESTUDIO_HD) return MuThreads.candidates(cores, tier)
        val c = cores.coerceAtLeast(1)
        val list = when (mode) {
            StudioThermalMode.FRIO -> listOf(4, 6)
            StudioThermalMode.SUSTENTADO -> listOf(6, c - 1)
            StudioThermalMode.MAXIMO -> listOf(6, c - 1, c)
        }
        return list.filter { it in 1..c }.distinct().sorted().ifEmpty { listOf(c) }
    }

    /** Degraus do topo ao piso: [top] → 6 → 5 → 4 (só os abaixo do topo). */
    fun rungs(top: Int): List<Int> = (listOf(top) + listOf(6, 5, 4).filter { it < top }).distinct()

    /**
     * Limiares de headroom para descer ao 2º, 3º e 4º degraus. Com os limiares do próprio aparelho (API 35:
     * headroom em que o status vira MODERATE / SEVERE), os cortes se ancoram neles; sem eles, valores fixos.
     */
    fun thresholds(mode: StudioThermalMode, moderate: Float? = null, severe: Float? = null): FloatArray {
        val m = moderate?.takeIf { it.isFinite() && it in 0.3f..1.5f }
        val s = severe?.takeIf { it.isFinite() && it in 0.3f..2f }?.let { max(it, (m ?: 0f) + 0.05f) }
        if (m != null && s != null) return when (mode) {
            StudioThermalMode.FRIO -> floatArrayOf(m - 0.25f, m - 0.15f, m - 0.05f)
            StudioThermalMode.SUSTENTADO -> floatArrayOf(m - 0.10f, m, (m + s) / 2f)
            StudioThermalMode.MAXIMO -> floatArrayOf(m, (m + s) / 2f, s - 0.02f)
        }
        return when (mode) {
            StudioThermalMode.FRIO -> floatArrayOf(0.50f, 0.60f, 0.70f)
            StudioThermalMode.SUSTENTADO -> floatArrayOf(0.70f, 0.80f, 0.90f)
            StudioThermalMode.MAXIMO -> floatArrayOf(0.85f, 0.92f, 0.98f)
        }
    }

    /**
     * V7.5 (S25 F8): "segundo plano" para o governador. O Estúdio transcreve num serviço em primeiro plano
     * (IMPORTANCE_FOREGROUND_SERVICE = 125 > 100): antes isso contava como segundo plano e forçava WARM (6 threads sem
     * spin) mesmo frio. Agora só conta abaixo do serviço em primeiro plano, e só no modo Frio; Sustentado/Máximo cortam
     * apenas por pressão térmica real.
     */
    fun isBackground(importance: Int, mode: StudioThermalMode): Boolean =
        mode == StudioThermalMode.FRIO && importance > android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE

    /** Spin-wait só no topo e fora do modo Frio. */
    fun spin(mode: StudioThermalMode, rung: Int): Boolean = rung == 0 && mode != StudioThermalMode.FRIO

    /**
     * Threads do degrau: no topo, a melhor calibrada; abaixo, a mais rápida já medida que caiba no degrau (como a
     * faixa morna da v7.4), senão o próprio degrau.
     */
    fun threadsFor(rung: Int, ladder: List<Int>, best: Int, measured: Map<Int, Double>): Int {
        if (rung <= 0) return best
        val cap = min(ladder[rung.coerceAtMost(ladder.lastIndex)], best)
        return measured.filterKeys { it <= cap }.minByOrNull { it.value }?.key ?: cap
    }

    /** V7.6: blocos E tempo por configuração de threads ("6 com spin: 25 blocos · 310 s"). */
    fun configLine(blocks: Map<String, Int>, ms: Map<String, Long>, changes: Int): String =
        "MuScriptor: blocos por threads — " + blocks.entries.joinToString(", ") { (k, v) ->
            "${k.replace("+spin", " com spin")}: $v (" + String.format(java.util.Locale.US, "%.0f s", (ms[k] ?: 0L) / 1000.0) + ")"
        } + " · trocas de degrau térmico: $changes."

    /**
     * V7.6: limiares do próprio aparelho (API 35: headroom em que o sistema entra em MODERATE e SEVERE) e os limiares de
     * descida que o modo usou — para conferir se o piso de 4 threads veio cedo demais.
     */
    fun thresholdsLine(moderate: Float?, severe: Float?, mode: StudioThermalMode): String {
        fun f(v: Float?) = v?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "n/d"
        return "MuScriptor: limiares térmicos do aparelho (API 35) — moderado ${f(moderate)} · severo ${f(severe)}; descida " +
            "(${mode.label}) em headroom " + thresholds(mode, moderate, severe).joinToString(" / ") { f(it) } + "."
    }

    class Governor(val mode: StudioThermalMode, private val levels: Int, private val thr: FloatArray) {
        private val battery = MuThreads.Governor()
        var rung = 0
            private set
        var maxHeadroom: Float? = null
            private set
        var maxStatus = StageThermal.STATUS_UNKNOWN
            private set
        val maxTempC: Double? get() = battery.maxTempC
        /** De onde veio a última decisão (para o relatório). */
        var source = "headroom"
            private set

        fun update(r: MuThreads.Reading): Int {
            val bl = battery.update(r)
            maxStatus = max(maxStatus, r.status)
            val last = levels - 1
            val h = r.headroom?.takeIf { it.isFinite() && it >= 0f }
            val wanted = if (h != null) {
                source = "headroom"
                maxHeadroom = max(maxHeadroom ?: h, h)
                val target = thr.count { h >= it }.coerceAtMost(last)
                when {
                    target >= rung -> target
                    // sobe um degrau só com folga abaixo do limiar que derrubou até aqui
                    h < thr[(rung - 1).coerceIn(0, thr.lastIndex)] - HYST -> rung - 1
                    else -> rung
                }
            } else {
                source = if (r.status >= 0) "status" else "bateria"
                when (bl) {
                    MuThreads.Level.FULL -> 0
                    MuThreads.Level.WARM -> 1
                    MuThreads.Level.HOT -> last
                }.coerceAtMost(last)
            }
            // conferência pelo status do sistema (nunca acima do que ele permite)
            val floor = when {
                r.status >= PowerManager.THERMAL_STATUS_SEVERE -> last
                r.status == PowerManager.THERMAL_STATUS_MODERATE -> min(1, last)
                else -> 0
            }
            rung = max(wanted, floor).coerceIn(0, last)
            return rung
        }

        fun summary(): String = "Térmico (${mode.label}): headroom máx. " +
            (maxHeadroom?.let { String.format(java.util.Locale.US, "%.2f", it) } ?: "n/d") +
            " · status máx. " + statusName(maxStatus) + " · bateria máx. " +
            (maxTempC?.let { String.format(java.util.Locale.US, "%.1f °C", it) } ?: "n/d") + " · decisão por $source."
    }

    fun statusName(s: Int): String = when (s) {
        PowerManager.THERMAL_STATUS_NONE -> "nenhum"
        PowerManager.THERMAL_STATUS_LIGHT -> "leve"
        PowerManager.THERMAL_STATUS_MODERATE -> "moderado"
        PowerManager.THERMAL_STATUS_SEVERE -> "severo"
        PowerManager.THERMAL_STATUS_CRITICAL -> "crítico"
        PowerManager.THERMAL_STATUS_EMERGENCY, PowerManager.THERMAL_STATUS_SHUTDOWN -> "emergência"
        else -> "n/d"
    }
}

/**
 * Leitor do headroom numa thread única, a cada [ThermalLadder.POLL_MS] (≥ 10 s, o mínimo que a API aceita sem NaN);
 * o job pesado só lê o último valor. API 30+; os limiares do aparelho vêm da API 35.
 */
class ThermalHeadroomSampler(context: Context) : AutoCloseable {
    private val pm = context.applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
    @Volatile var headroom: Float? = null
        private set
    /** Headroom em que o sistema entra em MODERATE / SEVERE (API 35), null se não informado. */
    val moderate: Float?
    val severe: Float?
    private val exec: ScheduledExecutorService? =
        if (pm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
            Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "sr-headroom").apply { isDaemon = true } }
        else null

    init {
        var m: Float? = null
        var s: Float? = null
        val p = pm
        if (p != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) runCatching {
            val t = p.thermalHeadroomThresholds
            m = t[PowerManager.THERMAL_STATUS_MODERATE]
            s = t[PowerManager.THERMAL_STATUS_SEVERE]
        }
        moderate = m
        severe = s
        exec?.scheduleWithFixedDelay({ sample() }, 0L, ThermalLadder.POLL_MS, TimeUnit.MILLISECONDS)
    }

    private fun sample() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val v = runCatching { pm?.getThermalHeadroom(10) }.getOrNull()
        if (v != null && v.isFinite()) headroom = v
    }

    override fun close() {
        exec?.shutdownNow()
    }
}
