package com.stagereaper.console

import android.content.Context

/** v6.2 — Motores de transcrição por pista (seletor modular estilo DAW). */
enum class TxEngine(val label: String) {
    BASIC_PITCH("Basic Pitch"),
    /** V7.5 (S25): detector de f0 da voz — RMVPE Pro no stem vocal quando instalado, PESTO de reserva. */
    PESTO("RMVPE / PESTO"),
    ADTOF("ADTOF"),
    ENERGY("Energia (embutido)"),
    MUSCRIPTOR("MuScriptor"),
    /** v6.5: piano (Transkun V2), só na pista de Teclado. */
    TRANSKUN("Transkun (piano)"),
    /** v7.1: Cifra tirada das notas já transcritas (sem modelo extra). Só na pista Cifra. */
    NOTES("Notas transcritas");

    /** Precisa de pacote baixado? (Basic Pitch e o detector por energia vêm no APK.) */
    fun available(context: Context): Boolean = when (this) {
        BASIC_PITCH, ENERGY, NOTES -> true
        // V7.5 (S25 F3): o RMVPE sozinho já basta (o executor usa o RMVPE no stem vocal e o Basic Pitch de reserva);
        // antes, sem o pacote PESTO, o preset caía para o MuScriptor e o RMVPE nunca rodava
        PESTO -> StudioModelStore.isInstalled(context, StudioModelStore.Pack.PESTO) ||
            StudioModelStore.isInstalled(context, StudioModelStore.Pack.RMVPE)
        ADTOF -> StudioModelStore.isInstalled(context, StudioModelStore.Pack.ADTOF)
        MUSCRIPTOR -> StudioMuScriptorStore.installed(context).isNotEmpty()
        // ~2 GB de pico por segmento de 16 s (segmentos de 8 s derrubam o F1 de 0,91 para 0,50): só no Estúdio HD
        TRANSKUN -> StudioModelStore.isInstalled(context, StudioModelStore.Pack.TRANSKUN) && DevicePerformanceProfile.active == PerfTier.ESTUDIO_HD
    }
}

object StudioEngines {
    /** Motores possíveis por pista, na ordem do seletor. */
    fun options(part: StudioTranscriber.Part): List<TxEngine> = when (part) {
        StudioTranscriber.Part.DRUMS -> listOf(TxEngine.ADTOF, TxEngine.MUSCRIPTOR, TxEngine.ENERGY)
        StudioTranscriber.Part.VOCALS -> listOf(TxEngine.PESTO, TxEngine.MUSCRIPTOR, TxEngine.BASIC_PITCH)
        StudioTranscriber.Part.GUITAR, StudioTranscriber.Part.BASS -> listOf(TxEngine.MUSCRIPTOR, TxEngine.BASIC_PITCH)
        StudioTranscriber.Part.KEYS -> listOf(TxEngine.MUSCRIPTOR, TxEngine.BASIC_PITCH, TxEngine.TRANSKUN)
        // v7.1 (D1): Cifra pelas notas transcritas (padrão, 0 modelo extra) ou pelo Basic Pitch (opção manual)
        StudioTranscriber.Part.CHORDS -> listOf(TxEngine.NOTES, TxEngine.BASIC_PITCH)
        else -> listOf(TxEngine.BASIC_PITCH)
    }

    /**
     * Pré-seleção do perfil, já com o fallback para o que está baixado:
     *  Leve → Basic Pitch + PESTO + ADTOF; Equilibrado/Estúdio HD → MuScriptor (small/medium) em guitarra, baixo e voz
 *  (voz volta ao PESTO se ele não ouvir voz) + ADTOF na bateria + HPSS/Basic Pitch no teclado (Transkun opcional).
     */
    fun preset(context: Context, part: StudioTranscriber.Part, tier: PerfTier): TxEngine {
        val wantMu = tier != PerfTier.LEVE && StudioMuScriptorStore.resolve(context, null, tier) != null
        hdPreset(part, tier, StudioModelStore.isInstalled(context, StudioModelStore.Pack.RMVPE),
            StudioModelStore.isInstalled(context, StudioModelStore.Pack.TRANSKUN))
            ?.takeIf { it.available(context) }?.let { return it }
        val wish = when (part) {
            StudioTranscriber.Part.DRUMS -> TxEngine.ADTOF
            // v6.5: voz de volta ao MuScriptor em todos os perfis com MuScriptor (como na v6.3); o PESTO só entra quando ele
            // não ouve voz. A troca da v6.4 (PESTO direto no Estúdio HD) tirou a voz do compasso.
            StudioTranscriber.Part.VOCALS -> if (wantMu) TxEngine.MUSCRIPTOR else TxEngine.PESTO
            StudioTranscriber.Part.GUITAR, StudioTranscriber.Part.BASS -> if (wantMu) TxEngine.MUSCRIPTOR else TxEngine.BASIC_PITCH
            StudioTranscriber.Part.CHORDS -> TxEngine.NOTES
            // Teclado: HPSS + Basic Pitch ganhou do MuScriptor na bancada (Spring 0,261 × 0,190)
            else -> TxEngine.BASIC_PITCH
        }
        return if (wish.available(context)) wish else fallback(context, part)
    }

    /**
     * V7.5 (S25) — no Estúdio HD (stems limpos do HTDemucs 6): Voz no detector de f0 (RMVPE Pro FP16 quando instalado,
     * PESTO com passa-faixa vocal de reserva) e Teclado no Transkun V2 (stem Piano). Antes ambos caíam no MuScriptor /
     * Basic Pitch por padrão e o RMVPE/Transkun nunca rodavam. null = segue o preset de sempre.
     * Atenção (bancada v6.4): PESTO direto já tirou a voz do compasso; com o RMVPE é preciso A/B no S25.
     */
    fun hdPreset(part: StudioTranscriber.Part, tier: PerfTier, rmvpeInstalled: Boolean, transkunInstalled: Boolean): TxEngine? {
        return when (part) {
            // V7.5 (S25 F3): Voz no RMVPE em todo perfil com separador (Equilibrado = 4 stems com voz), não só no HD;
            // o usuário ainda pode escolher o MuScriptor à mão
            StudioTranscriber.Part.VOCALS -> if (rmvpeInstalled && tier != PerfTier.LEVE) TxEngine.PESTO else null
            // Transkun: ~2 GB por segmento — só no Estúdio HD (TxEngine.available já exige)
            StudioTranscriber.Part.KEYS -> if (transkunInstalled && tier == PerfTier.ESTUDIO_HD) TxEngine.TRANSKUN else null
            else -> null
        }
    }

    fun fallback(context: Context, part: StudioTranscriber.Part): TxEngine = when (part) {
        StudioTranscriber.Part.DRUMS -> if (TxEngine.ADTOF.available(context)) TxEngine.ADTOF else TxEngine.ENERGY
        StudioTranscriber.Part.VOCALS -> if (TxEngine.PESTO.available(context)) TxEngine.PESTO else TxEngine.BASIC_PITCH
        StudioTranscriber.Part.CHORDS -> TxEngine.NOTES
        else -> TxEngine.BASIC_PITCH
    }
}
