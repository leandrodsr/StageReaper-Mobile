package com.stagereaper.console

import android.content.Context

/** v6.2 — Motores de transcrição por pista (seletor modular estilo DAW). */
enum class TxEngine(val label: String) {
    BASIC_PITCH("Basic Pitch"),
    PESTO("PESTO"),
    ADTOF("ADTOF"),
    ENERGY("Energia (embutido)"),
    MUSCRIPTOR("MuScriptor");

    /** Precisa de pacote baixado? (Basic Pitch e o detector por energia vêm no APK.) */
    fun available(context: Context): Boolean = when (this) {
        BASIC_PITCH, ENERGY -> true
        PESTO -> StudioModelStore.isInstalled(context, StudioModelStore.Pack.PESTO)
        ADTOF -> StudioModelStore.isInstalled(context, StudioModelStore.Pack.ADTOF)
        MUSCRIPTOR -> StudioMuScriptorStore.installed(context).isNotEmpty()
    }
}

object StudioEngines {
    /** Motores possíveis por pista, na ordem do seletor. */
    fun options(part: StudioTranscriber.Part): List<TxEngine> = when (part) {
        StudioTranscriber.Part.DRUMS -> listOf(TxEngine.ADTOF, TxEngine.MUSCRIPTOR, TxEngine.ENERGY)
        StudioTranscriber.Part.VOCALS -> listOf(TxEngine.PESTO, TxEngine.MUSCRIPTOR, TxEngine.BASIC_PITCH)
        StudioTranscriber.Part.GUITAR, StudioTranscriber.Part.BASS, StudioTranscriber.Part.KEYS ->
            listOf(TxEngine.MUSCRIPTOR, TxEngine.BASIC_PITCH)
        else -> listOf(TxEngine.BASIC_PITCH)
    }

    /**
     * Pré-seleção do perfil, já com o fallback para o que está baixado:
     *  Leve → Basic Pitch + PESTO + ADTOF; Equilibrado/Estúdio HD → MuScriptor (small/medium) em guitarra, baixo e voz
 *  (voz volta ao PESTO se ele não ouvir voz) + ADTOF na bateria + HPSS/Basic Pitch no teclado.
     */
    fun preset(context: Context, part: StudioTranscriber.Part, tier: PerfTier): TxEngine {
        val wantMu = tier != PerfTier.LEVE && StudioMuScriptorStore.resolve(context, null, tier) != null
        val wish = when (part) {
            StudioTranscriber.Part.DRUMS -> TxEngine.ADTOF
            StudioTranscriber.Part.VOCALS -> if (wantMu) TxEngine.MUSCRIPTOR else TxEngine.PESTO
            StudioTranscriber.Part.GUITAR, StudioTranscriber.Part.BASS -> if (wantMu) TxEngine.MUSCRIPTOR else TxEngine.BASIC_PITCH
            // Teclado: HPSS + Basic Pitch ganhou do MuScriptor na bancada (Spring 0,261 × 0,190)
            else -> TxEngine.BASIC_PITCH
        }
        return if (wish.available(context)) wish else fallback(context, part)
    }

    fun fallback(context: Context, part: StudioTranscriber.Part): TxEngine = when (part) {
        StudioTranscriber.Part.DRUMS -> if (TxEngine.ADTOF.available(context)) TxEngine.ADTOF else TxEngine.ENERGY
        StudioTranscriber.Part.VOCALS -> if (TxEngine.PESTO.available(context)) TxEngine.PESTO else TxEngine.BASIC_PITCH
        else -> TxEngine.BASIC_PITCH
    }
}
