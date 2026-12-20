package com.stagereaper.console

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import kotlinx.coroutines.delay

/**
 * V7.5 (auditoria C6/C7) — governador térmico comum aos jobs pesados do Estúdio (MuScriptor, Demucs, Transkun).
 * A temperatura da bateria esquenta depois do chip; o status térmico do sistema (Android 10+, PowerManager) adianta o
 * corte: MODERATE conta como "morno" (43,5 °C) e SEVERE ou pior como "quente" (46 °C) nas faixas que o
 * [MuThreads.Governor] já usa. Sem status (aparelho não informa), vale a bateria como antes.
 */
internal object StageThermal {
    const val STATUS_UNKNOWN = -1
    /** Espera máxima por segmento esfriando antes de seguir mesmo assim (o job nunca trava). */
    const val MAX_COOL_WAIT_MS = 30_000L
    const val HOT_PAUSE_MS = 1_500L
    const val WARM_PAUSE_MS = 150L

    /** Temperatura que o governador enxerga: a da bateria, puxada para cima pelo status do sistema. */
    fun effectiveTempC(batteryC: Double?, status: Int): Double? = when {
        status >= PowerManager.THERMAL_STATUS_SEVERE -> maxOf(batteryC ?: MuThreads.HOT_C, MuThreads.HOT_C)
        status == PowerManager.THERMAL_STATUS_MODERATE -> maxOf(batteryC ?: MuThreads.WARM_C, MuThreads.WARM_C)
        else -> batteryC
    }

    /** Pausa entre segmentos de Demucs/Transkun: quente espera esfriar, morno respira um pouco, frio segue direto. */
    fun pauseMs(effC: Double?): Long = when {
        effC == null -> 0L
        effC >= MuThreads.HOT_C -> HOT_PAUSE_MS
        effC >= MuThreads.WARM_C -> WARM_PAUSE_MS
        else -> 0L
    }

    fun status(context: Context): Int = runCatching {
        (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)?.currentThermalStatus
    }.getOrNull() ?: STATUS_UNKNOWN

    fun batteryTempC(context: Context): Double? = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            ?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
            ?.takeIf { it != Int.MIN_VALUE }?.let { it / 10.0 }
    }.getOrNull()

    fun effectiveTempC(context: Context): Double? = effectiveTempC(batteryTempC(context), status(context))

    /** Entre segmentos: espera esfriar (até [MAX_COOL_WAIT_MS]) quando quente; pausa curta quando morno. */
    suspend fun cooldown(context: Context) {
        var waited = 0L
        while (true) {
            val p = pauseMs(effectiveTempC(context))
            if (p == 0L) return
            delay(p)
            if (p < HOT_PAUSE_MS) return
            waited += p
            if (waited >= MAX_COOL_WAIT_MS) return
        }
    }
}
