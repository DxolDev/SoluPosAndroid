package com.solupos.escaner.pricecheck

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageSizingTest {
    // Caja típica: ancho de la hoja en un teléfono x 180 dp a densidad 2.625.
    private val box = PixelSize(1000, 473)

    @Test fun seAjustaAlAltoConservandoLaProporcion() =
        assertEquals(PixelSize(696, 473), ImageSizing.fit(PixelSize(1200, 815), box))

    @Test fun unaImagenAnchaSeAjustaAlAncho() =
        assertEquals(PixelSize(1000, 250), ImageSizing.fit(PixelSize(4000, 1000), box))

    @Test fun unaImagenPequenaNoSeAgranda() =
        assertEquals(PixelSize(100, 50), ImageSizing.fit(PixelSize(100, 50), box))

    @Test fun laMuestraEsLaMayorPotenciaDeDosQueSigueCubriendoLaCaja() =
        assertEquals(4, ImageSizing.sampleSize(PixelSize(4000, 3000), box))

    @Test fun laFotoDeLaDemoSeLeeCompletaYLuegoSeReduce() =
        // 1200x815 a la mitad (600x407) ya no cubre 696x473: se lee entera y se escala después.
        assertEquals(1, ImageSizing.sampleSize(PixelSize(1200, 815), box))

    @Test fun medidasInvalidasNoReducen() {
        assertEquals(1, ImageSizing.sampleSize(PixelSize(-1, -1), box))
        assertEquals(PixelSize(0, 0), ImageSizing.fit(PixelSize(0, 0), box))
    }
}
