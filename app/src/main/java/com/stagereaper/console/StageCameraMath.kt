package com.stagereaper.console

/** v7.8c-ui — contas de orientação da câmera, sem Android, para o teste JVM alcançar. */
internal object StageCameraMath {
    /** Quanto a imagem do sensor gira (horário) para ficar de pé na tela: a mesma conta da orientação do arquivo gravado. */
    fun uprightDegrees(sensorOrientation: Int, displayDegrees: Int, isFront: Boolean): Int =
        if (isFront) (sensorOrientation + displayDegrees) % 360 else (sensorOrientation - displayDegrees + 360) % 360

    /** `Display.rotation` (0..3) em graus. */
    fun displayDegrees(rotation: Int?): Int = ((rotation ?: 0) and 3) * 90

    /** Toque no visor (0..1) → ponto no sensor (0..1). A frontal aparece espelhada na tela. */
    fun tapToSensor(x: Float, y: Float, sensorOrientation: Int, displayDegrees: Int, isFront: Boolean): Pair<Float, Float> {
        val adjX = if (isFront) 1f - x else x
        return when (uprightDegrees(sensorOrientation, displayDegrees, isFront)) {
            90 -> Pair(y, 1f - adjX)
            270 -> Pair(1f - y, adjX)
            180 -> Pair(1f - adjX, 1f - y)
            else -> Pair(adjX, y)
        }
    }
}
