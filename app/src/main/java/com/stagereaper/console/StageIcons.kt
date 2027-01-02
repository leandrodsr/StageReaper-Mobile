package com.stagereaper.console

import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

// v7.8a-4: ícones que vinham do material-icons-extended (~11,4 mil classes no APK para 34 desenhos usados aqui). Mesmos traços do
// Material Icons (Apache 2.0), com o mesmo nome: `Icons.Default.Pause` segue igual em quem chama. Precisa de outro ícone que não
// esteja no material-icons-core? Acrescente aqui; nunca volte com a dependência.

/** Um item de [paths] por traço do desenho, na grade de 24 × 24 do Material. Só é montado no primeiro uso. */
private fun stageIcon(name: String, vararg paths: String, autoMirror: Boolean = false): Lazy<ImageVector> = lazy {
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = autoMirror).apply {
        paths.forEach { d ->
            addPath(
                addPathNodes(d), fill = SolidColor(Color.Black),
                strokeLineWidth = 1f, strokeLineJoin = StrokeJoin.Bevel, strokeLineMiter = 1f
            )
        }
    }.build()
}

internal val Icons.AutoMirrored.Filled.MenuBook by stageIcon(
    "AutoMirrored.Filled.MenuBook",
    "M21 5c-1.11 -.35 -2.33 -.5 -3.5 -.5c-1.95 0 -4.05 .4 -5.5 1.5c-1.45 -1.1 -3.55 -1.5 -5.5 -1.5S2.45 4.9 1 6v14.65" +
        "c0 .25 .25 .5 .5 .5c.1 0 .15 -.05 .25 -.05C3.1 20.45 5.05 20 6.5 20c1.95 0 4.05 .4 5.5 1.5" +
        "c1.35 -.85 3.8 -1.5 5.5 -1.5c1.65 0 3.35 .3 4.75 1.05c.1 .05 .15 .05 .25 .05c.25 0 .5 -.25 .5 -.5V6" +
        "C22.4 5.55 21.75 5.25 21 5zM21 18.5c-1.1 -.35 -2.3 -.5 -3.5 -.5c-1.7 0 -4.15 .65 -5.5 1.5V8" +
        "c1.35 -.85 3.8 -1.5 5.5 -1.5c1.2 0 2.4 .15 3.5 .5V18.5z",
    "M17.5 10.5c.88 0 1.73 .09 2.5 .26V9.24C19.21 9.09 18.36 9 17.5 9c-1.7 0 -3.24 .29 -4.5 .83v1.66" +
        "C14.13 10.85 15.7 10.5 17.5 10.5z",
    "M13 12.49v1.66c1.13 -.64 2.7 -.99 4.5 -.99c.88 0 1.73 .09 2.5 .26V11.9c-.79 -.15 -1.64 -.24 -2.5 -.24" +
        "C15.8 11.66 14.26 11.96 13 12.49z",
    "M17.5 14.33c-1.7 0 -3.24 .29 -4.5 .83v1.66c1.13 -.64 2.7 -.99 4.5 -.99c.88 0 1.73 .09 2.5 .26v-1.52" +
        "C19.21 14.41 18.36 14.33 17.5 14.33z",
    autoMirror = true
)

internal val Icons.AutoMirrored.Filled.Redo by stageIcon(
    "AutoMirrored.Filled.Redo",
    "M18.4 10.6C16.55 8.99 14.15 8 11.5 8c-4.65 0 -8.58 3.03 -9.96 7.22L3.9 16c1.05 -3.19 4.05 -5.5 7.6 -5.5" +
        "c1.95 0 3.73 .72 5.12 1.88L13 16h9V7l-3.6 3.6z",
    autoMirror = true
)

internal val Icons.AutoMirrored.Filled.Undo by stageIcon(
    "AutoMirrored.Filled.Undo",
    "M12.5 8c-2.65 0 -5.05 .99 -6.9 2.6L2 7v9h9l-3.62 -3.62c1.39 -1.16 3.16 -1.88 5.12 -1.88c3.54 0 6.55 2.31 7.6 5.5" +
        "l2.37 -.78C21.08 11.03 17.15 8 12.5 8z",
    autoMirror = true
)

internal val Icons.Filled.Cameraswitch by stageIcon(
    "Filled.Cameraswitch",
    "M16 7h-1l-1 -1h-4L9 7H8C6.9 7 6 7.9 6 9v6c0 1.1 .9 2 2 2h8c1.1 0 2 -.9 2 -2V9C18 7.9 17.1 7 16 7zM12 14" +
        "c-1.1 0 -2 -.9 -2 -2c0 -1.1 .9 -2 2 -2s2 .9 2 2C14 13.1 13.1 14 12 14z",
    "M8.57 .51l4.48 4.48V2.04c4.72 .47 8.48 4.23 8.95 8.95c0 0 2 0 2 0C23.34 3.02 15.49 -1.59 8.57 .51z",
    "M10.95 21.96C6.23 21.49 2.47 17.73 2 13.01c0 0 -2 0 -2 0c.66 7.97 8.51 12.58 15.43 10.48l-4.48 -4.48V21.96z"
)

internal val Icons.Filled.ChevronLeft by stageIcon(
    "Filled.ChevronLeft",
    "M15.41 7.41L14 6l-6 6l6 6l1.41 -1.41L10.83 12z"
)

internal val Icons.Filled.ChevronRight by stageIcon(
    "Filled.ChevronRight",
    "M10 6L8.59 7.41L13.17 12l-4.58 4.59L10 18l6 -6z"
)

internal val Icons.Filled.ContentPaste by stageIcon(
    "Filled.ContentPaste",
    "M19 2h-4.18C14.4 .84 13.3 0 12 0c-1.3 0 -2.4 .84 -2.82 2L5 2c-1.1 0 -2 .9 -2 2v16c0 1.1 .9 2 2 2h14" +
        "c1.1 0 2 -.9 2 -2L21 4c0 -1.1 -.9 -2 -2 -2zM12 2c.55 0 1 .45 1 1s-.45 1 -1 1s-1 -.45 -1 -1s.45 -1 1 -1zM19 20" +
        "L5 20L5 4h2v3h10L17 4h2v16z"
)

internal val Icons.Filled.ExpandLess by stageIcon(
    "Filled.ExpandLess",
    "M12 8l-6 6l1.41 1.41L12 10.83l4.59 4.58L18 14z"
)

internal val Icons.Filled.ExpandMore by stageIcon(
    "Filled.ExpandMore",
    "M16.59 8.59L12 13.17L7.41 8.59L6 10l6 6l6 -6z"
)

internal val Icons.Filled.Flag by stageIcon(
    "Filled.Flag",
    "M14.4 6L14 4H5v17h2v-7h5.6l.4 2h7V6z"
)

internal val Icons.Filled.FlashOff by stageIcon(
    "Filled.FlashOff",
    "M3.27 3L2 4.27l5 5V13h3v9l3.58 -6.14L17.73 20L19 18.73L3.27 3zM17 10h-4l4 -8H7v2.18l8.46 8.46L17 10z"
)

internal val Icons.Filled.FlashOn by stageIcon(
    "Filled.FlashOn",
    "M7 2v11h3v9l7 -12h-4l4 -8z"
)

internal val Icons.Filled.Forward10 by stageIcon(
    "Filled.Forward10",
    "M18 13c0 3.31 -2.69 6 -6 6s-6 -2.69 -6 -6s2.69 -6 6 -6v4l5 -5l-5 -5v4c-4.42 0 -8 3.58 -8 8c0 4.42 3.58 8 8 8" +
        "s8 -3.58 8 -8H18z",
    "M10.86 15.94l0 -4.27l-.09 0l-1.77 .63l0 .69l1.01 -.31l0 3.26z",
    "M12.25 13.44v.74c0 1.9 1.31 1.82 1.44 1.82c.14 0 1.44 .09 1.44 -1.82v-.74c0 -1.9 -1.31 -1.82 -1.44 -1.82" +
        "C13.55 11.62 12.25 11.53 12.25 13.44zM14.29 13.32v.97c0 .77 -.21 1.03 -.59 1.03c-.38 0 -.6 -.26 -.6 -1.03v-.97" +
        "c0 -.75 .22 -1.01 .59 -1.01C14.07 12.3 14.29 12.57 14.29 13.32z"
)

internal val Icons.Filled.Fullscreen by stageIcon(
    "Filled.Fullscreen",
    "M7 14L5 14v5h5v-2L7 17v-3zM5 10h2L7 7h3L10 5L5 5v5zM17 17h-3v2h5v-5h-2v3zM14 5v2h3v3h2L19 5h-5z"
)

internal val Icons.Filled.FullscreenExit by stageIcon(
    "Filled.FullscreenExit",
    "M5 16h3v3h2v-5L5 14v2zM8 8L5 8v2h5L10 5L8 5v3zM14 19h2v-3h3v-2h-5v5zM16 8L16 5h-2v5h5L19 8h-3z"
)

internal val Icons.Filled.GraphicEq by stageIcon(
    "Filled.GraphicEq",
    "M7 18h2L9 6L7 6v12zM11 22h2L13 2h-2v20zM3 14h2v-4L3 10v4zM15 18h2L17 6h-2v12zM19 10v4h2v-4h-2z"
)

internal val Icons.Filled.GridOn by stageIcon(
    "Filled.GridOn",
    "M20 2L4 2c-1.1 0 -2 .9 -2 2v16c0 1.1 .9 2 2 2h16c1.1 0 2 -.9 2 -2L22 4c0 -1.1 -.9 -2 -2 -2zM8 20L4 20v-4h4v4z" +
        "M8 14L4 14v-4h4v4zM8 8L4 8L4 4h4v4zM14 20h-4v-4h4v4zM14 14h-4v-4h4v4zM14 8h-4L10 4h4v4zM20 20h-4v-4h4v4zM20 14" +
        "h-4v-4h4v4zM20 8h-4L16 4h4v4z"
)

internal val Icons.Filled.LibraryMusic by stageIcon(
    "Filled.LibraryMusic",
    "M20 2L8 2c-1.1 0 -2 .9 -2 2v12c0 1.1 .9 2 2 2h12c1.1 0 2 -.9 2 -2L22 4c0 -1.1 -.9 -2 -2 -2zM18 7h-3v5.5" +
        "c0 1.38 -1.12 2.5 -2.5 2.5S10 13.88 10 12.5s1.12 -2.5 2.5 -2.5c.57 0 1.08 .19 1.5 .51L14 5h4v2zM4 6L2 6v14" +
        "c0 1.1 .9 2 2 2h14v-2L4 20L4 6z"
)

internal val Icons.Filled.HorizontalRule by stageIcon(
    "Filled.HorizontalRule",
    "M4 11h16v2H4z"
)

internal val Icons.Filled.LockOpen by stageIcon(
    "Filled.LockOpen",
    "M12 17c1.1 0 2 -.9 2 -2s-.9 -2 -2 -2s-2 .9 -2 2s.9 2 2 2zM18 8h-1L17 6c0 -2.76 -2.24 -5 -5 -5S7 3.24 7 6h1.9" +
        "c0 -1.71 1.39 -3.1 3.1 -3.1c1.71 0 3.1 1.39 3.1 3.1v2L6 8c-1.1 0 -2 .9 -2 2v10c0 1.1 .9 2 2 2h12" +
        "c1.1 0 2 -.9 2 -2L20 10c0 -1.1 -.9 -2 -2 -2zM18 20L6 20L6 10h12v10z"
)

internal val Icons.Filled.Palette by stageIcon(
    "Filled.Palette",
    "M12 2C6.49 2 2 6.49 2 12s4.49 10 10 10c1.38 0 2.5 -1.12 2.5 -2.5c0 -.61 -.23 -1.2 -.64 -1.67" +
        "c-.08 -.1 -.13 -.21 -.13 -.33c0 -.28 .22 -.5 .5 -.5H16c3.31 0 6 -2.69 6 -6C22 6.04 17.51 2 12 2zM17.5 13" +
        "c-.83 0 -1.5 -.67 -1.5 -1.5c0 -.83 .67 -1.5 1.5 -1.5s1.5 .67 1.5 1.5C19 12.33 18.33 13 17.5 13zM14.5 9" +
        "C13.67 9 13 8.33 13 7.5C13 6.67 13.67 6 14.5 6S16 6.67 16 7.5C16 8.33 15.33 9 14.5 9zM5 11.5" +
        "C5 10.67 5.67 10 6.5 10S8 10.67 8 11.5C8 12.33 7.33 13 6.5 13S5 12.33 5 11.5zM11 7.5C11 8.33 10.33 9 9.5 9" +
        "S8 8.33 8 7.5C8 6.67 8.67 6 9.5 6S11 6.67 11 7.5z"
)

internal val Icons.Filled.Pause by stageIcon(
    "Filled.Pause",
    "M6 19h4L10 5L6 5v14zM14 5v14h4L18 5h-4z"
)

internal val Icons.Filled.Repeat by stageIcon(
    "Filled.Repeat",
    "M7 7h10v3l4 -4l-4 -4v3L5 5v6h2L7 7zM17 17L7 17v-3l-4 4l4 4v-3h12v-6h-2v4z"
)

internal val Icons.Filled.Replay10 by stageIcon(
    "Filled.Replay10",
    "M11.99 5V1l-5 5l5 5V7c3.31 0 6 2.69 6 6s-2.69 6 -6 6s-6 -2.69 -6 -6h-2c0 4.42 3.58 8 8 8s8 -3.58 8 -8" +
        "S16.41 5 11.99 5z",
    "M10.89 16h-.85v-3.26l-1.01 .31v-.69l1.77 -.63h.09V16z",
    "M15.17 14.24c0 .32 -.03 .6 -.1 .82s-.17 .42 -.29 .57s-.28 .26 -.45 .33s-.37 .1 -.59 .1s-.41 -.03 -.59 -.1" +
        "s-.33 -.18 -.46 -.33s-.23 -.34 -.3 -.57s-.11 -.5 -.11 -.82V13.5c0 -.32 .03 -.6 .1 -.82s.17 -.42 .29 -.57" +
        "s.28 -.26 .45 -.33s.37 -.1 .59 -.1s.41 .03 .59 .1c.18 .07 .33 .18 .46 .33s.23 .34 .3 .57s.11 .5 .11 .82V14.24z" +
        "M14.32 13.38c0 -.19 -.01 -.35 -.04 -.48s-.07 -.23 -.12 -.31s-.11 -.14 -.19 -.17s-.16 -.05 -.25 -.05" +
        "s-.18 .02 -.25 .05s-.14 .09 -.19 .17s-.09 .18 -.12 .31s-.04 .29 -.04 .48v.97c0 .19 .01 .35 .04 .48" +
        "s.07 .24 .12 .32s.11 .14 .19 .17s.16 .05 .25 .05s.18 -.02 .25 -.05s.14 -.09 .19 -.17s.09 -.19 .11 -.32" +
        "s.04 -.29 .04 -.48V13.38z"
)

internal val Icons.Filled.SkipPrevious by stageIcon(
    "Filled.SkipPrevious",
    "M6 6h2v12L6 18zM9.5 12l8.5 6L18 6z"
)

internal val Icons.Filled.Stop by stageIcon(
    "Filled.Stop",
    "M6 6h12v12H6z"
)

internal val Icons.Filled.Theaters by stageIcon(
    "Filled.Theaters",
    "M18 3v2h-2L16 3L8 3v2L6 5L6 3L4 3v18h2v-2h2v2h8v-2h2v2h2L20 3h-2zM8 17L6 17v-2h2v2zM8 13L6 13v-2h2v2zM8 9L6 9" +
        "L6 7h2v2zM18 17h-2v-2h2v2zM18 13h-2v-2h2v2zM18 9h-2L16 7h2v2z"
)

internal val Icons.Filled.Thermostat by stageIcon(
    "Filled.Thermostat",
    "M15 13V5c0 -1.66 -1.34 -3 -3 -3S9 3.34 9 5v8c-1.21 .91 -2 2.37 -2 4c0 2.76 2.24 5 5 5s5 -2.24 5 -5" +
        "C17 15.37 16.21 13.91 15 13zM11 11V5c0 -.55 .45 -1 1 -1s1 .45 1 1v1h-1v1h1v1v1h-1v1h1v1H11z"
)

internal val Icons.Filled.Timer by stageIcon(
    "Filled.Timer",
    "M9 1h6v2h-6z",
    "M19.03 7.39l1.42 -1.42c-.43 -.51 -.9 -.99 -1.41 -1.41l-1.42 1.42C16.07 4.74 14.12 4 12 4c-4.97 0 -9 4.03 -9 9" +
        "c0 4.97 4.02 9 9 9s9 -4.03 9 -9C21 10.88 20.26 8.93 19.03 7.39zM13 14h-2V8h2V14z"
)

internal val Icons.Filled.Tune by stageIcon(
    "Filled.Tune",
    "M3 17v2h6v-2L3 17zM3 5v2h10L13 5L3 5zM13 21v-2h8v-2h-8v-2h-2v6h2zM7 9v2L3 11v2h4v2h2L9 9L7 9zM21 13v-2L11 11v2" +
        "h10zM15 9h2L17 7h4L21 5h-4L17 3h-2v6z"
)

internal val Icons.Filled.VideoLibrary by stageIcon(
    "Filled.VideoLibrary",
    "M4 6L2 6v14c0 1.1 .9 2 2 2h14v-2L4 20L4 6zM20 2L8 2c-1.1 0 -2 .9 -2 2v12c0 1.1 .9 2 2 2h12c1.1 0 2 -.9 2 -2L22 4" +
        "c0 -1.1 -.9 -2 -2 -2zM12 14.5v-9l6 4.5l-6 4.5z"
)

internal val Icons.Filled.Videocam by stageIcon(
    "Filled.Videocam",
    "M17 10.5V7c0 -.55 -.45 -1 -1 -1H4c-.55 0 -1 .45 -1 1v10c0 .55 .45 1 1 1h12c.55 0 1 -.45 1 -1v-3.5l4 4v-11l-4 4z"
)

internal val Icons.Filled.Visibility by stageIcon(
    "Filled.Visibility",
    "M12 4.5C7 4.5 2.73 7.61 1 12c1.73 4.39 6 7.5 11 7.5s9.27 -3.11 11 -7.5c-1.73 -4.39 -6 -7.5 -11 -7.5zM12 17" +
        "c-2.76 0 -5 -2.24 -5 -5s2.24 -5 5 -5s5 2.24 5 5s-2.24 5 -5 5zM12 9c-1.66 0 -3 1.34 -3 3s1.34 3 3 3s3 -1.34 3 -3" +
        "s-1.34 -3 -3 -3z"
)

internal val Icons.Filled.VisibilityOff by stageIcon(
    "Filled.VisibilityOff",
    "M12 7c2.76 0 5 2.24 5 5c0 .65 -.13 1.26 -.36 1.83l2.92 2.92c1.51 -1.26 2.7 -2.89 3.43 -4.75" +
        "c-1.73 -4.39 -6 -7.5 -11 -7.5c-1.4 0 -2.74 .25 -3.98 .7l2.16 2.16C10.74 7.13 11.35 7 12 7zM2 4.27l2.28 2.28" +
        "l.46 .46C3.08 8.3 1.78 10.02 1 12c1.73 4.39 6 7.5 11 7.5c1.55 0 3.03 -.3 4.38 -.84l.42 .42L19.73 22L21 20.73" +
        "L3.27 3L2 4.27zM7.53 9.8l1.55 1.55c-.05 .21 -.08 .43 -.08 .65c0 1.66 1.34 3 3 3c.22 0 .44 -.03 .65 -.08" +
        "l1.55 1.55c-.67 .33 -1.41 .53 -2.2 .53c-2.76 0 -5 -2.24 -5 -5c0 -.79 .2 -1.53 .53 -2.2zM11.84 9.02l3.15 3.15" +
        "l.02 -.16c0 -1.66 -1.34 -3 -3 -3l-.17 .01z"
)

internal val Icons.Outlined.DeleteOutline by stageIcon(
    "Outlined.DeleteOutline",
    "M6 19c0 1.1 .9 2 2 2h8c1.1 0 2 -.9 2 -2L18 7L6 7v12zM8 9h8v10L8 19L8 9zM15.5 4l-1 -1h-5l-1 1L5 4v2h14L19 4h-3.5z"
)
