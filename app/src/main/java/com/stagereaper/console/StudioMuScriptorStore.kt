package com.stagereaper.console

import android.content.Context
import java.io.File

/**
 * v6.2 — Pacotes do MuScriptor (Release `models-v5`): cada variante tem 5 arquivos (cond.onnx, lm.onnx, lm.onnx.data,
 * emb.f16, muscriptor.json), baixados um a um com retomada e SHA-256 fixado no app. 0 MB no Git.
 * Pesos MuScriptor: CC BY-NC 4.0 (uso não comercial, Kyutai × Mirelo).
 */
object StudioMuScriptorStore {
    private const val DIR = "muscriptor"
    const val TAG = "models-v5"

    class Asset(val suffix: String, val bytes: Long, val sha256: String)

    enum class Variant(
        val label: String,
        val params: String,
        /** RAM total mínima recomendada (GB) para a variante. */
        val minRamGb: Double,
        val experimental: Boolean,
        val assets: List<Asset>
    ) {
        SMALL("MuScriptor small", "103 M", 4.0, false, MuScriptorAssets.SMALL),
        MEDIUM("MuScriptor medium", "307 M", 6.0, false, MuScriptorAssets.MEDIUM),
        LARGE("MuScriptor large · Ultra", "1,4 B", 12.0, true, MuScriptorAssets.LARGE);

        val prefix: String get() = "muscriptor_${name.lowercase()}_"
        val bytes: Long get() = assets.sumOf { it.bytes }
        val sizeLabel: String get() = "%.0f MB".format(java.util.Locale.US, bytes / 1_000_000.0)
        val published: Boolean get() = assets.isNotEmpty() && assets.all { it.sha256.length == 64 }
    }

    fun dir(context: Context): File = File(context.filesDir, DIR)
    private fun file(context: Context, v: Variant, a: Asset) = File(dir(context), v.prefix + a.suffix)
    private fun marker(context: Context, v: Variant, a: Asset) = File(dir(context), v.prefix + a.suffix + ".sha256")
    private fun partial(context: Context, v: Variant, a: Asset) = File(dir(context), v.prefix + a.suffix + ".part")

    fun isInstalled(context: Context, v: Variant): Boolean = v.published && v.assets.all { a ->
        val f = file(context, v, a)
        f.isFile && f.length() == a.bytes && runCatching { marker(context, v, a).readText().trim() }.getOrDefault("") == a.sha256
    }

    fun installed(context: Context): List<Variant> = Variant.entries.filter { isInstalled(context, it) }

    fun delete(context: Context, v: Variant): Boolean {
        var ok = true
        for (a in v.assets) listOf(file(context, v, a), marker(context, v, a), partial(context, v, a))
            .forEach { if (it.exists() && !it.delete()) ok = false }
        return ok
    }

    /** Baixa os arquivos da variante em sequência; [onProgress] recebe (baixados, total) somando todos. */
    suspend fun download(context: Context, v: Variant, onProgress: (Long, Long) -> Unit): Result<Unit> {
        if (!v.published) return Result.failure(IllegalStateException("${v.label} ainda não foi publicado no Release $TAG."))
        var done = 0L
        for (a in v.assets) {
            if (file(context, v, a).isFile && runCatching { marker(context, v, a).readText().trim() }.getOrDefault("") == a.sha256) {
                done += a.bytes; onProgress(done, v.bytes); continue
            }
            val base = done
            val r = StudioModelStore.downloadReleaseAsset(
                context, TAG, v.prefix + a.suffix, a.bytes, a.sha256, file(context, v, a), partial(context, v, a),
                marker(context, v, a), v.sizeLabel
            ) { d, _ -> onProgress(base + d, v.bytes) }
            if (r.isFailure) return r
            done += a.bytes
        }
        return Result.success(Unit)
    }

    /** V6.8: estado explícito de cada cartão do seletor. */
    enum class Status(val label: String) { IN_USE("Em uso"), DOWNLOADED("Baixada"), NOT_DOWNLOADED("Não baixada") }

    /** "Em uso" só quando a variante é a escolhida E está baixada (um cartão por variante, sem ambiguidade de linha). */
    fun status(v: Variant, installed: Boolean, chosen: Variant?): Status = when {
        !installed -> Status.NOT_DOWNLOADED
        chosen == v -> Status.IN_USE
        else -> Status.DOWNLOADED
    }

    /** Variante sugerida pelo perfil: Equilibrado → small; Estúdio HD → medium (large só por escolha manual). */
    fun suggested(tier: PerfTier): Variant? = when (tier) {
        PerfTier.LEVE -> null
        PerfTier.EQUILIBRADO -> Variant.SMALL
        PerfTier.ESTUDIO_HD -> Variant.MEDIUM
    }

    /** Variante a usar: a escolhida (se baixada) ou a sugerida/qualquer baixada, da menor exigência para a maior. */
    fun resolve(context: Context, chosen: Variant?, tier: PerfTier): Variant? {
        val have = installed(context)
        if (chosen != null && chosen in have) return chosen
        val sug = suggested(tier) ?: return null
        return if (sug in have) sug else have.filter { it.minRamGb <= sug.minRamGb }.maxByOrNull { it.ordinal }
    }
}
