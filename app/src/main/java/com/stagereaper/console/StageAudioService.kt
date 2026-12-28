package com.stagereaper.console

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.BitmapFactory
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import android.support.v4.media.session.MediaSessionCompat
import androidx.core.app.NotificationCompat
import androidx.media.app.NotificationCompat.MediaStyle

data class StageTransportSnapshot(
    val title: String = "StageReaper Pronto",
    val subtitle: String = "Motor 48 kHz • Palco ao Vivo",
    val isPlaying: Boolean = false,
    val isRecording: Boolean = false,
    val recordingElapsedSec: Int = 0,
    val inputActive: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    /** Velocidade real do VS (Etapa 3): a tela de bloqueio extrapola a posição com ela. */
    val playbackSpeed: Float = 1.0f,
    /** Count-In em andamento: seek externo é ignorado para não desalinhar a entrada do VS. */
    val isCountingIn: Boolean = false,
    /** V7.7.4: campos crus para a MediaSession limpa (StageMediaSessionHelper). */
    val songTitle: String? = null,
    val bandName: String? = null,
    val bpm: Float = 0f,
    val hasVs: Boolean = false,
    val vsPlaying: Boolean = false,
    val clickPlaying: Boolean = false,
    val nextSongId: String? = null
)

class StageAudioService : Service() {

    private var wakeLock: PowerManager.WakeLock? = null
    private val wakeKeeper = StageWakeKeeper(
        acquire = { ms -> runCatching { wakeLock?.acquire(ms) } },
        release = { runCatching { wakeLock?.takeIf { it.isHeld }?.release() } }
    )
    private var mediaSession: MediaSessionCompat? = null
    private val cachedArt by lazy {
        try {
            BitmapFactory.decodeResource(resources, R.drawable.ic_stagereaper)
        } catch (_: Exception) {
            null
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        MetronomePerf.attach(this)
        createNotificationChannel()

        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "StageReaper::StageWakeLock")?.apply {
            setReferenceCounted(false)
        }

        StageMediaSessionHelper.reset()
        mediaSession = MediaSessionCompat(this, "StageReaperSession").apply {
            setCallback(object : MediaSessionCompat.Callback() {
                // Play/Pause do fone, relógio ou tela de bloqueio são IDEMPOTENTES: um "Play" nunca pausa
                // o palco e um "Pause" nunca dispara VS/Click. Durante a gravação não mexem no transporte
                // (parar a gravação é só pelo Stop / "Parar e Salvar").
                override fun onPlay() {
                    val snap = currentSnapshot
                    if (snap.isRecording || snap.isPlaying) return
                    onSystemPlayPause?.invoke()
                    StageTransportPoller.kick()
                }

                override fun onPause() {
                    val snap = currentSnapshot
                    if (snap.isRecording || !snap.isPlaying) return
                    onSystemPlayPause?.invoke()
                    StageTransportPoller.kick()
                }

                override fun onStop() {
                    val snap = currentSnapshot
                    if (snap.isRecording) {
                        onSystemStopRecording?.invoke()
                    } else if (snap.isPlaying) {
                        onSystemPlayPause?.invoke()
                    }
                    StageTransportPoller.kick()
                }

                override fun onSeekTo(pos: Long) {
                    // Seek externo no meio da gravação ou do Count-In desalinharia VS, Click e o arquivo gravado.
                    StageMediaSessionHelper.execute(StageMediaSessionHelper.Cmd.SEEK, currentSnapshot, pos)
                }

                // V7.7.4: |◄ = restartFromStart (mesma regra da v7.7.3; nada no pré-roll), ►| = próxima música parada
                override fun onSkipToPrevious() =
                    StageMediaSessionHelper.execute(StageMediaSessionHelper.Cmd.PREV, currentSnapshot)

                override fun onSkipToNext() =
                    StageMediaSessionHelper.execute(StageMediaSessionHelper.Cmd.NEXT, currentSnapshot)

                override fun onCustomAction(action: String?, extras: android.os.Bundle?) {
                    when (action) {
                        StageMediaSessionHelper.ACTION_TOGGLE_CLICK ->
                            StageMediaSessionHelper.execute(StageMediaSessionHelper.Cmd.TOGGLE_CLICK, currentSnapshot)
                        StageMediaSessionHelper.ACTION_STOP_ALL ->
                            StageMediaSessionHelper.execute(StageMediaSessionHelper.Cmd.STOP, currentSnapshot)
                    }
                }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        refreshForegroundNotification()

        when (intent?.action) {
            ACTION_TOGGLE_PLAY -> {
                onSystemPlayPause?.invoke()
                StageTransportPoller.kick()
            }
            ACTION_STOP_RECORDING -> {
                onSystemStopRecording?.invoke()
                StageTransportPoller.kick()
            }
            ACTION_PREV -> StageMediaSessionHelper.execute(StageMediaSessionHelper.Cmd.PREV, currentSnapshot)
            ACTION_NEXT -> StageMediaSessionHelper.execute(StageMediaSessionHelper.Cmd.NEXT, currentSnapshot)
            ACTION_EXIT_APP -> {
                StageTransportPoller.stop()
                onSystemExitApp?.invoke()
                stopSelf()
                return START_NOT_STICKY
            }
        }

        return START_STICKY
    }

    fun refreshForegroundNotification() {
        val snap = currentSnapshot
        updateMediaSession(snap)
        val notification = buildNotification(snap)

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val needsMic = snap.inputActive || snap.isRecording
                val serviceType = if (needsMic) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK or
                            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                } else {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                }
                startForeground(NOTIFICATION_ID, notification, serviceType)
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Exception) {
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun updateMediaSession(snap: StageTransportSnapshot) {
        val session = mediaSession ?: return
        // V7.7.4: metadados limpos + botões pelo PlaybackState, publicados só quando mudam (StageMediaSessionHelper)
        StageMediaSessionHelper.publish(session, snap, cachedArt)
    }

    override fun onDestroy() {
        instance = null
        if (NativeAudioBridge.isLoaded) {
            if (NativeAudioBridge.isRecording()) {
                NativeAudioBridge.stopRecording()
            }
            NativeAudioBridge.setMetronomePlaying(false)
            NativeAudioBridge.setVsPlaying(false)
        }
        try {
            mediaSession?.isActive = false
            mediaSession?.release()
            mediaSession = null
        } catch (_: Exception) {
        }
        wakeKeeper.update(active = false, nowMs = SystemClock.elapsedRealtime())
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "StageReaper Áudio ao Vivo",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Player de palco, metrônomo, VS e gravação na tela de bloqueio"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(snap: StageTransportSnapshot): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            10,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val playPausePending = PendingIntent.getService(
            this,
            11,
            Intent(this, StageAudioService::class.java).apply { action = ACTION_TOGGLE_PLAY },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopRecPending = PendingIntent.getService(
            this,
            12,
            Intent(this, StageAudioService::class.java).apply { action = ACTION_STOP_RECORDING },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val exitPending = PendingIntent.getService(
            this,
            13,
            Intent(this, StageAudioService::class.java).apply { action = ACTION_EXIT_APP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevPending = PendingIntent.getService(
            this, 14, Intent(this, StageAudioService::class.java).apply { action = ACTION_PREV },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val nextPending = PendingIntent.getService(
            this, 15, Intent(this, StageAudioService::class.java).apply { action = ACTION_NEXT },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // V7.7.4: título só com a música, "170 BPM • Pronto" no texto e ícone pequeno monocromático (o colorido sumia)
        val builder = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(StageMediaSessionHelper.title(snap))
            .setContentText(StageMediaSessionHelper.artist(snap))
            .setSubText("StageReaper")
            .setSmallIcon(R.drawable.ic_stat_stagereaper)
            .setContentIntent(openPending)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)

        // Android ≤ 12 usa estas ações; no 13+ / One UI o card vem do PlaybackState (|◄ ▶ ►| + Click / Parar)
        builder.addAction(R.drawable.ic_media_prev, "Início", prevPending)
        if (snap.isRecording) {
            builder.addAction(
                android.R.drawable.ic_media_pause,
                "Parar e Salvar",
                stopRecPending
            )
        } else {
            val playIcon = if (snap.isPlaying) {
                android.R.drawable.ic_media_pause
            } else {
                android.R.drawable.ic_media_play
            }
            val playLabel = if (snap.isPlaying) "Pausar" else "Tocar"
            builder.addAction(playIcon, playLabel, playPausePending)
        }
        builder.addAction(R.drawable.ic_media_next, "Próxima", nextPending)

        builder.addAction(
            android.R.drawable.ic_menu_close_clear_cancel,
            "Sair",
            exitPending
        )

        mediaSession?.sessionToken?.let { token ->
            builder.setStyle(
                MediaStyle()
                    .setMediaSession(token)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        }

        return builder.build()
    }

    companion object {
        private const val CHANNEL_ID = "stagereaper_stage_channel"
        private const val NOTIFICATION_ID = 2026

        const val ACTION_TOGGLE_PLAY = "com.stagereaper.console.ACTION_TOGGLE_PLAY"
        const val ACTION_STOP_RECORDING = "com.stagereaper.console.ACTION_STOP_RECORDING"
        const val ACTION_EXIT_APP = "com.stagereaper.console.ACTION_EXIT_APP"
        const val ACTION_PREV = "com.stagereaper.console.ACTION_PREV"
        const val ACTION_NEXT = "com.stagereaper.console.ACTION_NEXT"

        @Volatile
        private var instance: StageAudioService? = null

        @Volatile
        var currentSnapshot: StageTransportSnapshot = StageTransportSnapshot()
            private set

        var onSystemPlayPause: (() -> Unit)? = null
        var onSystemStopRecording: (() -> Unit)? = null
        var onSystemSeekTo: ((Long) -> Unit)? = null
        var onSystemExitApp: (() -> Unit)? = null
        /** V7.7.4: parar VS + Click (sem mexer na gravação) e escolher uma música (►| carrega parada). */
        var onSystemStopAll: (() -> Unit)? = null
        var onSystemSelectSong: ((String) -> Unit)? = null
        /** v7.8a-2: CLICK da tela de bloqueio, pela mesma regra do botão da tela (ClickToggle). */
        var onSystemToggleClick: (() -> Unit)? = null

        fun updateSnapshot(context: Context, snapshot: StageTransportSnapshot) {
            currentSnapshot = snapshot
            val activeService = instance
            if (activeService != null) {
                activeService.refreshForegroundNotification()
            } else {
                try {
                    val appCtx = context.applicationContext
                    val intent = Intent(appCtx, StageAudioService::class.java)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        appCtx.startForegroundService(intent)
                    } else {
                        appCtx.startService(intent)
                    }
                } catch (_: Exception) {
                }
            }
        }

        /** v7.8a-2: a cada passo do transporte (sempre na thread principal), com ou sem algo tocando/gravando. */
        fun keepAwake(active: Boolean) {
            instance?.wakeKeeper?.update(active, SystemClock.elapsedRealtime())
        }

        fun shutdownService(context: Context) {
            try {
                val appCtx = context.applicationContext
                appCtx.stopService(Intent(appCtx, StageAudioService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}
