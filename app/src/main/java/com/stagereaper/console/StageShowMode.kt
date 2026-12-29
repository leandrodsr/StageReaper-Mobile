package com.stagereaper.console

import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.delay

/**
 * v7.8c — Modo show: enquanto ligado, as ações que apagam, zeram ou trocam coisas do repertório são recusadas com um aviso.
 * Nunca trava o que se usa tocando (Play, Click, TAP, BPM, faders, roteamento, próxima música). Liga em ✓ Show (Cockpit)
 * ou no menu do Perfil; desliga com 2 toques em até 3 s no 🔒 do topo. Fica salvo: se o app reabrir no meio do show, volta travado.
 */
internal object ShowMode {
    const val PREFS = "stagereaper_stage_ui"
    private const val KEY = "show_mode"
    const val ARM_MS = 3000L

    private var app: Context? = null
    var on by mutableStateOf(false)
        private set

    fun load(context: Context) {
        if (app != null) return
        app = context.applicationContext
        on = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)
    }

    fun set(value: Boolean) {
        on = value
        app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putBoolean(KEY, value)?.apply()
    }

    /** true = recusado (e o músico foi avisado). [action] completa "não dá para …". */
    fun blocks(action: String): Boolean {
        if (!on) return false
        app?.let { Toast.makeText(it, message(action), Toast.LENGTH_SHORT).show() }
        return true
    }

    fun message(action: String): String = "Modo show ligado: não dá para $action. Para destravar, toque 2 vezes no 🔒 do topo."

    fun chipLabel(armed: Boolean): String = if (armed) "Abrir?" else "🔒"
    fun menuLabel(on: Boolean): String = if (on) "Desligar o Modo show 🔒" else "Ligar o Modo show 🔒"

    /** Desligar: 2º toque em até 3 s (um esbarrão não destrava no palco). */
    fun unlockConfirmed(armedAt: Long, now: Long): Boolean = armedAt > 0L && now - armedAt in 0..ARM_MS
}

/** 🔒 no cabeçalho só com o modo ligado: desligado, o topo fica igual ao de antes (360 dp não têm folga para mais um chip). */
@Composable
internal fun ShowModeChip() {
    val context = LocalContext.current
    remember(context) { ShowMode.load(context); 0 }
    if (!ShowMode.on) return
    var armedAt by remember { mutableStateOf(0L) }
    LaunchedEffect(armedAt) { if (armedAt > 0L) { delay(ShowMode.ARM_MS); armedAt = 0L } }
    HeaderChip(ShowMode.chipLabel(armedAt > 0L), AccentAmber, true,
        Modifier.semantics { contentDescription = "Modo show ligado. Toque duas vezes para destravar" }) {
        val now = System.currentTimeMillis()
        if (ShowMode.unlockConfirmed(armedAt, now)) ShowMode.set(false) else armedAt = now
    }
}
