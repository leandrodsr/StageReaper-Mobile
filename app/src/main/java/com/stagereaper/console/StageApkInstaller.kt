package com.stagereaper.console

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.io.FileInputStream
import java.security.MessageDigest

/**
 * v7.1 (Frente 2) — decisão de instalação, sem Android: o APK baixado só segue para o instalador se for o MESMO app
 * (pacote), MAIS NOVO (versionCode), assinado com a MESMA chave do app instalado e, quando o Release publica o
 * `.sha256`, com o mesmo SHA-256. Kotlin puro (coberto por `ApkCheckTest`).
 */
object ApkCheck {
    class Facts(val packageName: String?, val versionCode: Long, val certSha256: Set<String>)

    sealed class Verdict {
        object Ok : Verdict()
        class Refused(val reason: String) : Verdict()
    }

    fun decide(apk: Facts?, installed: Facts, fileSha256: String, expectedSha256: String?): Verdict {
        if (expectedSha256 != null && !expectedSha256.equals(fileSha256, ignoreCase = true))
            return Verdict.Refused("Arquivo baixado corrompido ou trocado (SHA-256 não confere com o Release). Baixe de novo.")
        if (apk == null || apk.packageName == null)
            return Verdict.Refused("O arquivo baixado não é um APK válido (corrompido ou incompleto). Baixe de novo.")
        if (apk.packageName != installed.packageName)
            return Verdict.Refused("O APK é de outro app (${apk.packageName}).")
        if (apk.versionCode <= installed.versionCode)
            return Verdict.Refused("O APK não é mais novo que o instalado (versionCode ${apk.versionCode} ≤ ${installed.versionCode}).")
        if (apk.certSha256.isEmpty() || installed.certSha256.isEmpty())
            return Verdict.Refused("Não foi possível ler a assinatura do APK.")
        if (apk.certSha256 != installed.certSha256)
            return Verdict.Refused("Assinatura diferente da instalada: o Android recusaria (\"App não instalado\"). " +
                "Faça Backup .ZIP no Perfil, desinstale e instale este APK manualmente (só desta vez).")
        return Verdict.Ok
    }

    /** Linha do arquivo `app-debug.apk.sha256` (formato do `sha256sum`: "<hex>  <nome>"). */
    fun parseSha256File(text: String): String? =
        text.trim().split(Regex("\\s+")).firstOrNull()?.lowercase()?.takeIf { it.matches(Regex("[0-9a-f]{64}")) }

    fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

/**
 * v7.1.9 (A5) — para o motor antes do instalador e, se a instalação não acontecer (cancelada, erro), devolve
 * EXATAMENTE o estado de antes: saída e entrada como estavam (na v7.1 só a saída voltava e o IN ficava apagado).
 * VS e Click não voltam a tocar sozinhos. Kotlin puro sobre [Control] (testado em `AudioQuiescerTest`).
 */
class AudioQuiescer(private val control: Control) {
    interface Control {
        val loaded: Boolean
        fun outputActive(): Boolean
        fun inputActive(): Boolean
        fun stopPlayback()
        fun stopEngine()
        fun startEngine(enableInput: Boolean, enableOutput: Boolean): Boolean
    }

    class Snapshot(val output: Boolean, val input: Boolean)

    @Volatile var saved: Snapshot? = null
        private set

    fun quiesce() {
        if (!control.loaded) return
        if (saved == null) saved = Snapshot(runCatching { control.outputActive() }.getOrDefault(true),
            runCatching { control.inputActive() }.getOrDefault(false))
        runCatching { control.stopPlayback() }
        runCatching { control.stopEngine() }
    }

    /** Devolve o estado salvo (uma vez). false = nada a devolver ou o motor não reabriu. */
    fun resume(): Boolean {
        val s = saved ?: return false
        saved = null
        if (!control.loaded || (!s.output && !s.input)) return false
        return runCatching { control.startEngine(enableInput = s.input, enableOutput = s.output) }.getOrDefault(false)
    }
}

/** Ordem de parada antes de o Android substituir o app (pura, testada na JVM). */
internal object InstallSequence {
    fun quiesce(pausePoller: () -> Unit, stopAudio: () -> Unit, shutdownService: () -> Unit) {
        pausePoller()
        stopAudio()
        runCatching { shutdownService() }
    }
}

/**
 * v7.1 (Frente 2) — instalação por `PackageInstaller.Session` (o `ACTION_INSTALL_PACKAGE` é obsoleto desde a API 29).
 * Antes do commit: confere o APK ([ApkCheck]), recusa durante gravação/transcrição e fecha o motor Oboe com segurança.
 */
object StageApkInstaller {
    const val ACTION_STATUS = "com.stagereaper.console.INSTALL_STATUS"

    private val _status = MutableStateFlow<String?>(null)
    /** Última mensagem do instalador (erro ou "aguardando confirmação"); o Perfil mostra num aviso. */
    val status: StateFlow<String?> = _status

    internal fun post(message: String?) { _status.value = message }

    private fun certDigests(info: PackageInfo?): Set<String> {
        val si = info?.signingInfo ?: return emptySet()
        val sigs = if (si.hasMultipleSigners()) si.apkContentsSigners else si.signingCertificateHistory
        return sigs.orEmpty().map { ApkCheck.sha256(it.toByteArray()) }.toSet()
    }

    private fun installedInfo(context: Context): PackageInfo? = runCatching {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= 33)
            pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
        else @Suppress("DEPRECATION") pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
    }.getOrNull()

    private fun archiveInfo(context: Context, apk: File): PackageInfo? = runCatching {
        val pm = context.packageManager
        if (Build.VERSION.SDK_INT >= 33)
            pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()))
        else @Suppress("DEPRECATION") pm.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNING_CERTIFICATES)
    }.getOrNull()

    fun installedFacts(context: Context): ApkCheck.Facts {
        val info = installedInfo(context)
        return ApkCheck.Facts(context.packageName, info?.longVersionCode ?: 0L, certDigests(info))
    }

    fun verify(context: Context, apk: File, expectedSha256: String?): ApkCheck.Verdict {
        if (!apk.isFile || apk.length() < 1024) return ApkCheck.Verdict.Refused("Arquivo baixado vazio ou incompleto.")
        val fileSha = runCatching { ApkCheck.sha256(apk) }.getOrElse { return ApkCheck.Verdict.Refused("Não foi possível ler o APK baixado.") }
        val info = archiveInfo(context, apk)
        val facts = info?.let { ApkCheck.Facts(it.packageName, it.longVersionCode, certDigests(it)) }
        return ApkCheck.decide(facts, installedFacts(context), fileSha, expectedSha256)
    }

    /** Motivo para NÃO instalar agora (o instalador fecha o app). */
    fun busyReason(): String? = when {
        NativeAudioBridge.isLoaded && runCatching { NativeAudioBridge.isRecording() }.getOrDefault(false) ->
            "Há uma gravação em andamento. Pare e salve antes de atualizar."
        TranscriptionJobs.isRunning -> "Há uma transcrição em andamento. Aguarde ou cancele antes de atualizar."
        else -> null
    }

    private val quiescer = AudioQuiescer(object : AudioQuiescer.Control {
        override val loaded: Boolean get() = NativeAudioBridge.isLoaded
        override fun outputActive() = NativeAudioBridge.isOutputStreamActive()
        override fun inputActive() = NativeAudioBridge.isInputStreamActive()
        override fun stopPlayback() {
            NativeAudioBridge.setMetronomePlaying(false)
            NativeAudioBridge.setVsPlaying(false)
        }
        override fun stopEngine() = NativeAudioBridge.stopEngine()
        override fun startEngine(enableInput: Boolean, enableOutput: Boolean) = NativeAudioBridge.startEngine(enableInput, enableOutput)
    })

    /** Para VS/Click e fecha os streams Oboe antes de o sistema substituir o app (sem estalo, sem stream preso). */
    private fun quiesceAudio(context: Context) = InstallSequence.quiesce(
        // v7.8a-2: primeiro o poller; com áudio tocando ou VS carregado ele religaria o serviço logo depois do shutdown
        pausePoller = StageTransportPoller::pause,
        stopAudio = { quiescer.quiesce() },
        shutdownService = { StageAudioService.shutdownService(context) }
    )

    /** A5: a instalação não aconteceu — devolve saída E entrada como estavam antes de tocar em Atualizar. */
    internal fun resumeAudio() {
        quiescer.resume()
        StageTransportPoller.resume()
    }

    /**
     * Grava o APK numa sessão e faz o commit. Retorna falha legível (nunca lança). O resultado final chega pelo
     * [InstallStatusReceiver] (confirmação do sistema, sucesso ou erro).
     */
    fun install(context: Context, apk: File, expectedSha256: String?): Result<Unit> {
        busyReason()?.let { return Result.failure(IllegalStateException(it)) }
        val verdict = verify(context, apk, expectedSha256)
        if (verdict is ApkCheck.Verdict.Refused) return Result.failure(IllegalStateException(verdict.reason))
        val installer = context.packageManager.packageInstaller
        var sessionId = -1
        return try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(apk.length())
                if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite("base.apk", 0, apk.length()).use { out ->
                    FileInputStream(apk).use { it.copyTo(out, 256 * 1024) }
                    session.fsync(out)
                }
                quiesceAudio(context)
                val intent = Intent(context, InstallStatusReceiver::class.java).setAction(ACTION_STATUS)
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                val pi = PendingIntent.getBroadcast(context, sessionId, intent, flags)
                post("Instalando a atualização…")
                session.commit(pi.intentSender)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            if (sessionId >= 0) runCatching { installer.abandonSession(sessionId) }
            resumeAudio()
            Result.failure(IllegalStateException("Falha ao preparar a instalação: ${e.message ?: e.javaClass.simpleName}"))
        }
    }
}

/** Resultado da sessão do PackageInstaller: pede a confirmação do sistema quando preciso e mostra erros. */
class InstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (val st = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm: Intent? = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                    else @Suppress("DEPRECATION") intent.getParcelableExtra(Intent.EXTRA_INTENT)
                if (confirm != null) {
                    StageApkInstaller.post("Confirme a atualização na tela do Android.")
                    runCatching { context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        .onFailure { StageApkInstaller.post("Não foi possível abrir a confirmação do Android."); StageApkInstaller.resumeAudio() }
                }
            }
            PackageInstaller.STATUS_SUCCESS -> StageApkInstaller.post("Atualização instalada.")
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
                val human = when (st) {
                    PackageInstaller.STATUS_FAILURE_ABORTED -> "Atualização cancelada."
                    PackageInstaller.STATUS_FAILURE_CONFLICT -> "Conflito com o app instalado (assinatura diferente?)."
                    PackageInstaller.STATUS_FAILURE_INCOMPATIBLE -> "APK incompatível com este aparelho."
                    PackageInstaller.STATUS_FAILURE_STORAGE -> "Espaço insuficiente para instalar."
                    PackageInstaller.STATUS_FAILURE_INVALID -> "APK inválido."
                    PackageInstaller.STATUS_FAILURE_BLOCKED -> "Instalação bloqueada pelo sistema."
                    else -> "Falha na instalação."
                }
                StageApkInstaller.post(human + if (msg.isNotBlank()) " ($msg)" else "")
                StageApkInstaller.resumeAudio()
            }
        }
    }
}
