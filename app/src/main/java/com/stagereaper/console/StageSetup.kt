package com.stagereaper.console

import org.json.JSONObject

/**
 * v7.1 (Frente 4) — setup genérico. A interface não traz mais marcas de hardware pessoal fixas: cada integrante da
 * banda descreve o próprio kit em Perfil → "Meu Equipamento / Setup" (vai no backup .JSON e .ZIP, dentro do perfil).
 */
data class GearSetup(
    /** Apelido do celular/tablet (vazio = nome detectado do aparelho). */
    val deviceNickname: String = "",
    /** Apelido da interface USB (vazio = nome que a interface informa, `AudioDeviceInfo.productName`). */
    val usbInterfaceNickname: String = "",
    /** Saída principal / mesa (L-R) — ex.: "Mesa digital 12 canais". */
    val mainOutput: String = "",
    /** Monitoramento — ex.: "In-ear sem fio", "Fone", "Caixa de retorno". */
    val monitoring: String = "",
    /** Função na banda. */
    val role: String = "",
    val notes: String = ""
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("schema", SCHEMA)
        put("deviceNickname", deviceNickname)
        put("usbInterfaceNickname", usbInterfaceNickname)
        put("mainOutput", mainOutput)
        put("monitoring", monitoring)
        put("role", role)
        put("notes", notes)
    }

    companion object {
        const val SCHEMA = 1
        private const val MAX = 120

        fun fromJson(obj: JSONObject?): GearSetup {
            if (obj == null) return GearSetup()
            fun s(k: String, max: Int = MAX) = obj.optString(k, "").trim().take(max)
            return GearSetup(s("deviceNickname"), s("usbInterfaceNickname"), s("mainOutput"), s("monitoring"), s("role"), s("notes", 1000))
        }
    }
}

/** Rótulos funcionais neutros (sem marcas), usados no cabeçalho, Mixer, Gravar e Vídeo. */
object GearLabels {
    @Volatile var setup: GearSetup = GearSetup()

    const val DEVICE = "Aparelho"
    const val USB_INTERFACE = "Interface USB"
    const val MAIN_OUTPUT = "Saída Principal / Mesa L-R"

    /** Nome da interface USB: apelido do Setup > nome informado pela interface > "Interface USB". */
    fun usbName(productName: String?, deviceModel: String? = null): String {
        setup.usbInterfaceNickname.takeIf { it.isNotBlank() }?.let { return it }
        val raw = productName?.trim().orEmpty()
        // Alguns aparelhos devolvem o próprio modelo como "productName" da rota USB: não é o nome da interface
        if (raw.isBlank() || (deviceModel != null && raw.equals(deviceModel.trim(), ignoreCase = true))) return USB_INTERFACE
        return raw
    }

    fun deviceName(model: String?): String =
        setup.deviceNickname.takeIf { it.isNotBlank() } ?: model?.trim()?.takeIf { it.isNotBlank() } ?: DEVICE

    fun inputLabel(usbConnected: Boolean, productName: String?, deviceModel: String?): String =
        if (usbConnected) usbName(productName, deviceModel) else "Mic do aparelho"
}

/**
 * v7.1 (Frente 4) — presets do Mixer com nomes neutros. Os nomes antigos (com marca/modelo) estão salvos nas
 * preferências e nos backups da v7.0: são convertidos na leitura, sem perder o ajuste.
 */
object MixerPresetNames {
    const val DIRECT = "Direto (Interface USB)"
    const val SHOW_IN_EAR = "Show In-Ear"
    const val PHONE_MIC = "Mic do Aparelho"
    const val DRUM_KIT = "Bateria Kit"
    val ALL = listOf(DIRECT, SHOW_IN_EAR, PHONE_MIC, DRUM_KIT)

    fun migrate(name: String?): String {
        val n = name?.trim().orEmpty()
        if (n.isEmpty()) return DIRECT
        val low = n.lowercase()
        return when {
            n == DIRECT || n == PHONE_MIC || n == SHOW_IN_EAR || n == DRUM_KIT -> n
            // v7.0: "Direto Momix"; variações antigas com a marca da interface ou da mesa
            low.contains("momix") || low.contains("joyo") || low.contains("xr12") || Regex("\\bx12\\b").containsMatchIn(low) ||
                low.startsWith("direto") -> DIRECT
            // v7.0: "Mic S25" (e qualquer "Mic <modelo do celular>")
            low.contains("s25") || low.startsWith("mic ") || low == "mic" -> PHONE_MIC
            else -> n // presets do usuário ("Flat / Neutro" etc.) ficam como estão
        }
    }
}
