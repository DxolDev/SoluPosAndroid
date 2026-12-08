package com.solupos.consultor.pos

import com.solupos.consultor.config.StoreUrl
import com.solupos.consultor.config.StoreUrlResult
import com.solupos.consultor.pricecheck.CodeQuery
import com.solupos.consultor.pricecheck.PriceInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class PosProtocolTest {
    private val store = (StoreUrl.parse("avitec") as StoreUrlResult.Valid).url

    // --- Peticiones ---
    @Test fun loginEsPostConUsuarioYContrasena() {
        val r = PosEndpoints.loginRequest(store, "caja1", "s3cr3t")
        assertEquals("https://avitec.soluticgt.com/index.php/login", r.url)
        assertEquals(mapOf("username" to "caja1", "password" to "s3cr3t"), r.form)
    }

    @Test fun busquedaEsGetConElTerminoCodificado() {
        val r = PosEndpoints.searchRequest(store, "maíz amarillo")
        assertEquals("https://avitec.soluticgt.com/index.php/items/item_search?term=ma%C3%ADz+amarillo", r.url)
        assertNull(r.form)
    }

    @Test fun lasRutasConservanLaRutaDeLaTienda() {
        val demo = (StoreUrl.parse("soluticgt.com/demo") as StoreUrlResult.Valid).url
        assertEquals("https://soluticgt.com/demo/index.php/login", PosEndpoints.loginRequest(demo, "u", "p").url)
        assertEquals("https://soluticgt.com/demo/index.php/items/item_search?term=806",
            PosEndpoints.searchRequest(demo, "806").url)
        assertTrue(PosEndpoints.isLoginPage(HttpResponse(200,
            "https://soluticgt.com/demo/index.php/login?continue=items%2Fitem_search", "<html></html>")))
    }

    @Test fun terminosPorCodigo() {
        assertEquals(listOf("187"), PosEndpoints.searchTerms(CodeQuery.ById(187)))
        assertEquals(listOf("011418218703", "0011418218703"),
            PosEndpoints.searchTerms(CodeQuery.ByNumber(listOf("011418218703", "0011418218703"))))
        assertEquals(emptyList<String>(), PosEndpoints.searchTerms(CodeQuery.Unrecognized))
    }

    // --- Sesión caducada ---
    @Test fun redireccionAlLoginEsSesionCaducada() = assertTrue(
        PosEndpoints.isLoginPage(HttpResponse(200, "https://avitec.soluticgt.com/index.php/login", "<html></html>"))
    )

    @Test fun formularioDeLoginEsSesionCaducada() = assertTrue(
        PosEndpoints.isLoginPage(HttpResponse(200, "https://avitec.soluticgt.com/index.php/items/item_search",
            "<form id=\"loginform\" method=\"post\">"))
    )

    @Test fun respuestaJsonNoEsLogin() = assertFalse(
        PosEndpoints.isLoginPage(HttpResponse(200, "https://avitec.soluticgt.com/index.php/items/item_search?term=x", "[]"))
    )

    @Test fun laPaginaDeInicioNoEsLogin() = assertFalse(
        PosEndpoints.isLoginPage(HttpResponse(200, "https://avitec.soluticgt.com/index.php/home", "<h1>Bienvenido</h1>"))
    )

    // --- Parser ---
    @Test fun articuloCompleto() = assertEquals(
        listOf(PriceInfo(806, "806", "Abrazadera", BigDecimal("20.00"), BigDecimal("15.00"),
            LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), BigDecimal("490"))),
        PosItemParser.parse("""[{"item_id":"806","name":"Abrazadera","item_number":"806","unit_price":"20.00",
            "promo_price":"15.00","start_date":"2026-12-01","end_date":"2026-12-31 00:00:00","quantity":"490"}]""")
    )

    @Test fun camposAlternativos() = assertEquals(
        listOf(PriceInfo(7, null, "Maíz", BigDecimal("187.5"))),
        PosItemParser.parse("""[{"value":7,"label":"Maíz","price":187.5}]""")
    )

    @Test fun idSimple() =
        assertEquals(9L, PosItemParser.parse("""[{"id":"9","name":"X","price":"1"}]""")!!.single().itemId)

    @Test fun sinIdNombreOPrecioSeDescarta() = assertEquals(
        listOf(1L),
        PosItemParser.parse("""[
            {"item_id":1,"name":"Bueno","unit_price":"5"},
            {"name":"Sin id","unit_price":"5"},
            {"item_id":2,"unit_price":"5"},
            {"item_id":3,"name":"Sin precio"},
            {"item_id":4,"name":"Precio raro","unit_price":"abc"},
            {"item_id":5,"name":"   ","unit_price":"5"},
            "no soy un objeto"
        ]""")!!.map { it.itemId }
    )

    @Test fun existenciaNegativaEsAgotado() =
        assertEquals(false, PosItemParser.parse("""[{"item_id":1,"name":"X","unit_price":"1","quantity":"-1"}]""")!!
            .single().available)

    @Test fun sinExistenciaNoSeSabe() =
        assertNull(PosItemParser.parse("""[{"item_id":1,"name":"X","unit_price":"1"}]""")!!.single().available)

    @Test fun ofertaYFechasVaciasSeIgnoran() {
        val item = PosItemParser.parse("""[{"item_id":1,"name":"X","unit_price":"1","item_number":"",
            "promo_price":null,"start_date":"0000-00-00","end_date":""}]""")!!.single()
        assertNull(item.itemNumber)
        assertNull(item.promoPrice)
        assertNull(item.promoStart)
        assertNull(item.promoEnd)
    }

    @Test fun listaVaciaEsValida() = assertEquals(emptyList<PriceInfo>(), PosItemParser.parse("[]"))

    @Test fun htmlNoEsUnaLista() = assertNull(PosItemParser.parse("<html>Error</html>"))

    @Test fun objetoNoEsUnaLista() = assertNull(PosItemParser.parse("""{"error":"x"}"""))
}
