package com.stagereaper.console

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * v7.1.9 (M1) — registro local de falha, sem internet. Uma queda no palco deixa um arquivo com o erro e a pilha
 * (`files/crash/last_crash.txt`); na abertura seguinte o app abre em modo seguro (sem abertura animada, monitor de
 * hardware desligado nesta sessão, entrada desligada como sempre) e mostra o aviso com a opção de compartilhar o log.
 * O tratador anterior do sistema continua sendo chamado (o Android encerra o app normalmente).
 */
object StageCrashGuard {
    private const val DIR = "crash"
    private const val FILE = "last_crash.txt"
    private const val MAX_CHARS = 16_000

    class CrashInfo(val whenText: String, val summary: String, val log: String)

    @Volatile private var installed = false

    fun dir(context: Context): File = File(context.filesDir, DIR)

    fun install(context: Context) {
        if (installed) return
        installed = true
        val crashDir = dir(context.applicationContext)
        val version = runCatching { BuildConfig.VERSION_NAME }.getOrDefault("?")
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(crashDir, version, thread.name, error, System.currentTimeMillis()) }
            // Nada tocando nem gravando depois de uma queda (o WAV aberto é reparado na próxima abertura — A2)
            runCatching { if (NativeAudioBridge.isLoaded) NativeAudioBridge.stopEngine() }
            previous?.uncaughtException(thread, error)
        }
    }

    /** Kotlin puro: grava o log (testado em `CrashGuardTest`). */
    fun write(crashDir: File, version: String, threadName: String, error: Throwable, nowMs: Long): File {
        crashDir.mkdirs()
        val sw = StringWriter()
        error.printStackTrace(PrintWriter(sw))
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(nowMs))
        val text = buildString {
            append("StageReaper ").append(version).append('\n')
            append("Quando: ").append(stamp).append('\n')
            append("Thread: ").append(threadName).append('\n')
            append("Erro: ").append(error.javaClass.name).append(": ").append(error.message.orEmpty()).append("\n\n")
            append(sw.toString())
        }.take(MAX_CHARS)
        val f = File(crashDir, FILE)
        f.writeText(text)
        return f
    }

    /** Lê e apaga o log da queda anterior (null = a última sessão terminou bem). */
    fun consume(crashDir: File): CrashInfo? {
        val f = File(crashDir, FILE)
        if (!f.isFile) return null
        val text = runCatching { f.readText() }.getOrNull()
        runCatching { File(crashDir, "previous_crash.txt").let { prev -> prev.delete(); f.renameTo(prev) } }
        if (text.isNullOrBlank()) return null
        val lines = text.lines()
        val whenText = lines.firstOrNull { it.startsWith("Quando: ") }?.removePrefix("Quando: ").orEmpty()
        val summary = lines.firstOrNull { it.startsWith("Erro: ") }?.removePrefix("Erro: ")?.take(160).orEmpty()
        return CrashInfo(whenText, summary, text)
    }

    fun consume(context: Context): CrashInfo? = consume(dir(context))
}
