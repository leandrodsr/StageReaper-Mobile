package com.stagereaper.console

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/** v7.8d-1 — incluir várias músicas sem reabrir a janela. */
internal object SetlistBatch {
    /** "Salvar e nova": o próximo salvamento reabre o editor em branco. */
    var another = false

    fun addedText(title: String, count: Int): String =
        "“${title.ifBlank { "Sem título" }}” no Setlist" + if (count > 1) " ($count adicionadas)" else ". Pode adicionar outra."

    fun badge(added: Boolean, synced: Boolean): String = if (added) "✓ Adicionada" else if (synced) "+ Karaokê" else "+ Letra"

    /** Editor depois de salvar: em branco quando pediram outra; senão fecha. */
    fun nextEditor(creating: Boolean): SetlistSong? {
        val more = another && creating
        another = false
        return if (more) SetlistSong(title = "") else null
    }

    /** Incluir não tira a música aberta do Palco: só vira a ativa quando não havia nenhuma. */
    fun activeAfterAdd(activeId: String?, newId: String): String = activeId ?: newId
}

/** Nota curta e o atalho para os ajustes da música, dentro do editor. */
@Composable
internal fun SongEditorExtras(song: SetlistSong, isNew: Boolean, note: String, onDismiss: () -> Unit, onNote: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        StageTextField(value = note, onValueChange = { onNote(it.take(SetlistPlan.NOTE_MAX)) }, label = "Nota curta (aparece no Setlist)",
            placeholder = "Ex: capo 2, entra no refrão")
        if (!isNew) TactileButton("Ordem, cor e contagem desta música", onClick = { onDismiss(); StageSheets.songId = song.id },
            height = 44.dp, fontSize = 12)
    }
}
