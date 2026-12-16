package com.stagereaper.console

import org.json.JSONObject

/**
 * v7.4 — Transcrição calibrada: perfis e chaves Liga/Desliga do pós-processamento (puro, testado na JVM).
 *
 * As redes neurais rodam uma vez; o que sai delas fica no cache bruto ([TxRawCache]). Estas chaves só mudam o
 * pós-processamento (ordem fixa em [TxCalibPipeline]), então trocar de perfil regera a partitura sem reabrir modelo.
 *
 *  • [Profile.RAW] "Cru (IA Pura)": tudo desligado — exatamente a saída da v7.3.
 *  • [Profile.CALIBRATED] "Calibrado (Recomendado)": só o que melhorou a bancada v7.4 (Nothing Ever Dies + Kiss + Spring).
 *  • [Profile.CUSTOM] "Personalizado": qualquer combinação (inclui o divisor Base × Solo, experimental).
 */
data class TxCalibSettings(
    /** a) uma pista por programa GM do MuScriptor (Overdriven, Distortion, Clean, Strings, Synth Lead…), com piso. */
    val gmTracks: Boolean = false,
    /** Costura na fronteira dos blocos de 5 s, dentro do decodificador (seek ± 60 ms, mesma pista e altura). */
    val stitch: Boolean = false,
    /** b) poda de harmônicos de distorção (+12/+19) simultâneos e mais fracos que a fundamental. */
    val harmonics: Boolean = false,
    /** c) janela refratária de 35 ms no chimbal/pratos (por peça). */
    val drumRefractory: Boolean = false,
    /** d) ataque encaixado no transiente real (±40 ms) antes da quantização. */
    val onsetSnap: Boolean = false,
    /** e) lacunas < 85 ms da mesma nota sem novo ataque (energia não sobe na emenda). */
    val gapStitch: Boolean = false,
    /** f) notas longas sobre ataques seguintes: Voz 2 (pautas) ou Let Ring (TAB), sem cortar o sustain. */
    val voices: Boolean = false,
    /** g) bends e vibrato pela curva f0 (só trechos de 1 nota). */
    val expression: Boolean = false,
    /** h) divisor simbólico Guitarra Base × Solo (experimental). */
    val baseSolo: Boolean = false,
    /**
     * v7.4: "Outros" do Basic Pitch sai quando o MuScriptor já entregou teclado/cordas/synth com programa próprio
     * (Nothing Ever Dies: 2.263 notas, 17% repetidas e 95% das restantes fora do .mid do site — precisão do conjunto
     * 0,646 → 0,843, revocação 0,870 → 0,855). Kiss/Spring: o MuScriptor não dá teclado próprio → nada muda.
     */
    val suppressOthers: Boolean = false
) {
    enum class Profile(val label: String) { RAW("Cru (IA Pura)"), CALIBRATED("Calibrado (Recomendado)"), CUSTOM("Personalizado") }

    /** Perfil a que estas chaves correspondem (qualquer combinação fora dos dois prontos é Personalizado). */
    val profile: Profile get() = when (this) {
        RAW -> Profile.RAW
        CALIBRATED -> Profile.CALIBRATED
        else -> Profile.CUSTOM
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("gmTracks", gmTracks); put("stitch", stitch); put("harmonics", harmonics); put("drumRefractory", drumRefractory)
        put("onsetSnap", onsetSnap); put("gapStitch", gapStitch); put("voices", voices); put("expression", expression)
        put("baseSolo", baseSolo); put("suppressOthers", suppressOthers)
    }

    companion object {
        val RAW = TxCalibSettings()

        /**
         * Aprovados na bancada v7.4 (Nothing Ever Dies × .mid do site do MuScriptor; Kiss e Spring de controle):
         *  • pistas GM: Cordas passam a existir (F1 0 → 0,86) sem mexer em guitarra/baixo/bateria;
         *  • Voz 2 / Let Ring: notas longas da guitarra inteiras na partitura 0,233 → 0,613 (F1 com fim 0,664 → 0,690).
         * Desligados (pioram ou não mudam nada nas 3 músicas): costura de 5 s (o prólogo de "tie" já segura a nota;
         * 21 fins na fronteira × 23 esperados ao acaso; F1 0,816 → 0,814), harmônicos (0,816 → 0,810), snapping
         * (Kiss: notas longas 0,12 → 0,10), lacunas (0,816 → 0,720), refratária (0 disparos duplos: o detector do ADTOF já
         * tem 50 ms por peça), expressão (o .mid não escreve bend; 3 de 6 marcações da guitarra caíram em acorde) e Base × Solo.
         */
        val CALIBRATED = TxCalibSettings(gmTracks = true, voices = true, suppressOthers = true)

        fun of(profile: Profile, custom: TxCalibSettings): TxCalibSettings = when (profile) {
            Profile.RAW -> RAW
            Profile.CALIBRATED -> CALIBRATED
            Profile.CUSTOM -> custom
        }

        fun fromJson(o: JSONObject?): TxCalibSettings {
            if (o == null) return CALIBRATED
            val d = CALIBRATED
            return TxCalibSettings(
                gmTracks = o.optBoolean("gmTracks", d.gmTracks), stitch = o.optBoolean("stitch", d.stitch),
                harmonics = o.optBoolean("harmonics", d.harmonics), drumRefractory = o.optBoolean("drumRefractory", d.drumRefractory),
                onsetSnap = o.optBoolean("onsetSnap", d.onsetSnap), gapStitch = o.optBoolean("gapStitch", d.gapStitch),
                voices = o.optBoolean("voices", d.voices), expression = o.optBoolean("expression", d.expression),
                baseSolo = o.optBoolean("baseSolo", d.baseSolo),
                suppressOthers = o.optBoolean("suppressOthers", d.suppressOthers)
            )
        }
    }
}
