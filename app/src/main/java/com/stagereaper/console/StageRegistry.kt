package com.stagereaper.console

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf

/**
 * V7.5 — Cadastro universal: fonte única dos nomes que o usuário cadastrou (aparelho, interface USB, mesa, perfil e
 * banda). Todo rótulo de hardware/identidade do app passa por aqui, para nunca aparecer um texto genérico ("Mic do
 * aparelho", "Interface USB") onde existe um item cadastrado. Kotlin puro (testado na JVM), sem marcas fixas.
 *
 * Ordem de preferência: apelido do Setup (Perfil → Meu Equipamento) > nome que o Android informa > rótulo neutro.
 */
object StageRegistry {
    const val SEP = " • "
    const val NO_BAND = "Criar Banda"
    const val NO_PROFILE = "Perfil"

    /** Nome do aparelho: apelido do Setup > modelo detectado > "Aparelho". */
    fun deviceName(setup: GearSetup, model: String?): String =
        setup.deviceNickname.trim().takeIf { it.isNotEmpty() } ?: model?.trim()?.takeIf { it.isNotEmpty() } ?: GearLabels.DEVICE

    /**
     * Nome da interface USB: apelido do Setup > nome informado pela interface > "Interface USB". Alguns aparelhos
     * devolvem o próprio modelo como nome da rota USB: isso não é o nome da interface.
     */
    fun usbName(setup: GearSetup, productName: String?, model: String?): String {
        setup.usbInterfaceNickname.trim().takeIf { it.isNotEmpty() }?.let { return it }
        val raw = productName?.trim().orEmpty()
        if (raw.isEmpty() || (model != null && raw.equals(model.trim(), ignoreCase = true))) return GearLabels.USB_INTERFACE
        return raw
    }

    /** Fonte da entrada: a interface quando há USB, senão o próprio aparelho (microfone interno). */
    fun inputSource(setup: GearSetup, usbConnected: Boolean, productName: String?, model: String?): String =
        if (usbConnected) usbName(setup, productName, model) else deviceName(setup, model)

    /** Chip de entrada: "IN: Joyo Momix" / "IN: Samsung S25" (OFF/erro quando o stream não está ativo). */
    fun inChip(source: String, enabled: Boolean, active: Boolean): String = when {
        !enabled -> "IN: OFF"
        !active -> "IN: $source ⚠"
        else -> "IN: $source"
    }

    /** Canais da saída: "LR" com os dois em estéreo; "L=VS / R=Click" no roteamento dividido; mudo explícito. */
    fun channelLabel(vsRoute: Int, clickRoute: Int): String {
        if (vsRoute == NativeAudioBridge.ROUTE_LR && clickRoute == NativeAudioBridge.ROUTE_LR) return "LR"
        val parts = ArrayList<String>(2)
        sideOf(vsRoute)?.let { parts.add("$it=VS") } ?: parts.add("VS ${routeWord(vsRoute)}")
        sideOf(clickRoute)?.let { parts.add("$it=Click") } ?: parts.add("Click ${routeWord(clickRoute)}")
        // L antes de R (leitura do cabo: ponta = L)
        return parts.sortedBy { if (it.startsWith("R=")) 1 else 0 }.joinToString(" / ")
    }

    private fun sideOf(route: Int): String? = when (route) {
        NativeAudioBridge.ROUTE_L -> "L"
        NativeAudioBridge.ROUTE_R -> "R"
        else -> null
    }

    private fun routeWord(route: Int): String = when (route) {
        NativeAudioBridge.ROUTE_LR -> "LR"
        NativeAudioBridge.ROUTE_MUTE -> "mudo"
        else -> "?"
    }

    /** Destino da saída: a interface USB, o fone P2 do aparelho ou o próprio aparelho. */
    fun outputDestination(setup: GearSetup, usbOut: Boolean, wired: Boolean, productName: String?, model: String?): String = when {
        usbOut -> usbName(setup, productName, model)
        wired -> "${deviceName(setup, model)} (P2)"
        else -> deviceName(setup, model)
    }

    /** Botão de saída unificado: "OUT: Samsung S25 • LR" / "OUT: Joyo Momix • L=VS / R=Click" / "OUT: MUDO". */
    fun outChip(destination: String, vsRoute: Int, clickRoute: Int, enabled: Boolean, active: Boolean): String = when {
        !enabled -> "OUT: MUDO"
        !active -> "OUT: $destination ⚠"
        else -> "OUT: $destination$SEP${channelLabel(vsRoute, clickRoute)}"
    }

    /**
     * Nome curto para chips apertados: a última palavra de um nome composto ("Samsung S25" → "S25", "Joyo Momix" →
     * "Momix", "Behringer XR12" → "XR12"); o sufixo "(P2)" do fone é mantido. No máximo 12 caracteres.
     */
    fun shortName(name: String): String {
        val n = name.trim()
        val p2 = n.endsWith("(P2)")
        val base = n.removeSuffix("(P2)").trim()
        val words = base.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val short = (if (words.size > 1) words.last() else base).take(12)
        return if (p2) "$short (P2)" else short
    }

    /** V7.5 (teste no S25): chip de saída curto, só o destino — "OUT: S25"; os canais ficam no painel de roteamento. */
    fun outShortChip(destination: String, enabled: Boolean, active: Boolean): String = when {
        !enabled -> "OUT: MUDO"
        !active -> "OUT: ${shortName(destination)} ⚠"
        else -> "OUT: ${shortName(destination)}"
    }

    /** Iniciais: "Leandro Rodrigues" → "LR"; "Thriller" → "TH"; vazio → [fallback]. */
    fun initials(name: String, fallback: String = "SR"): String {
        val words = name.trim().split(Regex("\\s+")).filter { w -> w.any { it.isLetterOrDigit() } }
        if (words.isEmpty()) return fallback
        if (words.size == 1) return words[0].filter { it.isLetterOrDigit() }.take(2).uppercase()
        return (words[0].first { it.isLetterOrDigit() }.toString() + words[1].first { it.isLetterOrDigit() }).uppercase()
    }

    /** Identidade da banda, igual em retrato e paisagem: "TH • Thriller". */
    fun bandChip(bandName: String?): String {
        val n = bandName?.trim().orEmpty()
        return if (n.isEmpty()) NO_BAND else initials(n) + SEP + n
    }

    /** Identidade do perfil: "LR • Leandro" (primeiro nome; o completo fica no Perfil). */
    fun profileChip(profileName: String?): String {
        val n = profileName?.trim().orEmpty()
        if (n.isEmpty()) return NO_PROFILE
        return initials(n) + SEP + n.split(Regex("\\s+")).first()
    }

    /**
     * Sufixo de equipamento para relatórios do Estúdio e telas de gravação: " · aparelho Samsung S25 · interface
     * Joyo Momix · mesa Behringer XR12" (só o que é conhecido/cadastrado).
     */
    fun equipmentSuffix(setup: GearSetup, model: String?, usbProduct: String? = null, usbConnected: Boolean = false): String =
        buildString {
            append(" · aparelho ").append(deviceName(setup, model))
            if (usbConnected || setup.usbInterfaceNickname.isNotBlank()) append(" · interface ").append(usbName(setup, usbProduct, model))
            setup.mainOutput.trim().takeIf { it.isNotEmpty() }?.let { append(" · mesa ").append(it) }
        }

    /** Modelo do aparelho (Build.MODEL), gravado pela UI no início; null nos testes da JVM. */
    @Volatile var model: String? = null

    /** Interface USB conectada agora (nome bruto do Android) — atualizado pelo cabeçalho. */
    @Volatile var usbProduct: String? = null
    @Volatile var usbConnected: Boolean = false

    /** Sufixo do relatório do Estúdio com o equipamento cadastrado (vazio quando nada é conhecido). */
    fun reportEquipment(): String {
        val m = model
        val s = GearLabels.setup
        if (m == null && s.deviceNickname.isBlank()) return ""
        return equipmentSuffix(s, m, usbProduct, usbConnected)
    }

    /** V7.5: a telemetria (RAM/CPU/°C) mora na pílula do cabeçalho; a faixa antiga do HUD fica recolhida. */
    @Volatile var headerTelemetry: Boolean = true

    // ---------- roteamento vivo (o cabeçalho mostra e altera o mesmo estado do Palco) ----------

    /** Roteamento atual do VS e do Click (publicado pelo Palco; o cabeçalho só lê e chama as ações). */
    /** Tela automática do Palco (CLICK ou VS tocando) e o que o cabeçalho pede ("Tela ON" manual, gravação, Estúdio). */
    val autoScreen = mutableStateOf(false)

    /** V7.5 (auditoria C11): donos da tela acesa automática ("palco", "estudio", "video"); acesa enquanto houver algum. */
    private val screenOwners = HashSet<String>()

    /** Liga [owner] (thread principal). */
    fun acquireScreen(owner: String) {
        screenOwners.add(owner)
        autoScreen.value = true
    }

    /** Solta [owner]; devolve true se ninguém mais pede a tela acesa (pode limpar a flag, se o músico não pediu). */
    fun releaseScreen(owner: String): Boolean {
        screenOwners.remove(owner)
        val empty = screenOwners.isEmpty()
        autoScreen.value = !empty
        return empty
    }

    /** Encerramento real da Activity: solta os lambdas que prendiam a tela antiga. */
    fun clearCallbacks() {
        studioExpand = null
        onVsRoute = {}
        onClickRoute = {}
    }

    /** Aba que pediu o topo global escondido (Gravar / Vídeo); null = topo normal. */
    val focusTab = mutableStateOf<String?>(null)

    /** "Barras completas" do Estúdio (o StageReaperApp entrega pelo StageFocusBar; o ⋮ do Estúdio chama). */
    @Volatile var studioExpand: (() -> Unit)? = null
    @Volatile var userKeepScreen: Boolean = false

    val vsRoute = mutableIntStateOf(NativeAudioBridge.ROUTE_LR)
    val clickRoute = mutableIntStateOf(NativeAudioBridge.ROUTE_LR)

    @Volatile var onVsRoute: (Int) -> Unit = {}
    @Volatile var onClickRoute: (Int) -> Unit = {}

    /** Chamado pelo Palco a cada composição: estado + ações do StageReaperApp (as mesmas do Mixer). */
    fun publishRouting(vs: Int, click: Int, setVs: (Int) -> Unit, setClick: (Int) -> Unit) {
        if (vsRoute.intValue != vs) vsRoute.intValue = vs
        if (clickRoute.intValue != click) clickRoute.intValue = click
        onVsRoute = setVs
        onClickRoute = setClick
    }
}
