package com.stagereaper.console

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale

/** v7.4: perfil e chaves salvos (valem para as próximas transcrições e para a regeneração). */
object TxCalibPrefs {
    private const val PREFS = "studio_calib"
    private const val KEY = "settings"

    fun load(context: Context): TxCalibSettings = runCatching {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)?.let { TxCalibSettings.fromJson(JSONObject(it)) }
    }.getOrNull() ?: TxCalibSettings.CALIBRATED

    fun save(context: Context, s: TxCalibSettings) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, s.toJson().toString()).apply()
    }
}

/**
 * v7.4 — estado e ações do painel de calibração (fora dos @Composable pesados: o StudioPanelsKt está em 118/120).
 * Cada troca de chave regera a partitura a partir do cache bruto; trocas rápidas em sequência viram uma só (a última).
 */
internal class StudioCalibController(private val context: Context, private val scope: CoroutineScope, private val songId: String) {
    var visible by mutableStateOf(false)
    var settings by mutableStateOf(TxCalibPrefs.load(context))
        private set
    /** Perfil "Personalizado" guardado: voltar a ele restaura as chaves escolhidas à mão. */
    var custom by mutableStateOf(settings)
        private set
    var check by mutableStateOf<TxRegen.Check?>(null)
        private set
    var busy by mutableStateOf(false)
        private set
    var lastReport by mutableStateOf<List<String>>(emptyList())
        private set
    private var pending: TxCalibSettings? = null

    /** Abre o painel e valida o cache contra o VS/.beatmap atuais (fora da tela: lê o VS para o hash). */
    fun open(vsPcmPath: String?, beatMapJson: String?) {
        visible = true
        check = null
        scope.launch {
            check = withContext(Dispatchers.IO) {
                runCatching { TxRegen.check(context, songId, vsPcmPath, beatMapJson) }.getOrElse { TxRegen.Check.Missing }
            }
        }
    }

    fun close() { visible = false }

    fun pickProfile(p: TxCalibSettings.Profile, onSaved: (Result<ScoreStorage.ImportKind>) -> Unit, displayName: String) =
        commit(TxCalibSettings.of(p, custom), onSaved, displayName)

    fun toggle(change: (TxCalibSettings) -> TxCalibSettings, onSaved: (Result<ScoreStorage.ImportKind>) -> Unit, displayName: String) {
        val next = change(settings)
        custom = next
        commit(next, onSaved, displayName)
    }

    /** v7.5.1: "Refazer grade da partitura" na grade atual do VS (sem nova transcrição). */
    fun regrid(vsPcmPath: String?, beatMapJson: String?, displayName: String, fullTitle: String,
               onSaved: (Result<ScoreStorage.ImportKind>) -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            val r = runCatching {
                withContext(Dispatchers.Default) { TxRegrid.regrid(context, songId, vsPcmPath, beatMapJson, settings, displayName, fullTitle) }
            }
            r.onSuccess { res ->
                lastReport = res.lines
                onSaved(Result.success<ScoreStorage.ImportKind>(res.saved))
            }.onFailure { e -> onSaved(Result.failure(IllegalStateException(e.message ?: "Falha ao refazer a grade"))) }
            busy = false
        }
    }

    private fun commit(next: TxCalibSettings, onSaved: (Result<ScoreStorage.ImportKind>) -> Unit, displayName: String) {
        settings = next
        TxCalibPrefs.save(context, next)
        val raw = (check as? TxRegen.Check.Ok)?.raw ?: return
        if (busy) { pending = next; return }
        busy = true
        scope.launch {
            val r = runCatching { withContext(Dispatchers.Default) { TxRegen.regenerate(context, songId, raw, next, displayName) } }
            // V7.5 (auditoria C13): cancelamento não vira "Falha ao regerar" falso
            (r.exceptionOrNull() as? kotlinx.coroutines.CancellationException)?.let { busy = false; throw it }
            r.onSuccess { res ->
                lastReport = res.report + String.format(Locale.US, "Pós-processamento em %.0f ms (sem rede neural).", res.millis)
                // v7.4: o relatório salvo ganha o bloco do perfil novo (Ver relatório / Compartilhar)
                withContext(Dispatchers.IO) { TxReportFile.updatePost(context, songId, next.profile.label, lastReport) }
                onSaved(Result.success<ScoreStorage.ImportKind>(res.saved))
            }.onFailure { e -> onSaved(Result.failure(IllegalStateException("Falha ao regerar a partitura: ${e.message ?: e.javaClass.simpleName}"))) }
            busy = false
            val again = pending
            pending = null
            if (again != null && again != next) commit(again, onSaved, displayName)
        }
    }
}
