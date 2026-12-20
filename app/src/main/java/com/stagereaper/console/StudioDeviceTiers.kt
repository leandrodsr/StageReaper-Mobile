package com.stagereaper.console

/**
 * V7.5 (S25 L3.5) — faixa de aparelho para as políticas do Estúdio (regras puras, testadas na JVM).
 * Entrada / Intermediário / Topo pelo critério real: RAM informada pelo sistema (já abaixo da nominal), núcleos e o
 * que o Android oferece para o governador térmico (headroom do ADPF na API 30, limiares do aparelho na API 35).
 * O [PerfTier] (Leve / Equilibrado / Estúdio HD) continua sendo o perfil escolhido; esta faixa só descreve o aparelho
 * e dá as políticas padrão (threads, orçamento de RAM, modo térmico, recursos e fallback).
 */
object DeviceTiers {
    enum class Tier(val label: String) { ENTRADA("Entrada"), INTERMEDIARIO("Intermediário"), TOPO("Topo") }

    enum class Thermal(val label: String) { BATERIA("bateria"), HEADROOM("headroom ADPF"), HEADROOM_LIMIARES("headroom ADPF + limiares do aparelho") }

    class Policy(
        val tier: Tier,
        val perf: PerfTier,
        val threads: Int,
        /** Fração da RAM livre real (availMem − limite de memória baixa) que o Estúdio pode ocupar. */
        val ramFraction: Double,
        val mode: StudioThermalMode,
        val thermal: Thermal,
        val resources: String,
        val fallback: String
    )

    /**
     * V7.5 (S25 F9): Entrada só abaixo de [ENTRADA_MAX_GB] informados (4 GB físicos ≈ 3,6 GB) — um aparelho de 6 GB
     * físicos mostra ~5,1–5,4 GB e caía em Entrada (2 threads) mesmo com 8 núcleos.
     */
    const val ENTRADA_MAX_GB = 4.5

    fun tier(totalRamGb: Double, cores: Int): Tier = when {
        totalRamGb < ENTRADA_MAX_GB || cores < 6 -> Tier.ENTRADA
        totalRamGb <= 8.5 -> Tier.INTERMEDIARIO
        else -> Tier.TOPO
    }

    fun thermal(sdk: Int): Thermal = when {
        sdk >= 35 -> Thermal.HEADROOM_LIMIARES
        sdk >= 30 -> Thermal.HEADROOM
        else -> Thermal.BATERIA
    }

    fun policy(totalRamGb: Double, cores: Int, sdk: Int): Policy {
        val c = cores.coerceAtLeast(1)
        return when (tier(totalRamGb, cores)) {
            Tier.ENTRADA -> Policy(Tier.ENTRADA, PerfTier.LEVE, minOf(2, c), 0.35, StudioThermalMode.FRIO, thermal(sdk),
                "Basic Pitch + PESTO + ADTOF, sem separador", "Basic Pitch")
            Tier.INTERMEDIARIO -> Policy(Tier.INTERMEDIARIO, PerfTier.EQUILIBRADO, minOf(4, c), 0.5, StudioThermalMode.SUSTENTADO, thermal(sdk),
                "HTDemucs rápido + MuScriptor small + ADTOF", "MuScriptor small → Basic Pitch")
            Tier.TOPO -> Policy(Tier.TOPO, PerfTier.ESTUDIO_HD, maxOf(1, c - 1), 0.6, StudioThermalMode.SUSTENTADO, thermal(sdk),
                "HTDemucs HD 6 stems (50%/Ultra) + MuScriptor medium/large + ADTOF + RMVPE/Transkun", "medium → small → Basic Pitch")
        }
    }

    /** Orçamento de RAM do Estúdio sobre a RAM livre REAL (não sobre a total). */
    fun ramBudgetBytes(p: Policy, avail: Long, lowMemThreshold: Long): Long =
        ((avail - lowMemThreshold).coerceAtLeast(0L) * p.ramFraction).toLong()

    fun line(p: Policy): String = "Aparelho: faixa ${p.tier.label} (perfil sugerido ${p.perf.label}) · ${p.threads} threads no topo · " +
        "RAM até ${(p.ramFraction * 100).toInt()}% da livre · modo ${p.mode.label} · térmico por ${p.thermal.label}."
}
