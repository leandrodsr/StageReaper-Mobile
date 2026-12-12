package com.stagereaper.console

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp

/**
 * v7.3 — modelos da Voz no Transcrever: **PESTO calibrado** (rápido, já incluído: passa-banda vocal + anti-oitava no stem
 * de voz isolado) e **RMVPE Pro** (alta precisão vocal, download opcional ~181 MB FP16 com SHA-256, apagável).
 * Composable próprio: o diálogo do Transcrever é dívida congelada do dexdump e não pode crescer.
 */
@Composable
internal fun StudioVoicePacks(
    packVersion: Int,
    downloadProgress: SnapshotStateMap<StudioModelStore.Pack, Float>,
    onChanged: () -> Unit,
    onDownload: (StudioModelStore.Pack) -> Unit
) {
    val context = LocalContext.current
    SectionTitle("Voz / melodia")
    for (pack in listOf(StudioModelStore.Pack.PESTO, StudioModelStore.Pack.RMVPE)) {
        val installed = packVersion >= 0 && StudioModelStore.isInstalled(context, pack)
        OptionalModelPack(
            pack = pack,
            installed = installed,
            progress = downloadProgress[pack],
            onDelete = {
                StudioModelStore.delete(context, pack)
                onChanged()
            },
            onDownload = { onDownload(pack) }
        )
    }
    val rmvpe = packVersion >= 0 && StudioModelStore.isInstalled(context, StudioModelStore.Pack.RMVPE)
    val note = if (rmvpe) "Voz isolada pelo RMVPE Pro; melodia instrumental pelo PESTO."
    else "Voz isolada pelo PESTO calibrado (passa-banda 85–1.100 Hz + anti-pulo de oitava)."
    Text(note, color = TextSecondary, fontSize = 11.sp)
}
