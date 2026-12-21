package com.stagereaper.console

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * v7.0 Estúdio — Etapa 7.4: pacotes opcionais do separador neural (HTDemucs v4 em ONNX).
 *
 * Os arquivos ficam num Release do GitHub (gerados pelo workflow "Modelos do Estúdio"; 0 MB no repositório),
 * são baixados UMA vez para `filesDir/studio_models/` com retomada e verificação SHA-256 fixada no app, e
 * depois tudo roda 100% offline. O músico pode manter um, os dois ou apagar.
 */
object StudioModelStore {
    const val RELEASE_TAG = "models-v1"
    /** v7.3: preenchidos com a saída do workflow "Modelos do Estúdio v7" (tamanho e SHA-256 do FP16 publicado). */
    const val RMVPE_BYTES = 180_920_537L
    const val RMVPE_SHA256 = "10e5377d9d5f31d13ee81fde07935c710b265d3b72902a175fbe2cc39354bb5f"
    private const val DIR = "studio_models"

    enum class Pack(
        val label: String,
        val fileName: String,
        val bytes: Long,
        val sha256: String,
        /** Ordem das fontes na saída da rede. */
        val sources: List<String>,
        val description: String,
        val tag: String = RELEASE_TAG
    ) {
        FAST(
            label = "Pacote Rápido (4 stems)",
            fileName = "stagereaper_demucs4_fast.onnx",
            bytes = 60_802_426L,
            sha256 = "e001f9277250363ae6971ae23316f9330167ca04d5f0346eebb8ece20bde3620",
            sources = listOf("drums", "bass", "other", "vocals"),
            description = "Bateria, Baixo, Voz e Outros (guitarra + teclado juntos). HTDemucs v4 com pesos INT8/FP16."
        ),
        HD(
            label = "Pacote Estúdio HD (6 stems)",
            fileName = "stagereaper_demucs6_hd.onnx",
            bytes = 59_818_848L,
            sha256 = "0a21453025d5d748191c6a488c906e6da7369c4bb7ab6126d61b6b82c5d65294",
            sources = listOf("drums", "bass", "other", "vocals", "guitar", "piano"),
            description = "Bateria, Baixo, Voz, Guitarra, Piano/Teclado e Outros — guitarra e teclado isolados (HTDemucs 6s, FP16)."
        ),
        /** v7.4: Beat This! final0 (CPJKU/JKU Linz, MIT), pesos INT8 — batidas e Tempo 1 por rede neural. */
        BEAT_THIS(
            label = "Grade neural (Beat This!)",
            fileName = "beat_this_final0_int8.onnx",
            bytes = 22_065_540L,
            sha256 = "9405febccb54a6ce75d4b044138bece0d26a3426ddfb9bc8d5906960ad9b038d",
            sources = emptyList(),
            description = "Batidas e Tempo 1 por rede neural: recalibra a grade da transcrição quando o .beatmap não " +
                "acompanha a gravação (banda ao vivo, Suno). Escolha automática pela que encaixa melhor nos ataques.",
            tag = "models-v2"
        ),
        /** v7.4.11: ADTOF Frame_RNN (Zehren, Alunno, Bientinesi; porte PyTorch xavriley/ADTOF-pytorch) — bateria por rede neural.
         *  Pesos sob CC BY-NC-SA 4.0 (uso não comercial): por isso é um download opcional, nunca embutido no APK. */
        ADTOF(
            label = "Bateria neural (ADTOF)",
            fileName = "adtof_frame_rnn.onnx",
            bytes = 1_822_257L,
            sha256 = "25920f299f7709341f347fbd46818509529dc62b53995bb9a91c9038424d7e3e",
            sources = emptyList(),
            description = "Rede especialista em bateria (bumbo, caixa, tons, chimbal e pratos) treinada em gravações reais. " +
                "Substitui o detector por energia. Pesos ADTOF sob licença CC BY-NC-SA 4.0 (uso não comercial).",
            tag = "models-v3"
        ),
        /** v6.1: PESTO (Riou, Lattner, Hadjeres, Peeters; Sony CSL) — f0 monofônico para voz/melodia. Código/pesos
         *  LGPL-3.0; exportação ONNX com o front-end CQT dentro do grafo (Scicom-intl/pesto-onnx). */
        PESTO(
            label = "Voz neural (PESTO)",
            fileName = "pesto.onnx",
            bytes = 8_777_299L,
            sha256 = "54ea1889797949e02b94b88932df4e2d0d804fcf2b4bdf19bebfc2028f5dbdb0",
            sources = emptyList(),
            description = "Detector de altura monofônico para voz e melodia: segue vibrato e portamento sem picotar " +
                "em semicolcheias falsas. Licença LGPL-3.0.",
            tag = "models-v4"
        ),
        /** v6.5: Transkun V2 (Yujia Yan et al., NeurIPS 2021; MIT) — piano por semi-CRF neural, opcional na pista de
         *  Teclado. Pacote único com o ONNX e as constantes do front-end (Release models-v6). */
        TRANSKUN(
            label = "Piano neural (Transkun V2)",
            fileName = "transkun_v2.pack",
            bytes = 55_366_422L,
            sha256 = "3af94cd0c59dfe8142e74f2a658395c1deaa335025c6c66b6fe6bcfcd9baf17f",
            sources = emptyList(),
            description = "Especialista em piano acústico/elétrico na pista de Teclado (sintetizador e órgão continuam no " +
                "Basic Pitch). Piano com gabarito: F1 0,91 × 0,54 do Basic Pitch; mais lento (~1× o tempo da música) e ~2 GB de RAM " +
                "por trecho de 16 s — só no perfil Estúdio HD. Licença MIT.",
            tag = "models-v6"
        ),
        /** v7.3: RMVPE Pro (Wei, Cao, Dan, Chen 2023; implementação RVC-Project, MIT) em FP16 — altura da voz em stem de
         *  voz isolado. Opcional (Release models-v7); quando instalado, substitui o PESTO só na pista de voz isolada. */
        RMVPE(
            label = "RMVPE Pro (alta precisão vocal)",
            fileName = "rmvpe_fp16.onnx",
            bytes = RMVPE_BYTES,
            sha256 = RMVPE_SHA256,
            sources = emptyList(),
            description = "Altura da voz em stem de voz isolado. Bancada (Kiss × karaokê): F1 0,129 → 0,137 e altura certa " +
                "0,254 → 0,280 sobre o PESTO calibrado. Na melodia instrumental o PESTO continua (lá o RMVPE perde). Licença MIT.",
            tag = "models-v7"
        );

        val sizeLabel: String get() = if (bytes > 0) "%.0f MB".format(java.util.Locale.US, bytes / 1_000_000.0) else "—"
        val published: Boolean get() = bytes > 0 && sha256.length == 64
    }

    fun dir(context: Context): File = File(context.filesDir, DIR)
    fun file(context: Context, pack: Pack): File = File(dir(context), pack.fileName)
    private fun marker(context: Context, pack: Pack): File = File(dir(context), pack.fileName + ".sha256")
    private fun partial(context: Context, pack: Pack): File = File(dir(context), pack.fileName + ".part")

    /** Baixado e conferido (o SHA-256 completo é verificado no fim do download e gravado no marcador). */
    fun isInstalled(context: Context, pack: Pack): Boolean {
        val f = file(context, pack)
        if (!f.isFile || !pack.published || f.length() != pack.bytes) return false
        val m = marker(context, pack)
        return m.isFile && runCatching { m.readText().trim() }.getOrDefault("") == pack.sha256
    }

    fun partialBytes(context: Context, pack: Pack): Long = partial(context, pack).let { if (it.isFile) it.length() else 0L }

    fun delete(context: Context, pack: Pack): Boolean {
        // V7.5 (S25 G5): os stems separados por este pacote saem junto (pasta persistente)
        if (pack == Pack.HD || pack == Pack.FAST) runCatching { StemCache.deletePack(context, pack) }
        var ok = true
        listOf(file(context, pack), marker(context, pack), partial(context, pack)).forEach { if (it.exists() && !it.delete()) ok = false }
        return ok
    }

    /**
     * Baixa (ou retoma) o pacote. Repositório privado: usa o Token do GitHub salvo em Perfil → Atualizações
     * (mesmo do atualizador do app). [onProgress] recebe (baixados, total).
     */
    suspend fun download(context: Context, pack: Pack, onProgress: (Long, Long) -> Unit): Result<Unit> {
        if (!pack.published) return Result.failure(IllegalStateException("Este pacote ainda não foi publicado no Release ${pack.tag}."))
        return downloadReleaseAsset(
            context, pack.tag, pack.fileName, pack.bytes, pack.sha256,
            file(context, pack), partial(context, pack), marker(context, pack), pack.sizeLabel, onProgress
        )
    }

    /**
     * Download genérico de um asset de Release do GitHub (modelos e SoundFonts): retomada por Range, Token só
     * para api.github.com, SHA-256 fixado no app e marcador `.sha256` gravado só depois da conferência.
     */
    suspend fun downloadReleaseAsset(
        context: Context, tag: String, fileName: String, bytes: Long, sha: String,
        target: File, part: File, marker: File, sizeLabel: String, onProgress: (Long, Long) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            check(StageStudioExtensions.hasEnoughStorage(context, bytes + 64L * 1024 * 1024)) {
                "Espaço insuficiente: são necessários $sizeLabel livres (+64 MB de folga)."
            }
            target.parentFile?.mkdirs()
            if (part.isFile && part.length() > bytes) part.delete()
            // v6.2: Token manual do Perfil; vazio → Token de leitura embutido no build
            val token = StudioReleaseToken.effective(context)
            val url = resolveAssetUrl(tag, fileName, token)
            var have = if (part.isFile) part.length() else 0L
            if (have < bytes) {
                val conn = openWithRedirects(url, token, have)
                try {
                    val code = conn.responseCode
                    if (code == 404 || code == 401 || code == 403) {
                        error(
                            if (token.isBlank()) "O Release é privado: configure o Token do GitHub em Perfil → Atualizações."
                            else if (StudioReleaseToken.source(context) == "embutido") "Token embutido sem acesso ao Release $tag (HTTP $code): configure um Token em Perfil → Atualizações."
                            else "Arquivo não encontrado no Release $tag (HTTP $code)."
                        )
                    }
                    check(code == 200 || code == 206) { "Falha no download (HTTP $code)" }
                    if (code == 200 && have > 0) {
                        // Servidor ignorou a retomada: recomeça do zero
                        part.delete()
                        have = 0L
                    }
                    conn.inputStream.use { input ->
                        FileOutputStream(part, have > 0).use { out ->
                            val buf = ByteArray(256 * 1024)
                            var lastReport = 0L
                            while (true) {
                                coroutineContext.ensureActive()
                                val n = input.read(buf)
                                if (n < 0) break
                                out.write(buf, 0, n)
                                have += n
                                if (have - lastReport > 1_000_000L || have >= bytes) {
                                    lastReport = have
                                    onProgress(have, bytes)
                                }
                            }
                        }
                    }
                } finally {
                    conn.disconnect()
                }
            }
            check(part.length() == bytes) { "Download incompleto (${part.length()} de $bytes bytes). Tente de novo para retomar." }
            if (sha256(part) != sha) {
                part.delete()
                error("Arquivo corrompido (SHA-256 não confere). O download foi descartado.")
            }
            target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            marker.writeText(sha)
            onProgress(bytes, bytes)
        }
    }

    private fun resolveAssetUrl(tag: String, fileName: String, token: String): String {
        val public = "${StageAutoUpdater.REPO_WEB_URL}/releases/download/$tag/$fileName"
        if (token.isBlank()) return public
        // Repositório privado: o asset é baixado pela API (api.github.com/.../assets/ID) com o Token
        return runCatching {
            val api = "https://api.github.com/repos/${StageAutoUpdater.GITHUB_OWNER}/${StageAutoUpdater.GITHUB_REPO}/releases/tags/$tag"
            val conn = (URL(api).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 30000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "StageReaper-Android")
                setRequestProperty("Authorization", "Bearer $token")
            }
            try {
                if (conn.responseCode != 200) return public
                val json = JSONObject(conn.inputStream.bufferedReader().readText())
                val assets = json.optJSONArray("assets") ?: return public
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    if (a.optString("name") == fileName) return a.optString("url").ifBlank { public }
                }
                public
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(public)
    }

    /** Segue redirecionamentos à mão: o Token só vai para api.github.com; a retomada (Range) vai em todos. */
    private fun openWithRedirects(startUrl: String, token: String, rangeStart: Long): HttpURLConnection {
        var url = URL(startUrl)
        var sendAuth = token.isNotBlank() && url.host.equals("api.github.com", ignoreCase = true)
        repeat(8) {
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 20000
                readTimeout = 60000
                setRequestProperty("User-Agent", "StageReaper-Android")
                setRequestProperty("Accept", "application/octet-stream")
                if (sendAuth) setRequestProperty("Authorization", "Bearer $token")
                if (rangeStart > 0) setRequestProperty("Range", "bytes=$rangeStart-")
            }
            val code = conn.responseCode
            if (code in 300..399) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                check(!location.isNullOrBlank()) { "Redirecionamento sem destino (HTTP $code)" }
                url = URL(url, location)
                sendAuth = sendAuth && url.host.equals("api.github.com", ignoreCase = true)
            } else {
                return conn
            }
        }
        error("Redirecionamentos demais no download")
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        FileInputStream(f).use { input ->
            val buf = ByteArray(1 shl 20)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }
}
