package com.stagereaper.console

import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.unit.dp
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** v7.8a-4: ícones locais no lugar do material-icons-extended. */
class StageV78IconsTest {
    private val mirrored = listOf(Icons.AutoMirrored.Filled.MenuBook, Icons.AutoMirrored.Filled.Redo, Icons.AutoMirrored.Filled.Undo)
    private val plain = with(Icons.Default) {
        listOf(
            Cameraswitch, ChevronLeft, ChevronRight, ContentPaste, ExpandLess, ExpandMore, Flag, FlashOff, FlashOn, Forward10, Fullscreen,
            FullscreenExit, GraphicEq, GridOn, LibraryMusic, LockOpen, Palette, Pause, Repeat, Replay10, SkipPrevious, Stop, Theaters,
            Thermostat, Timer, Tune, VideoLibrary, Videocam, Visibility, VisibilityOff
        )
    } + Icons.Outlined.DeleteOutline

    @Test
    fun everyLocalIconKeepsTheMaterialGridAndIsBuiltOnce() {
        val all: List<ImageVector> = mirrored + plain
        assertEquals(34, all.size)
        assertEquals(34, all.map { it.name }.toSet().size)
        all.forEach { icon ->
            assertEquals(icon.name, 24.dp, icon.defaultWidth)
            assertEquals(icon.name, 24.dp, icon.defaultHeight)
            assertEquals(icon.name, 24f, icon.viewportWidth, 0f)
            val paths = icon.root.map { it as VectorPath }
            assertTrue(icon.name, paths.isNotEmpty() && paths.all { it.pathData.size >= 4 && it.fill is SolidColor })
        }
        assertSame(Icons.Default.Pause, Icons.Default.Pause)
    }

    @Test
    fun onlyTheDirectionalIconsMirrorInRtl() {
        assertTrue(mirrored.all { it.autoMirror })
        assertFalse(plain.any { it.autoMirror })
    }

    @Test
    fun theExtendedDependencyNeverComesBack() {
        val core = setOf(
            "automirrored.filled.ArrowBack", "filled.Add", "filled.Check", "filled.Clear", "filled.Close", "filled.Delete", "filled.Edit",
            "filled.KeyboardArrowDown", "filled.KeyboardArrowUp", "filled.Lock", "filled.MoreVert", "filled.Person", "filled.PlayArrow",
            "filled.Refresh", "filled.Search", "filled.Share", "outlined.Edit"
        )
        val sources = File("src/main/java").walkTopDown().filter { it.extension == "kt" }.toList()
        assertTrue("fontes não encontradas em ${File(".").absolutePath}", sources.size > 50)
        val importLine = Regex("""^import androidx\.compose\.material\.icons\.(\w+\.\S+)""")
        val strangers = sources.flatMap { f ->
            f.readLines().mapNotNull { importLine.find(it)?.groupValues?.get(1) }.filter { it !in core }.map { "${f.name}: $it" }
        }
        assertEquals("importe do material-icons-core ou acrescente em StageIcons.kt", emptyList<String>(), strangers)
        val coordinate = "material-icons-" + "extended"
        assertFalse(File("build.gradle.kts").readLines().any { !it.trim().startsWith("//") && coordinate in it })
    }
}
