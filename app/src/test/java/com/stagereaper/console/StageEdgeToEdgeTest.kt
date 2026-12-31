package com.stagereaper.console

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** v7.8b-4: tela de ponta a ponta e "voltar" com `targetSdk 36`. */
class StageEdgeToEdgeTest {
    @Test
    fun dialogLosesTheBarsOfBothSides() {
        assertEquals(915f - 32f - 48f, StageEdgeToEdge.dialogMaxDp(915, 32f, 48f), 0.001f)
        // deitado: câmera de um lado, 3 botões do outro
        assertEquals(915f - 32f - 48f, StageEdgeToEdge.dialogMaxDp(915, 48f, 32f), 0.001f)
    }

    @Test
    fun dialogKeepsTheWholeWindowWhenTheSystemAlreadyRemovedTheBars() {
        // Android 14 para baixo: as margens chegam zeradas
        assertEquals(840f, StageEdgeToEdge.dialogMaxDp(840, 0f, 0f), 0.001f)
        assertEquals(840f, StageEdgeToEdge.dialogMaxDp(840, -5f, -1f), 0.001f)
    }

    @Test
    fun dialogNeverCollapsesInATinyWindow() {
        assertEquals(StageEdgeToEdge.DIALOG_MIN_DP, StageEdgeToEdge.dialogMaxDp(150, 60f, 60f), 0.001f)
    }

    @Test
    fun wideDialogsUseStageDialog() {
        val sources = File("src/main/java").walkTopDown().filter { it.extension == "kt" && it.name != "StageEdgeToEdge.kt" }.toList()
        assertTrue("fontes não encontradas em ${File(".").absolutePath}", sources.size > 50)
        val wide = Regex("""(?<![A-Za-z])(\w*Dialog)\(\s*onDismissRequest = [^\n]*?,\s*properties = DialogProperties\(usePlatformDefaultWidth = false\)""")
        val found = sources.flatMap { f -> wide.findAll(f.readText()).map { "${f.name}: ${it.groupValues[1]}" } }
        assertEquals("diálogos largos no código: $found", 13, found.count { it.endsWith(": StageDialog") })
        assertEquals("diálogo largo sem StageDialog corta o fim do conteúdo no Android 15+", emptyList<String>(),
            found.filterNot { it.endsWith(": StageDialog") })
    }

    @Test
    fun backKeyStaysOnUntilComposePopupsHandleBack() {
        val manifest = File("src/main/AndroidManifest.xml").readText()
        assertTrue("sem o opt-out, o voltar com um menu aberto manda o app para o fundo",
            manifest.contains("android:enableOnBackInvokedCallback=\"false\""))
        assertTrue("sem adjustPan o teclado pode cobrir o campo: a janela não encolhe mais de ponta a ponta",
            manifest.contains("android:windowSoftInputMode=\"adjustPan\""))
    }
}
