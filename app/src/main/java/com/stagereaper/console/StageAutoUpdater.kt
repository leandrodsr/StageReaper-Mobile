package com.stagereaper.console

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class AppReleaseInfo(
    val tagName: String,
    val versionName: String,
    val releaseNotes: String,
    /** Vazio quando a Release não tem .apk anexado: aí o app oferece abrir a página da Release. */
    val apkDownloadUrl: String,
    /** URL do asset na API (api.github.com/.../assets/ID): usada com Token para repositório privado. */
    val apkApiUrl: String,
    val apkSizeBytes: Long,
    val htmlUrl: String,
    /** v7.1: `app-debug.apk.sha256` publicado pelo release.yml (vazio em Releases antigas). */
    val shaDownloadUrl: String = "",
    val shaApiUrl: String = ""
) {
    val hasApk: Boolean get() = apkDownloadUrl.isNotBlank() || apkApiUrl.isNotBlank()
}

sealed class UpdateCheckResult {
    data class UpdateAvailable(val release: AppReleaseInfo) : UpdateCheckResult()
    data class UpToDate(val currentVersion: String, val latestTag: String) : UpdateCheckResult()

    /**
     * A API não respondeu com as Releases (repositório privado sem Token, Token inválido ou limite
     * de requisições anônimas). NUNCA é tratado como "já está na última versão".
     */
    data class NoApiAccess(val httpCode: Int, val message: String) : UpdateCheckResult()

    /** O repositório respondeu, mas ainda não há nenhuma Release publicada. */
    data class NoReleases(val currentVersion: String) : UpdateCheckResult()

    data class Error(val message: String) : UpdateCheckResult()
}

/**
 * v6.0 — Verificador de atualizações via GitHub Releases.
 *
 *  • Lê TODAS as Releases (não só /latest, que ignora pré-releases) e escolhe a de maior versão numérica.
 *  • Tags normalizadas sem diferenciar maiúsculas/minúsculas: "V6.0", "v6.0.0", "V6.0.Final",
 *    "V5.0.video.on" → 6.0 / 6.0.0 / 6.0 / 5.0, comparadas numericamente com o versionName instalado.
 *  • 401/403/404 viram [UpdateCheckResult.NoApiAccess] (repositório privado/sem acesso): o Perfil mostra
 *    o aviso e o botão para abrir as Releases no navegador, ou o músico configura um Token opcional.
 *  • Com acesso, prefere o asset "app-debug.apk" (o que o GitHub Actions gera), senão o primeiro .apk.
 */
object StageAutoUpdater {

    const val GITHUB_OWNER = "leandrodsr"
    const val GITHUB_REPO = "StageReaper-Mobile"
    const val REPO_WEB_URL = "https://github.com/$GITHUB_OWNER/$GITHUB_REPO"
    const val RELEASES_WEB_URL = "$REPO_WEB_URL/releases"
    private const val RELEASES_API =
        "https://api.github.com/repos/$GITHUB_OWNER/$GITHUB_REPO/releases?per_page=30"
    private const val PREFERRED_APK_NAME = "app-debug.apk"

    private const val PREFS = "stagereaper_updater"
    private const val KEY_TOKEN = "github_token"

    // ---------------------------------------------------------------- Token opcional (repo privado)

    /** Token pessoal do GitHub (somente leitura) guardado só neste aparelho; fora dos backups .ZIP/.JSON. */
    fun loadGithubToken(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_TOKEN, "").orEmpty().trim()

    fun saveGithubToken(context: Context, token: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_TOKEN, token.trim())
            .apply()
    }

    fun openReleasesInBrowser(context: Context): Boolean {
        return try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(RELEASES_WEB_URL)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * v6.1: a versão vem só do BuildConfig, que o Gradle gera de `stagereaper.versionName` (gradle.properties) — o
     * mesmo valor que o workflow de publicação usa para a tag do Release. App e GitHub ficam sempre iguais.
     */
    @Suppress("UNUSED_PARAMETER")
    fun getInstalledVersionName(context: Context): String = BuildConfig.VERSION_NAME

    // ---------------------------------------------------------------- Consulta

    suspend fun checkForUpdates(context: Context): UpdateCheckResult = withContext(Dispatchers.IO) {
        val currentVersion = getInstalledVersionName(context)
        val token = StudioReleaseToken.effective(context)
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(RELEASES_API).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 10000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                setRequestProperty("User-Agent", "StageReaper-Android")
                if (token.isNotBlank()) setRequestProperty("Authorization", "Bearer $token")
            }

            val code = conn.responseCode
            when {
                code == 401 -> return@withContext UpdateCheckResult.NoApiAccess(
                    code,
                    "Token do GitHub inválido ou expirado — revise o Token no Perfil ou toque para abrir Releases no navegador"
                )
                code == 403 || code == 429 -> return@withContext UpdateCheckResult.NoApiAccess(
                    code,
                    if (token.isBlank()) {
                        "Limite da API anônima do GitHub atingido — toque para abrir Releases no navegador"
                    } else {
                        "Token sem permissão de leitura neste repositório — toque para abrir Releases no navegador"
                    }
                )
                code == 404 -> return@withContext UpdateCheckResult.NoApiAccess(
                    code,
                    if (token.isBlank()) {
                        "Repositório privado ou sem acesso direto à API — toque para abrir Releases no navegador"
                    } else {
                        "Repositório não encontrado com este Token — toque para abrir Releases no navegador"
                    }
                )
                code !in 200..299 -> return@withContext UpdateCheckResult.Error(
                    "Falha ao consultar GitHub (HTTP $code)"
                )
            }

            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val best = pickNewestRelease(JSONArray(body))
                ?: return@withContext UpdateCheckResult.NoReleases(currentVersion)

            if (compareVersions(best.versionName, normalizeVersion(currentVersion)) > 0) {
                UpdateCheckResult.UpdateAvailable(best)
            } else {
                UpdateCheckResult.UpToDate(currentVersion, best.tagName)
            }
        } catch (e: Exception) {
            UpdateCheckResult.Error("Sem conexão para verificar atualização: ${e.message ?: "erro de rede"}")
        } finally {
            conn?.disconnect()
        }
    }

    private fun pickNewestRelease(releases: JSONArray): AppReleaseInfo? {
        var best: AppReleaseInfo? = null
        for (i in 0 until releases.length()) {
            val json = releases.optJSONObject(i) ?: continue
            if (json.optBoolean("draft", false)) continue
            // Releases de dados do Estúdio (modelos de IA, SoundFonts) não são versões do app
            val tag = json.optString("tag_name", "")
            if (tag.startsWith("models-", ignoreCase = true) || tag.startsWith("soundfonts-", ignoreCase = true)) continue
            val info = parseRelease(json) ?: continue
            val current = best
            // Maior versão vence; empate (ex.: V6.0 e V6.0.Final) fica com a que tem APK.
            if (current == null ||
                compareVersions(info.versionName, current.versionName) > 0 ||
                (compareVersions(info.versionName, current.versionName) == 0 && info.hasApk && !current.hasApk)
            ) {
                best = info
            }
        }
        return best
    }

    private fun parseRelease(json: JSONObject): AppReleaseInfo? {
        val rawTag = json.optString("tag_name", "").trim()
        val version = extractNumericVersion(rawTag)
            ?: extractNumericVersion(json.optString("name", ""))
            ?: return null

        val assets = json.optJSONArray("assets")
        var chosen: JSONObject? = null
        var sha: JSONObject? = null
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                if (name.equals("$PREFERRED_APK_NAME.sha256", ignoreCase = true)) { sha = asset; continue }
                if (!name.endsWith(".apk", ignoreCase = true)) continue
                if (name.equals(PREFERRED_APK_NAME, ignoreCase = true)) {
                    chosen = asset
                    break
                }
                if (chosen == null) chosen = asset
            }
        }

        return AppReleaseInfo(
            tagName = rawTag.ifBlank { "v$version" },
            versionName = version,
            releaseNotes = json.optString("body", "").trim()
                .ifBlank { "Melhorias de desempenho, estabilidade e novos recursos de palco." },
            apkDownloadUrl = chosen?.optString("browser_download_url", "").orEmpty(),
            apkApiUrl = chosen?.optString("url", "").orEmpty(),
            apkSizeBytes = chosen?.optLong("size", 0L) ?: 0L,
            htmlUrl = json.optString("html_url", RELEASES_WEB_URL),
            shaDownloadUrl = sha?.optString("browser_download_url", "").orEmpty(),
            shaApiUrl = sha?.optString("url", "").orEmpty()
        )
    }

    // ---------------------------------------------------------------- Download + instalação

    suspend fun downloadApk(
        context: Context,
        release: AppReleaseInfo,
        onProgress: (percent: Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val updatesDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "updates").apply {
                mkdirs()
            }
            // Limpa APKs antigos antes de baixar o novo
            updatesDir.listFiles()?.forEach { old ->
                if (old.isFile && old.extension.equals("apk", ignoreCase = true)) {
                    old.delete()
                }
            }

            val safeTag = release.versionName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val targetApk = File(updatesDir, "StageReaper_v$safeTag.apk")

            // Com Token, baixa pelo endpoint da API (funciona em repositório privado);
            // sem Token, pelo link público da Release.
            val token = StudioReleaseToken.effective(context)
            val useApi = token.isNotBlank() && release.apkApiUrl.isNotBlank()
            val startUrl = if (useApi) release.apkApiUrl else release.apkDownloadUrl
            if (startUrl.isBlank()) {
                return@withContext Result.failure(IllegalStateException("Esta Release não tem APK anexado"))
            }

            val conn = openFollowingRedirects(startUrl, if (useApi) token else "")
            val code = conn.responseCode
            if (code !in 200..299) {
                conn.disconnect()
                val hint = if (code == 401 || code == 403 || code == 404) " — repositório privado? configure o Token no Perfil" else ""
                return@withContext Result.failure(IllegalStateException("Erro no download (HTTP $code)$hint"))
            }

            val totalBytes = if (conn.contentLengthLong > 0L) conn.contentLengthLong else release.apkSizeBytes
            var downloaded = 0L
            var lastReportedPct = -1

            conn.inputStream.use { input ->
                FileOutputStream(targetApk).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (totalBytes > 0L) {
                            val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            if (pct != lastReportedPct) {
                                lastReportedPct = pct
                                withContext(Dispatchers.Main) {
                                    onProgress(pct)
                                }
                            }
                        }
                    }
                    output.flush()
                }
            }
            conn.disconnect()

            if (totalBytes > 0L && downloaded < totalBytes) {
                targetApk.delete()
                return@withContext Result.failure(IllegalStateException("Download incompleto — tente novamente"))
            }

            withContext(Dispatchers.Main) {
                onProgress(100)
            }
            Result.success(targetApk)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Segue os redirecionamentos manualmente: o GitHub manda o APK para um link assinado de outro host
     * (objects.githubusercontent.com / S3), que recusa o cabeçalho Authorization. O Token só vai no
     * primeiro salto (api.github.com).
     */
    internal fun openFollowingRedirects(startUrl: String, token: String): HttpURLConnection {
        var url = URL(startUrl)
        var sendAuth = token.isNotBlank()
        repeat(6) {
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 15000
                readTimeout = 30000
                setRequestProperty("User-Agent", "StageReaper-Android")
                setRequestProperty("Accept", "application/octet-stream")
                if (sendAuth) setRequestProperty("Authorization", "Bearer $token")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) throw IllegalStateException("Redirecionamento sem destino (HTTP $code)")
                val next = URL(url, location)
                if (!next.host.equals("api.github.com", ignoreCase = true)) sendAuth = false
                url = next
            } else {
                return conn
            }
        }
        throw IllegalStateException("Redirecionamentos demais ao baixar o APK")
    }

    /** v7.1: SHA-256 publicado no Release (null = Release antiga sem `.sha256`; a assinatura continua conferida). */
    suspend fun fetchExpectedSha256(context: Context, release: AppReleaseInfo): String? = withContext(Dispatchers.IO) {
        runCatching {
            val token = StudioReleaseToken.effective(context)
            val useApi = token.isNotBlank() && release.shaApiUrl.isNotBlank()
            val url = if (useApi) release.shaApiUrl else release.shaDownloadUrl
            if (url.isBlank()) return@runCatching null
            val conn = openFollowingRedirects(url, if (useApi) token else "")
            try {
                if (conn.responseCode !in 200..299) null
                else ApkCheck.parseSha256File(conn.inputStream.use { it.readBytes().take(512).toByteArray() }.toString(Charsets.UTF_8))
            } finally { conn.disconnect() }
        }.getOrNull()
    }

    /**
     * v7.1: confere o APK (SHA-256 do Release, pacote, versão, assinatura) e instala por PackageInstaller.Session,
     * fechando o motor de áudio antes. Falha = mensagem legível; nada é instalado.
     * Permissão "instalar apps desconhecidos" ainda é pedida na primeira vez.
     */
    fun installDownloadedApk(context: Context, apkFile: File, expectedSha256: String?): Result<Unit> {
        if (!context.packageManager.canRequestPackageInstalls()) {
            runCatching {
                context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            return Result.failure(IllegalStateException("Permita instalar apps desconhecidos e toque em Atualizar novamente"))
        }
        return StageApkInstaller.install(context, apkFile, expectedSha256)
    }

    internal fun extractNumericVersion(raw: String): String? {
        val match = Regex("""(\d+(?:\.\d+)*)""").find(raw.trim().lowercase()) ?: return null
        return match.groupValues[1]
    }

    internal fun normalizeVersion(raw: String): String = extractNumericVersion(raw) ?: "0"

    /** Comparação numérica parte a parte; "6.0" == "6.0.0". */
    internal fun compareVersions(a: String, b: String): Int {
        val aParts = a.split(".").map { it.toIntOrNull() ?: 0 }
        val bParts = b.split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(aParts.size, bParts.size)
        for (i in 0 until maxLen) {
            val x = aParts.getOrElse(i) { 0 }
            val y = bParts.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }
}
