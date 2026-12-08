package com.solupos.consultor.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StoreUrlTest {
    private fun base(input: String): String {
        val r = StoreUrl.parse(input)
        assertTrue("$input debería ser válida, fue $r", r is StoreUrlResult.Valid)
        return (r as StoreUrlResult.Valid).url.base
    }

    private fun invalid(input: String) =
        assertTrue("$input debería ser inválida", StoreUrl.parse(input) is StoreUrlResult.Invalid)

    @Test fun soloElSubdominioSeCompletaConSoluticgt() =
        assertEquals("https://avitec.soluticgt.com", base("avitec"))

    @Test fun espaciosYMayusculasSeLimpian() =
        assertEquals("https://avitec.soluticgt.com", base("  Avitec \n"))

    @Test fun dominioSinEsquemaSeVuelveHttps() =
        assertEquals("https://avitec.soluticgt.com", base("avitec.soluticgt.com"))

    @Test fun barraFinalSeQuita() =
        assertEquals("https://avitec.soluticgt.com", base("https://avitec.soluticgt.com/"))

    @Test fun rutaDelPosSeQuita() =
        assertEquals("https://avitec.soluticgt.com", base("https://avitec.soluticgt.com/index.php/login"))

    @Test fun tiendaEnUnaRutaConservaLaRuta() {
        assertEquals("https://soluticgt.com/demo", base("https://soluticgt.com/demo/"))
        assertEquals("https://soluticgt.com/demo", base("soluticgt.com/demo"))
    }

    @Test fun rutaDelPosSeCortaDesdeIndexPhp() =
        assertEquals("https://soluticgt.com/demo", base("https://soluticgt.com/demo/index.php/login"))

    @Test fun otroDominioHttpsSeRespeta() =
        assertEquals("https://pos.otrodominio.com", base("https://pos.otrodominio.com"))

    @Test fun httpNoSeAcepta() = invalid("http://avitec.soluticgt.com")

    @Test fun otroEsquemaNoSeAcepta() = invalid("ftp://avitec.soluticgt.com")

    @Test fun vacioNoSeAcepta() {
        invalid("")
        invalid("   ")
    }

    @Test fun espaciosOCaracteresRarosNoSeAceptan() {
        invalid("mi tienda")
        invalid("avi_tec")
        invalid("-avitec")
    }

    @Test fun elMotivoDeHttpLoExplica() {
        val r = StoreUrl.parse("http://avitec.soluticgt.com") as StoreUrlResult.Invalid
        assertTrue(r.reason.contains("https"))
    }
}
