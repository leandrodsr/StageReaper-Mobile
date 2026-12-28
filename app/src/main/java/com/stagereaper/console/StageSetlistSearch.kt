package com.stagereaper.console

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import java.util.Locale

/** v7.8a-2 — busca do Setlist: um filtro só para a lista na tela e para o ►| da tela de bloqueio. */
internal object SetlistSearch {
    /** Texto da busca enquanto o Setlist está na tela; vazio = sem busca (o ►| segue a ordem da banda). */
    @Volatile
    var query: String = ""

    /** Título ou artista contendo o texto; sem busca devolve a própria lista. */
    fun filter(songs: List<SetlistSong>, query: String): List<SetlistSong> {
        if (query.isBlank()) return songs
        val q = query.trim().lowercase(Locale.getDefault())
        return songs.filter {
            it.title.lowercase(Locale.getDefault()).contains(q) || it.artist.lowercase(Locale.getDefault()).contains(q)
        }
    }
}

/** Publica a busca da aba para o transporte; ao sair do Setlist o campo é descartado e a busca acaba junto. */
@Composable
internal fun SetlistSearchEffect(query: String) {
    DisposableEffect(query) {
        SetlistSearch.query = query
        StageTransportPoller.kick()
        onDispose {
            SetlistSearch.query = ""
            StageTransportPoller.kick()
        }
    }
}
