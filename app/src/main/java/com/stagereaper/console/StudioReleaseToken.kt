package com.stagereaper.console

import android.content.Context

/**
 * v6.2 — Token usado para baixar assets dos Releases (modelos, SoundFonts) e para o atualizador.
 *
 * Prioridade: o Token digitado manualmente em Perfil → Atualizações (campo, edição e backup .json inalterados);
 * se o campo estiver vazio, o Token de leitura embutido no build (`BuildConfig.GITHUB_RELEASE_TOKEN`, vindo do
 * segredo RELEASE_READ_TOKEN do repositório). Builds locais sem o segredo ficam com o embutido vazio.
 */
object StudioReleaseToken {
    /** Regra pura (coberta por teste JVM): manual (aparado) vence; vazio → embutido (aparado). */
    fun resolve(manual: String?, embedded: String?): String =
        manual?.trim().orEmpty().ifEmpty { embedded?.trim().orEmpty() }

    fun effective(context: Context): String =
        resolve(StageAutoUpdater.loadGithubToken(context), BuildConfig.GITHUB_RELEASE_TOKEN)

    /** De onde veio o Token efetivo (para mensagens de erro). */
    fun source(context: Context): String = when {
        StageAutoUpdater.loadGithubToken(context).isNotBlank() -> "manual"
        BuildConfig.GITHUB_RELEASE_TOKEN.isNotBlank() -> "embutido"
        else -> "nenhum"
    }
}
