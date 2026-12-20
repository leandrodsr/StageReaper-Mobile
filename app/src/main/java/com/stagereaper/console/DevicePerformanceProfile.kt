package com.stagereaper.console

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import kotlin.math.roundToInt

/**
 * v6.1 — Perfil de desempenho estilo PC (Leve / Equilibrado / Estúdio HD).
 *
 * Detecta RAM total ([ActivityManager.MemoryInfo.totalMem]), núcleos e SoC ([Build.SOC_MODEL]) na primeira abertura,
 * aplica o nível recomendado e permite troca manual (Perfil, selo do aparelho, Transcrever e Mixer).
 *
 * O perfil controla o que pesa no aparelho: threads do ONNX Runtime (XNNPACK), tamanho das janelas de inferência
 * (Basic Pitch, ADTOF, PESTO), liberação de buffers a cada bloco, a separação sugerida e o SoundFont sugerido.
 */
enum class PerfTier(
    val label: String,
    val short: String,
    /** Teto de threads do ONNX Runtime / XNNPACK. */
    val maxThreads: Int,
    /** Janelas do Basic Pitch por chamada (cada janela ≈ 2 s de áudio). */
    val bpBatch: Int,
    /** Janela da bateria neural (quadros de 10 ms) e da voz neural (segundos). */
    val windowSec: Int,
    /** Sessões sem arena/plano de memória (buffers devolvidos a cada bloco). */
    val lowMemory: Boolean,
    /** Separação sugerida no Transcrever (null = áudio completo, sem separador). */
    val suggestedPack: StudioModelStore.Pack?,
    /** SoundFont sugerido no Mixer (null = Padrão embutido). */
    val suggestedSoundFont: StudioSoundFontStore.Pack?,
    val summary: String
) {
    LEVE(
        "Leve", "Leve", 2, 1, 8, true, null, StudioSoundFontStore.Pack.ROCK_HD,
        "Janelas de 8 s, 2 threads, buffers liberados a cada bloco. Basic Pitch + PESTO + ADTOF (pico < 200 MB)."
    ),
    EQUILIBRADO(
        "Equilibrado", "Equil.", 4, 2, 12, true, StudioModelStore.Pack.FAST, StudioSoundFontStore.Pack.ROCK_HD,
        "Janelas de 12 s, 4 threads. MuScriptor small + ADTOF (sem o pacote: PESTO/Basic Pitch)."
    ),
    ESTUDIO_HD(
        "Estúdio HD", "HD", 6, 4, 26, false, StudioModelStore.Pack.HD, StudioSoundFontStore.Pack.FLUID_HD,
        "Janelas amplas (26 s), até 6 threads (MuScriptor calibra 4/6/8). HTDemucs 6 stems + MuScriptor medium + ADTOF; libera o MuScriptor large (Ultra)."
    );
}

object DevicePerformanceProfile {
    private const val PREFS = "stagereaper_perf"
    private const val KEY_CHOICE = "choice"   // "AUTO" ou o nome de um PerfTier

    data class Hardware(val totalRamGb: Double, val cores: Int, val soc: String, val model: String) {
        val ramLabel: String get() = "${(totalRamGb * 10).roundToInt() / 10.0} GB"
    }

    @Volatile var active: PerfTier = PerfTier.ESTUDIO_HD
        private set

    fun hardware(context: Context): Hardware {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mi = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        val soc = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            listOf(Build.SOC_MANUFACTURER, Build.SOC_MODEL).filter { it.isNotBlank() && it != Build.UNKNOWN }.joinToString(" ")
        } else ""
        return Hardware(mi.totalMem / 1_073_741_824.0, Runtime.getRuntime().availableProcessors(),
            soc.ifBlank { Build.HARDWARE }, "${Build.MANUFACTURER} ${Build.MODEL}")
    }

    /**
     * RAM informada pelo sistema fica abaixo da nominal (8 GB → ~7,4 GB; 12 GB → ~11 GB), por isso os cortes ficam
     * em 5,5 e 8,5 GB: abaixo de 6 GB nominais = Leve, 6–8 GB = Equilibrado, acima de 8 GB (S25: 12 GB) = Estúdio HD.
     */
    fun recommended(hw: Hardware): PerfTier = when {
        // V7.5 (S25 F9): 6 GB físicos (~5,1–5,4 GB informados) não são mais "Leve" (2 threads): vão a Equilibrado
        hw.totalRamGb < DeviceTiers.ENTRADA_MAX_GB -> PerfTier.LEVE
        hw.totalRamGb <= 8.5 -> PerfTier.EQUILIBRADO
        else -> PerfTier.ESTUDIO_HD
    }

    /** null = Automático (recomendado). */
    fun choice(context: Context): PerfTier? {
        val v = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CHOICE, "AUTO") ?: "AUTO"
        return PerfTier.entries.firstOrNull { it.name == v }
    }

    /** Lê a escolha salva (ou a recomendação) e aplica. Chamado na abertura do app. */
    fun init(context: Context): PerfTier {
        active = choice(context) ?: recommended(hardware(context))
        return active
    }

    fun set(context: Context, tier: PerfTier?) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_CHOICE, tier?.name ?: "AUTO").apply()
        active = tier ?: recommended(hardware(context))
    }

    /** Próximo perfil no atalho rápido (Leve → Equilibrado → Estúdio HD → Automático). */
    fun cycle(context: Context): PerfTier {
        val next = when (choice(context)) {
            null -> PerfTier.LEVE
            PerfTier.LEVE -> PerfTier.EQUILIBRADO
            PerfTier.EQUILIBRADO -> PerfTier.ESTUDIO_HD
            PerfTier.ESTUDIO_HD -> null
        }
        set(context, next)
        return active
    }

    fun badge(context: Context): String = (if (choice(context) == null) "Auto · " else "") + active.label
}
