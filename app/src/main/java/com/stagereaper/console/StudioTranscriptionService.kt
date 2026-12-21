package com.stagereaper.console

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** v7.3: segura a CPU acordada só enquanto um trabalho pesado roda (testável na JVM com uma implementação falsa). */
internal interface WakeHolder {
    fun acquire()
    fun release()
}

/** PARTIAL_WAKE_LOCK do Android (tela pode apagar; a CPU segue). Teto de 3 h por segurança. */
internal class PowerWakeHolder(context: Context) : WakeHolder {
    private val lock: PowerManager.WakeLock? = (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)
        ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "StageReaper::HeavyJob")?.apply { setReferenceCounted(false) }

    override fun acquire() {
        runCatching { lock?.acquire(3 * 60 * 60 * 1000L) }
    }

    override fun release() {
        runCatching { lock?.takeIf { it.isHeld }?.release() }
    }
}

/**
 * v7.3 — fila ÚNICA de trabalho pesado (transcrição OU geração de stems, nunca os dois: RAM e calor).
 * O wake lock é pego no começo e devolvido no `finally` — concluído, falhou ou cancelado, ele não fica preso.
 */
internal class HeavyQueue(private val scope: CoroutineScope, private val wake: () -> WakeHolder) {
    private val busy = java.util.concurrent.atomic.AtomicBoolean(false)
    @Volatile private var job: Job? = null
    val isBusy: Boolean get() = busy.get()

    /** false = já há um trabalho rodando (nada é iniciado). [onDone] recebe null (ok), CancellationException ou o erro. */
    fun launch(work: suspend () -> Unit, onDone: (Throwable?) -> Unit): Boolean {
        if (!busy.compareAndSet(false, true)) return false
        job = scope.launch {
            val w = wake()
            w.acquire()
            try {
                work()
                onDone(null)
            } catch (c: CancellationException) {
                onDone(c)
            } catch (t: Throwable) {
                onDone(t)
            } finally {
                w.release()
                busy.set(false)
            }
        }
        return true
    }

    fun cancel() {
        job?.cancel()
    }
}

/**
 * v6.5 — Transcrição em segundo plano. v7.3 — gerenciador de trabalho pesado do Estúdio em nível de processo
 * (`SupervisorJob` + `StateFlow`): transcrição E geração de stems (fila única), protegidos por um ForegroundService
 * `dataSync`, com o wake lock só durante o trabalho. Sobrevive a rotação, troca de aba/app e tela apagada; só o
 * Cancelar (na tela ou na notificação) interrompe. Os resultados vão para o disco com gravação atômica (.tmp → nome
 * final) antes de a tela saber deles. Exportações (.gp/.mid) também rodam aqui ([launchIo]) e não morrem com a tela.
 */
object TranscriptionJobs {
    enum class Kind { TRANSCRIBE, STEMS }

    data class State(
        val songId: String,
        val title: String,
        val running: Boolean = true,
        val progress: Float = 0f,
        val phase: String = "Preparando…",
        val error: String? = null,
        val report: List<String> = emptyList(),
        val finished: Boolean = false,
        /** Resultado salvo (entregue uma vez à tela da música; [resultId] identifica a entrega). */
        val saved: ScoreStorage.ImportKind.ScoreImported? = null,
        val cifra: List<String>? = null,
        val cifraSync: CifraSync? = null,
        val resultId: Long = 0L,
        val kind: Kind = Kind.TRANSCRIBE,
        /** v7.3: stems prontos (geração de stems). */
        val stems: StudioStems.Ready? = null
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = _state
    @Volatile private var wakeFactory: () -> WakeHolder = { NoWake }
    private val queue = HeavyQueue(scope) { wakeFactory() }

    private object NoWake : WakeHolder {
        override fun acquire() = Unit
        override fun release() = Unit
    }

    val isRunning: Boolean get() = queue.isBusy || _state.value?.running == true

    private fun prepare(context: Context) {
        val app = context.applicationContext
        wakeFactory = { PowerWakeHolder(app) }
    }

    /** Começa a transcrição em segundo plano; false se já houver um trabalho pesado rodando. */
    fun start(context: Context, request: StudioTranscriber.Request, label: String): Boolean {
        if (isRunning) return false
        prepare(context)
        val app = context.applicationContext
        val previous = _state.value
        _state.value = State(request.songId, request.title)
        val ok = queue.launch(work = {
            // v7.6.6: sobras de processo morto (provisórios, .part, .tmp) de qualquer música — nenhum outro trabalho roda
            withContext(Dispatchers.IO) { runCatching { StudioStems.sweepOrphans(app) } }
            val outcome = StudioTranscriber.run(app, request) { p, phase ->
                _state.value = _state.value?.copy(progress = p, phase = phase)
            }
            val saved = withContext(Dispatchers.IO) {
                ScoreStorage.saveTranscription(app, request.songId, outcome.score, label, outcome.barOffset, outcome.cifra,
                    outcome.gridJson, outcome.cifraSync).also {
                    // v7.4: relatório persistente (nome da música, data/hora, perfil) ao lado do cache bruto
                    runCatching { TxReportFile.save(app, request.songId, TxReport(request.title, request.artist,
                        System.currentTimeMillis(), request.calib.profile.label, outcome.report, emptyList())) }
                }
            }
            // v7.6.5: só agora (transcrição inteira salva) os stems da mesma separação viram stems de reprodução
            // v7.6.6: o relatório diz sempre o que aconteceu (publicados, já prontos, sem espaço, separação reaproveitada…)
            val published = publishStems(app, request)
            val stems = published?.ready
            val withVs = listOf(StudioVsGuard.reportLine(request.vsTitle, request.vsPcmPath)) + outcome.report
            val report = if (published == null) withVs else withVs + published.note
            _state.value = _state.value?.copy(running = false, finished = true, progress = 1f, phase = "Concluída",
                report = report, saved = saved, cifra = outcome.cifra, cifraSync = outcome.cifraSync,
                resultId = System.nanoTime(), stems = stems)
        }, onDone = { t ->
            // interrompida: nada da separação provisória é publicado (e o cache não guarda ~300 MB à toa)
            if (t != null) runCatching { StudioStems.dropStaging(StudioTranscriber.workDir(app, request.songId)) }
            finish(t, "Transcrição cancelada.", "Falha na transcrição")
        })
        if (!ok) { _state.value = previous; return false }
        TranscriptionService.start(app)
        return true
    }

    /** v7.3: gera os stems da música em segundo plano (mesma fila da transcrição). */
    fun startStems(context: Context, songId: String, title: String, vsPcmPath: String, pack: StudioModelStore.Pack): Boolean {
        if (isRunning) return false
        prepare(context)
        val app = context.applicationContext
        val previous = _state.value
        _state.value = State(songId, title, kind = Kind.STEMS)
        val ok = queue.launch(work = {
            withContext(Dispatchers.IO) { runCatching { StudioStems.sweepOrphans(app) } }
            val r = StudioStems.generate(app, songId, vsPcmPath, pack, StudioPanelPrefs.accel(app)) { p, phase ->
                _state.value = _state.value?.copy(progress = p, phase = phase)
            }
            StudioStems.saveMix(app, songId, StudioStems.Mix.unity(r.names.size))
            _state.value = _state.value?.copy(running = false, finished = true, progress = 1f, phase = "Stems prontos",
                stems = r, resultId = System.nanoTime())
        }, onDone = { t -> finish(t, "Geração dos stems cancelada.", "Falha ao gerar os stems") })
        if (!ok) { _state.value = previous; return false }
        TranscriptionService.start(app)
        return true
    }

    /** Só para transcrição pelo separador (as outras fontes não geram stems de reprodução). */
    private suspend fun publishStems(app: Context, request: StudioTranscriber.Request): StudioStems.Published? {
        if (request.source != StudioTranscriber.Source.NEURAL_HD && request.source != StudioTranscriber.Source.NEURAL_FAST) return null
        _state.value = _state.value?.copy(progress = 0.99f, phase = "Publicando os stems da separação…")
        return withContext(Dispatchers.IO) {
            runCatching { StudioStems.publishFromTranscription(app, request.songId, request.vsPcmPath) }
                .getOrElse { e -> StudioStems.Published(null, "Stems de reprodução não publicados: ${e.message ?: e.javaClass.simpleName}.") }
        }
    }

    private fun finish(t: Throwable?, cancelled: String, failed: String) {
        when (t) {
            null -> Unit
            is CancellationException -> _state.value = _state.value?.copy(running = false, error = cancelled)
            else -> _state.value = _state.value?.copy(running = false, error = t.message ?: failed)
        }
    }

    /** v7.3: exportação/escrita que não pode morrer com a tela (roda no escopo do processo). */
    fun launchIo(block: suspend () -> Unit): Job = scope.launch(Dispatchers.IO) { block() }

    fun cancel() {
        queue.cancel()
    }

    /** A tela já mostrou/fechou o resultado: some o estado (e a notificação, se já terminou). */
    fun clear() {
        if (!isRunning) _state.value = null
    }

    /** Texto da notificação (puro, testado na JVM). */
    fun notificationText(s: State): String = when {
        s.running -> "${(s.progress * 100).roundToInt().coerceIn(0, 100)}% · ${s.phase}"
        s.error != null -> s.error
        s.kind == Kind.STEMS -> "Stems prontos — abra o Estúdio para mixar."
        else -> "Transcrição concluída — abra o Estúdio para ver a partitura."
    }

    /** Título da notificação (puro). */
    fun notificationTitle(s: State?): String = when {
        s == null -> "Estúdio: preparando…"
        s.kind == Kind.STEMS -> if (s.running) "Separando instrumentos: ${s.title}" else "Stems: ${s.title}"
        else -> if (s.running) "Transcrevendo: ${s.title}" else "Transcrição: ${s.title}"
    }
}

class TranscriptionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Transcrição do Estúdio", NotificationManager.IMPORTANCE_LOW))
        }
        // v7.3: o wake lock é do trabalho (TranscriptionJobs/HeavyQueue), pego e devolvido em volta dele
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) TranscriptionJobs.cancel()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        // v7.3: notificações desligadas / limite do Android 14+ não derrubam o app — o trabalho segue no processo
        runCatching { ServiceCompat.startForeground(this, NOTIF_ID, build(TranscriptionJobs.state.value), type) }
        if (watcher == null) watcher = scope.launch {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            while (true) {
                val s = TranscriptionJobs.state.value
                if (s == null || !s.running) {
                    ServiceCompat.stopForeground(this@TranscriptionService, ServiceCompat.STOP_FOREGROUND_DETACH)
                    runCatching { if (s != null) nm.notify(NOTIF_ID, build(s)) else nm.cancel(NOTIF_ID) }
                    stopSelf()
                    break
                }
                runCatching { nm.notify(NOTIF_ID, build(s)) }
                delay(1000)
            }
        }
        return START_NOT_STICKY
    }
    private var watcher: Job? = null

    /** Android 15: serviço dataSync passou do limite diário — cancela de forma limpa em vez de travar. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        TranscriptionJobs.cancel()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun build(s: TranscriptionJobs.State?) = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_stagereaper)
        .setContentTitle(TranscriptionJobs.notificationTitle(s))
        .setContentText(s?.let { TranscriptionJobs.notificationText(it) } ?: "Preparando…")
        .setOnlyAlertOnce(true)
        .setOngoing(s?.running != false)
        .setContentIntent(PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        .apply {
            if (s?.running != false) {
                setProgress(1000, ((s?.progress ?: 0f) * 1000).roundToInt().coerceIn(0, 1000), s == null)
                addAction(0, "Cancelar", PendingIntent.getService(this@TranscriptionService, 1,
                    Intent(this@TranscriptionService, TranscriptionService::class.java).setAction(ACTION_CANCEL),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
            }
        }
        .build()

    companion object {
        private const val CHANNEL = "stagereaper_transcription"
        private const val NOTIF_ID = 4107
        private const val ACTION_CANCEL = "com.stagereaper.console.TRANSCRIBE_CANCEL"

        fun start(context: Context) {
            runCatching { ContextCompat.startForegroundService(context, Intent(context, TranscriptionService::class.java)) }
        }
    }
}
