package com.stagereaper.console

import alphaTab.model.Score
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * v7.4 — blindagem do alphaTab 1.6.3 em aparelhos com idioma pt-BR (vírgula decimal).
 *
 * O exportador GP7 do alphaTab escreve números com `invariantDoubleFormat` (um `DecimalFormat()` criado com o
 * idioma do aparelho; o ajuste de separador da biblioteca altera uma CÓPIA dos símbolos e não tem efeito).
 * Em pt-BR, "121.39" vira "121,39", e o leitor (Locale.ROOT) lê a vírgula como separador de milhar:
 * ♩ = 12138999938964844. Isso corrompia o andamento das transcrições e de qualquer edição com decimais
 * (tempo, posição de automação, bends). Aqui os símbolos certos são instalados antes de qualquer exportação.
 */
object StudioAlphaTabCompat {
    @Volatile
    private var patched = false

    fun ensure() {
        if (patched) return
        synchronized(this) {
            if (patched) return
            runCatching {
                alphaTab.core.invariantDoubleFormat.decimalFormatSymbols = DecimalFormatSymbols(Locale.ROOT)
                alphaTab.core.invariantDoubleFormat.isGroupingUsed = false
            }
            patched = true
        }
    }

    /**
     * Recupera andamentos já corrompidos pelo bug acima (arquivos salvos antes da correção): o valor real é o
     * mesmo número com a vírgula perdida, então divide por 10 até voltar a uma faixa musical.
     * @return true se algo foi corrigido.
     */
    fun repairTempos(score: Score): Boolean {
        var fixed = false
        fun repair(v: Double): Double {
            if (!v.isFinite() || v <= 400.0) return v
            var x = v
            while (x > 400.0) x /= 10.0
            fixed = true
            return if (x < 20.0) 120.0 else x
        }
        // v7.4 (alphaTab 1.8): Score.tempo virou leitura do 1º tempoAutomation — corrigir as automações basta
        val bars = score.masterBars
        for (i in 0 until bars.length.toInt()) {
            val autos = bars[i].tempoAutomations
            for (k in 0 until autos.length.toInt()) {
                val a = autos[k]
                a.value = repair(a.value)
            }
        }
        return fixed
    }
}
