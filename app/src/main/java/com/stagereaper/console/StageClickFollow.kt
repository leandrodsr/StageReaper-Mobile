package com.stagereaper.console

/**
 * v7.8e — regra única do "Click para junto com o VS" (pura, testada na JVM). Vive no [StageTransportLoop], que lê o motor com
 * a tela acesa ou apagada, então vale para qualquer VS (vinculado ou avulso) e qualquer jeito de parar: pausa na tela, no
 * bloqueio ou no Estúdio, troca ou exclusão do VS, fim natural e erro. Não olha para a música nem para o Setlist.
 *
 * Quando o VS passa de tocando a parado, o Click para junto se o Sync Link está ligado ou se os dois entraram juntos.
 * No fim natural quem para o Click é o motor, no mesmo quadro, com esta mesma resposta ([stopsWithVs], v7.8b-2).
 * Exceções: o Sync Link desligado à mão no meio da música, a contagem de uma nova partida e o modo só Click (nenhum VS tocava).
 */
internal class ClickFollow {
    private var vsWas = false
    private var clickWas = false
    private var countWas = false
    private var started = false
    private var link = false
    private var unlinked = false
    private var band: String? = null

    /** Uma leitura do motor; true = parar o Click agora. */
    fun onFrame(vsPlaying: Boolean, clickPlaying: Boolean, countingIn: Boolean, syncLink: Boolean, bandName: String?): Boolean {
        if (vsPlaying) {
            if (!vsWas) begin(clickPlaying, syncLink, bandName) else during(clickPlaying, syncLink, bandName)
        }
        val stop = vsWas && !vsPlaying && clickPlaying && !countingIn && (link || (started && !unlinked))
        vsWas = vsPlaying
        clickWas = clickPlaying && !stop
        countWas = countingIn
        return stop
    }

    /** O que o motor faz com o Click no fim natural (v7.8b-2): a mesma decisão que [onFrame] tomaria se o VS parasse agora. */
    fun stopsWithVs(syncLink: Boolean): Boolean = if (vsWas) link || (started && !unlinked) else syncLink

    private fun begin(clickPlaying: Boolean, syncLink: Boolean, bandName: String?) {
        // com o Click já tocando sozinho antes do VS, ele não "entrou junto" (a menos que fosse a contagem)
        started = clickPlaying && (!clickWas || countWas)
        link = syncLink
        unlinked = false
        band = bandName
    }

    private fun during(clickPlaying: Boolean, syncLink: Boolean, bandName: String?) {
        if (!clickPlaying) started = false
        // trocar de banda carrega o Sync Link da outra banda: não foi o músico que desligou
        if (bandName != band || syncLink == link) return
        link = syncLink
        unlinked = !syncLink
    }
}
