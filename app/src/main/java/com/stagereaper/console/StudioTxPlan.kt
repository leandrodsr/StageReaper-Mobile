package com.stagereaper.console

import com.stagereaper.console.StudioTranscriber.Part
import com.stagereaper.console.StudioTranscriber.Source

/**
 * v7.1 (Frente 1) — trava estrita de motores da transcrição.
 *
 * Regra: só roda o que está no "Motor por pista". O plano é montado UMA vez, antes de qualquer áudio ser lido, a
 * partir das pistas ligadas, dos motores escolhidos e dos pacotes instalados. O [StudioTranscriber] consulta o plano
 * antes de cada motor ([allows]) e registra o que de fato rodou ([Ledger]); um motor fora do plano lança
 * [IllegalStateException] em vez de rodar escondido.
 *
 * Fallback só existe onde o plano o declara ([Role.FALLBACK]) e só é usado depois do fato (o motor escolhido devolveu
 * 0 notas, falhou ou não coube na memória). Todo fallback usado vai para o topo do relatório (âmbar).
 *
 * Kotlin puro (sem Context/JNI): coberto por `TxPlanTest` no CI.
 */
class TxPlan private constructor(
    val source: Source,
    /** Pistas ligadas em "Gerar" (a Cifra inclusive). */
    val parts: Set<Part>,
    /** Motor efetivo de cada pista ligada (já resolvido para algo disponível). */
    val engines: Map<Part, TxEngine>,
    val steps: List<Step>,
    /** Pistas cujo motor pedido não estava disponível e foi trocado na montagem do plano (motivo legível). */
    val substitutions: List<String>
) {
    enum class Kind(val label: String) {
        DEMUCS("Separador HTDemucs"),
        GRID_ONSETS("Grade: ataques por energia (comparação .beatmap × Beat This!)"),
        BEAT_THIS("Grade neural Beat This!"),
        MUSCRIPTOR("MuScriptor"),
        MUSCRIPTOR_SOLO("MuScriptor — re-scan só nos compassos de solo (Guitarra + Outros)"),
        PESTO("PESTO"),
        ADTOF("ADTOF"),
        ENERGY_DRUMS("Bateria por energia (embutido)"),
        TRANSKUN("Transkun V2"),
        HPSS("HPSS (parte harmônica)"),
        BASIC_PITCH("Basic Pitch"),
        CHORDS_FROM_NOTES("Cifra pelas notas transcritas")
    }

    enum class Role { PRIMARY, FALLBACK, SUPPORT }

    /** [part] nulo = passo da música inteira (separador, grade). */
    data class Step(val kind: Kind, val part: Part?, val role: Role)

    fun allows(kind: Kind, part: Part?): Boolean = steps.any { it.kind == kind && it.part == part }

    fun roleOf(kind: Kind, part: Part?): Role? = steps.firstOrNull { it.kind == kind && it.part == part }?.role

    /** Lança se o passo não estiver no plano — é a trava: nunca roda motor não atribuído. */
    fun require(kind: Kind, part: Part?) {
        check(allows(kind, part)) { "Motor fora do plano: ${kind.label}${part?.let { " (${it.label})" } ?: ""}" }
    }

    fun engine(part: Part): TxEngine? = engines[part]

    /** Pistas que o MuScriptor transcreve como motor principal (uma passada no VS completo). */
    val muParts: Set<Part> get() = steps.filter { it.kind == Kind.MUSCRIPTOR && it.role == Role.PRIMARY }.mapNotNull { it.part }.toSet()

    /**
     * Quais pistas vão para o Basic Pitch depois que os motores principais rodaram.
     * [muDone]: pistas resolvidas pelo MuScriptor; [voiceDone]: Voz resolvida pelo PESTO; [keysDone]: Teclado pelo Transkun.
     * Uma pista entra se o Basic Pitch for o motor dela (principal) ou se ele for o fallback declarado e o principal falhou.
     */
    fun basicPitchParts(trackParts: Collection<Part>, muDone: Set<Part>, voiceDone: Boolean, keysDone: Boolean): Set<Part> =
        trackParts.filter { p ->
            p != Part.DRUMS && p != Part.CHORDS && p !in muDone &&
                !(p == Part.VOCALS && voiceDone) && !(p == Part.KEYS && keysDone) && allows(Kind.BASIC_PITCH, p)
        }.toSet()

    /** HPSS só antes do Basic Pitch, só em Guitarra/Teclado de stem isolado e só se o Basic Pitch rodar nessa pista. */
    fun hpssParts(bpParts: Set<Part>, isolated: (Part) -> Boolean): Set<Part> =
        bpParts.filter { it == Part.KEYS && isolated(it) && allows(Kind.HPSS, it) }.toSet()

    /** Lados (L−R) da fonte VS completo entram no Basic Pitch só se a Guitarra for transcrita por ele. */
    fun guitarSideForBp(bpParts: Set<Part>): Boolean = source == Source.MIX && Part.GUITAR in bpParts

    /** Cifra pelo Basic Pitch (piano-roll dos stems) — só se escolhido no seletor. */
    val chordsByBasicPitch: Boolean get() = Part.CHORDS in parts && engines[Part.CHORDS] == TxEngine.BASIC_PITCH
    val chordsByNotes: Boolean get() = Part.CHORDS in parts && engines[Part.CHORDS] == TxEngine.NOTES

    /** PESTO como principal da Voz, ou como fallback depois do MuScriptor (só se ele devolver 0 notas de voz). */
    fun pestoRole(): Role? = roleOf(Kind.PESTO, Part.VOCALS)

    /** Registro do que de fato rodou, na ordem, com tempo — vira o bloco "Motores executados" do relatório. */
    class Ledger(private val plan: TxPlan) {
        /** [engine]: nome do motor que de fato rodou no passo (v7.6.6: RMVPE Pro no passo de voz neural, não "PESTO"). */
        class Entry(val step: Step, val detail: String, val engine: String? = null)
        private val list = ArrayList<Entry>()
        val entries: List<Entry> get() = list
        val fallbacks = ArrayList<String>()

        /** Confere o plano e registra. Lança se o passo não foi planejado. */
        fun ran(kind: Kind, part: Part?, detail: String = "", engine: String? = null) {
            plan.require(kind, part)
            val step = plan.steps.first { it.kind == kind && it.part == part }
            list.add(Entry(step, detail, engine))
        }

        /**
         * V7.5: troca o detalhe de um passo já registrado — a Cifra por notas registra a contagem ANTES dos filtros (é a
         * passada da transcrição); depois do pós-processamento vale a lista final (A Vila: 8827 → 8266).
         */
        fun retag(kind: Kind, part: Part?, detail: String) {
            val i = list.indexOfLast { it.step.kind == kind && it.step.part == part }
            if (i >= 0) list[i] = Entry(list[i].step, detail, list[i].engine)
        }

        /** Fallback usado (sempre um passo já declarado como FALLBACK no plano). */
        fun fellBack(part: Part, chosen: TxEngine, used: String, why: String) {
            fallbacks.add("${part.label}: $why → $used (fallback de ${chosen.label})")
        }

        fun reportBlock(): List<String> {
            if (list.isEmpty()) return listOf("Motores executados: nenhum.")
            val out = ArrayList<String>()
            out.add("Motores executados (${list.size}):")
            for (e in list) {
                val who = e.step.part?.label ?: "música inteira"
                val tag = when (e.step.role) { Role.FALLBACK -> " [fallback]"; Role.SUPPORT -> " [apoio]"; Role.PRIMARY -> "" }
                out.add("  · ${e.engine ?: e.step.kind.label} — $who$tag${if (e.detail.isNotEmpty()) " · ${e.detail}" else ""}")
            }
            return out
        }
    }

    fun ledger() = Ledger(this)

    companion object {
        /** Motores que cada pista pode usar (mesma lista do seletor). */
        fun options(part: Part): List<TxEngine> = StudioEngines.options(part)

        /** Motor sem download para cada pista (usado quando o pedido não traz motor ou o pacote sumiu). */
        fun builtIn(part: Part): TxEngine = when (part) {
            Part.DRUMS -> TxEngine.ENERGY
            Part.CHORDS -> TxEngine.NOTES
            else -> TxEngine.BASIC_PITCH
        }

        /**
         * Monta o plano.
         * [available]: o motor está baixado/liberado neste aparelho (TxEngine.available no app).
         * [pestoInstalled]/[adtofInstalled]: pacotes para os fallbacks declarados.
         * [neuralGrid]/[beatThisInstalled]/[hasVs]: grade neural.
         */
        fun build(
            source: Source,
            parts: Set<Part>,
            requested: Map<Part, TxEngine>,
            available: (TxEngine) -> Boolean,
            hasVs: Boolean,
            neuralGrid: Boolean,
            beatThisInstalled: Boolean,
            pestoInstalled: Boolean = available(TxEngine.PESTO),
            /** v7.1 (6b): o usuário marcou compassos de solo para o re-scan cirúrgico. */
            soloRescan: Boolean = false
        ): TxPlan {
            val engines = LinkedHashMap<Part, TxEngine>()
            val subs = ArrayList<String>()
            for (p in Part.entries) {
                if (p !in parts) continue
                val want = requested[p]?.takeIf { it in options(p) } ?: builtIn(p)
                // MuScriptor sem VS (fonte só de stems sem VS) não tem o que ouvir
                val usable = available(want) && !(want == TxEngine.MUSCRIPTOR && !hasVs)
                val eng = if (usable) want else builtIn(p).also {
                    subs.add("${p.label}: ${want.label} indisponível (${if (want == TxEngine.MUSCRIPTOR && !hasVs) "sem VS" else "pacote não baixado"}) → ${it.label}")
                }
                engines[p] = eng
            }
            val steps = ArrayList<Step>()
            if (source == Source.NEURAL_FAST || source == Source.NEURAL_HD) steps.add(Step(Kind.DEMUCS, null, Role.SUPPORT))
            if (neuralGrid && beatThisInstalled && hasVs) {
                steps.add(Step(Kind.BEAT_THIS, null, Role.SUPPORT))
                steps.add(Step(Kind.GRID_ONSETS, null, Role.SUPPORT))
            }
            fun bp(p: Part, role: Role) {
                steps.add(Step(Kind.BASIC_PITCH, p, role))
                // V7.5 (S25 G4): HPSS só no Teclado — na guitarra a parte harmônica tirava 57–59% dos ataques (medido no
                // VS de A Vila e When The Lights Are Down com o hpssHarmonic do app) e o Basic Pitch perdia a palhetada
                if (p == Part.KEYS) steps.add(Step(Kind.HPSS, p, role))
            }
            for ((p, e) in engines) {
                when (p) {
                    Part.CHORDS -> when (e) {
                        TxEngine.BASIC_PITCH -> steps.add(Step(Kind.BASIC_PITCH, Part.CHORDS, Role.PRIMARY))
                        else -> steps.add(Step(Kind.CHORDS_FROM_NOTES, Part.CHORDS, Role.PRIMARY))
                    }
                    Part.DRUMS -> when (e) {
                        TxEngine.ADTOF -> {
                            steps.add(Step(Kind.ADTOF, p, Role.PRIMARY))
                            steps.add(Step(Kind.ENERGY_DRUMS, p, Role.FALLBACK))
                        }
                        TxEngine.MUSCRIPTOR -> {
                            steps.add(Step(Kind.MUSCRIPTOR, p, Role.PRIMARY))
                            steps.add(Step(Kind.ENERGY_DRUMS, p, Role.FALLBACK))
                        }
                        else -> steps.add(Step(Kind.ENERGY_DRUMS, p, Role.PRIMARY))
                    }
                    Part.VOCALS -> when (e) {
                        TxEngine.MUSCRIPTOR -> {
                            steps.add(Step(Kind.MUSCRIPTOR, p, Role.PRIMARY))
                            // v6.5: voz volta ao PESTO quando o MuScriptor não ouve voz — agora DEPOIS dele, não antes
                            // (o PESTO só lê stem isolado; sem ele — VS completo, pacote ausente ou 0 notas — Basic Pitch)
                            if (pestoInstalled) steps.add(Step(Kind.PESTO, p, Role.FALLBACK))
                            bp(p, Role.FALLBACK)
                        }
                        TxEngine.PESTO -> {
                            steps.add(Step(Kind.PESTO, p, Role.PRIMARY))
                            bp(p, Role.FALLBACK)
                        }
                        else -> bp(p, Role.PRIMARY)
                    }
                    Part.KEYS -> when (e) {
                        TxEngine.MUSCRIPTOR -> {
                            steps.add(Step(Kind.MUSCRIPTOR, p, Role.PRIMARY))
                            bp(p, Role.FALLBACK) // v6.3: teclado vazio no MuScriptor = synth rotulado como guitarra
                        }
                        TxEngine.TRANSKUN -> {
                            steps.add(Step(Kind.TRANSKUN, p, Role.PRIMARY))
                            bp(p, Role.FALLBACK)
                        }
                        else -> bp(p, Role.PRIMARY)
                    }
                    Part.GUITAR, Part.BASS -> when (e) {
                        // Fallback só se o MuScriptor não rodou (pacote/RAM): pista vazia = instrumento ausente (v6.5)
                        TxEngine.MUSCRIPTOR -> { steps.add(Step(Kind.MUSCRIPTOR, p, Role.PRIMARY)); bp(p, Role.FALLBACK) }
                        else -> bp(p, Role.PRIMARY)
                    }
                    Part.OTHER -> bp(p, Role.PRIMARY)
                }
            }
            if (soloRescan) {
                if (engines[Part.GUITAR] == TxEngine.MUSCRIPTOR && source == Source.NEURAL_HD)
                    steps.add(Step(Kind.MUSCRIPTOR_SOLO, Part.GUITAR, Role.PRIMARY))
                else subs.add("Re-scan de solo ignorado: precisa de Guitarra = MuScriptor e fonte IA Estúdio HD (stems Guitarra + Outros).")
            }
            return TxPlan(source, parts, engines, steps, subs)
        }
    }
}
