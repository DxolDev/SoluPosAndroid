package com.solupos.escaner.pricecheck

import kotlin.math.min
import kotlin.math.roundToInt

data class PixelSize(val width: Int, val height: Int)

/**
 * Tamaños para mostrar la imagen del producto sin guardar en memoria la foto
 * completa (en la demo, 1200x815). Funciones puras; la pantalla decodifica.
 */
object ImageSizing {
    /** Tamaño final dentro de [box], con la misma proporción y sin agrandar. */
    fun fit(image: PixelSize, box: PixelSize): PixelSize {
        if (image.width <= 0 || image.height <= 0) return image
        val scale = min(1.0, min(box.width.toDouble() / image.width, box.height.toDouble() / image.height))
        return PixelSize((image.width * scale).roundToInt(), (image.height * scale).roundToInt())
    }

    /**
     * `inSampleSize` de BitmapFactory: la mayor potencia de dos con la que la
     * imagen leída aún cubre el tamaño final; el resto se reduce al escalar.
     */
    fun sampleSize(image: PixelSize, box: PixelSize): Int {
        val target = fit(image, box)
        if (target.width <= 0 || target.height <= 0) return 1
        var sample = 1
        while (image.width / (sample * 2) >= target.width && image.height / (sample * 2) >= target.height) {
            sample *= 2
        }
        return sample
    }
}
