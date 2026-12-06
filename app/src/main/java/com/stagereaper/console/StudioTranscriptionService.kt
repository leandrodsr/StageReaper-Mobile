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

/**
 * v6.5 — Transcrição em segundo plano.
 *
 * O trabalho não pertence mais à tela do Estúdio: roda num escopo do processo ([TranscriptionJobs]) protegido por um
 * ForegroundService do tipo `dataSync` (Android 14/15 exigem o tipo declarado + `FOREGROUND_SERVICE_DATA_SYNC`).
 * Sair da tela, trocar de aba ou apagar a tela não cancela mais; só o botão Cancelar (na tela ou na notificação).
 * O resultado é salvo pelo próprio trabalho (ScoreStorage), então a partitura aparece mesmo se a tela foi fechada.
 */
object TranscriptionJobs {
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
        val resultId: Long = 0L
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow<State?>(null)
    val state: StateFlow<State?> = _state
    @Volatile private var job: Job? = null

    val isRunning: Boolean get() = _state.value?.running == true

    /** Começa a transcrição em segundo plano; false se já houver uma rodando. */
    fun start(context: Context, request: StudioTranscriber.Request, label: String): Boolean {
        if (isRunning) return false
        val app = context.applicationContext
        _state.value = State(request.songId, request.title)
        job = scope.launch {
            try {
                val outcome = StudioTranscriber.run(app, request) { p, phase ->
                    _state.value = _state.value?.copy(progress = p, phase = phase)
                }
                val saved = withContext(Dispatchers.IO) {
                    ScoreStorage.saveTranscription(app, request.songId, outcome.score, label, outcome.barOffset, outcome.cifra,
                        outcome.gridJson, outcome.cifraSync)
                }
                _state.value = _state.value?.copy(running = false, finished = true, progress = 1f, phase = "Concluída",
                    report = outcome.report, saved = saved, cifra = outcome.cifra, cifraSync = outcome.cifraSync,
                    resultId = System.nanoTime())
            } catch (_: CancellationException) {
                _state.value = _state.value?.copy(running = false, error = "Transcrição cancelada.")
            } catch (t: Throwable) {
                _state.value = _state.value?.copy(running = false, error = t.message ?: "Falha na transcrição")
            }
        }
        TranscriptionService.start(app)
        return true
    }

    fun cancel() {
        job?.cancel()
    }

    /** A tela já mostrou/fechou o resultado: some o estado (e a notificação, se já terminou). */
    fun clear() {
        if (!isRunning) _state.value = null
    }

    /** Texto da notificação (puro, testado na JVM). */
    fun notificationText(s: State): String = when {
        s.running -> "${(s.progress * 100).roundToInt().coerceIn(0, 100)}% · ${s.phase}"
        s.error != null -> s.error
        else -> "Transcrição concluída — abra o Estúdio para ver a partitura."
    }
}

class TranscriptionService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Transcrição do Estúdio", NotificationManager.IMPORTANCE_LOW))
        }
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "StageReaper::Transcription")?.apply {
            setReferenceCounted(false)
            acquire(3 * 60 * 60 * 1000L)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL) TranscriptionJobs.cancel()
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, NOTIF_ID, build(TranscriptionJobs.state.value), type)
        if (watcher == null) watcher = scope.launch {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            while (true) {
                val s = TranscriptionJobs.state.value
                if (s == null || !s.running) {
                    ServiceCompat.stopForeground(this@TranscriptionService, ServiceCompat.STOP_FOREGROUND_DETACH)
                    if (s != null) nm.notify(NOTIF_ID, build(s)) else nm.cancel(NOTIF_ID)
                    stopSelf()
                    break
                }
                nm.notify(NOTIF_ID, build(s))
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
        runCatching { wakeLock?.takeIf { it.isHeld }?.release() }
        super.onDestroy()
    }

    private fun build(s: TranscriptionJobs.State?) = NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(R.drawable.ic_stagereaper)
        .setContentTitle(if (s?.running != false) "Transcrevendo: ${s?.title ?: ""}" else "Transcrição: ${s.title}")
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
