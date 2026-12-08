package com.solupos.escaner.pos

import com.solupos.escaner.config.StoreUrl
import com.solupos.escaner.config.StoreUrlResult
import com.solupos.escaner.pricecheck.PriceInfo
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
        assertTrue(PosEndpoints.isSessionExpired(HttpResponse(200,
            "https://soluticgt.com/demo/index.php/login?continue=items%2Fitem_search", "<html></html>")))
    }

    // --- Sesión caducada ---
    @Test fun redireccionAlLoginEsSesionCaducada() = assertTrue(
        PosEndpoints.isSessionExpired(HttpResponse(200, "https://avitec.soluticgt.com/index.php/login", "<html></html>"))
    )

    @Test fun formularioDeLoginEsSesionCaducada() = assertTrue(
        PosEndpoints.isSessionExpired(HttpResponse(200, "https://avitec.soluticgt.com/index.php/items/item_search",
            "<form id=\"loginform\" method=\"post\">"))
    )

    @Test fun respuesta401EsSesionCaducada() = assertTrue(
        PosEndpoints.isSessionExpired(HttpResponse(401, "https://avitec.soluticgt.com/index.php/app_files/view_cacheable/18", ""))
    )

    @Test fun respuestaJsonNoEsLogin() = assertFalse(
        PosEndpoints.isSessionExpired(HttpResponse(200, "https://avitec.soluticgt.com/index.php/items/item_search?term=x", "[]"))
    )

    @Test fun laPaginaDeInicioNoEsLogin() = assertFalse(
        PosEndpoints.isSessionExpired(HttpResponse(200, "https://avitec.soluticgt.com/index.php/home", "<h1>Bienvenido</h1>"))
    )

    @Test fun detalleUsaGetInfoConElId() =
        assertEquals("https://avitec.soluticgt.com/index.php/items/get_info/187", PosEndpoints.infoRequest(store, 187).url)

    // --- item_search (respuesta real de soluticgt.com/demo) ---
    private val searchFixture = """[
        {"value":"76","label":"076174928068 (JUEGO DE HERRAMIENTAS ... STANLEY) - Q410.00","image":"x.png",
         "category":"VEHICULOS","quantity":"100","item_number":"076174928068"},
        {"value":"187","label":"Maiz (maiz) - Q210.00","quantity":"2360","item_number":null}
    ]"""

    @Test fun candidatosDeItemSearch() = assertEquals(
        listOf(
            SearchCandidate(76, "076174928068", BigDecimal("100")),
            SearchCandidate(187, null, BigDecimal("2360"))
        ),
        PosItemParser.parseCandidates(searchFixture)
    )

    @Test fun candidatoSinIdSeDescartaYSinExistenciaNoSeSabe() = assertEquals(
        listOf(SearchCandidate(9, null, null)),
        PosItemParser.parseCandidates("""[{"label":"sin id"},{"value":"9","item_number":""},"texto"]""")
    )

    @Test fun existenciaNegativaSeConserva() =
        assertEquals(BigDecimal("-1"), PosItemParser.parseCandidates("""[{"value":"1","quantity":"-1"}]""")!!.single().quantity)

    @Test fun busquedaVaciaEsValida() = assertEquals(emptyList<SearchCandidate>(), PosItemParser.parseCandidates("[]"))

    @Test fun busquedaQueNoEsListaEsNull() {
        assertNull(PosItemParser.parseCandidates("<html>Error</html>"))
        assertNull(PosItemParser.parseCandidates("""{"error":"x"}"""))
    }

    // --- get_info ---
    private fun info(fields: String) = """{"item_id":"187","name":"Maiz","item_number":null,"unit_price":"210.0000000000",
        "cost_price":"150.0000000000","promo_price":null,"start_date":null,"end_date":null,"deleted":"0"$fields}"""

    @Test fun detalleDeGetInfoSinCosto() = assertEquals(
        ItemInfo.Found(PriceInfo(187, null, "Maiz", BigDecimal("210.0000000000"))),
        PosItemParser.parseInfo(info(""))
    )

    @Test fun detalleConOferta() {
        val found = PosItemParser.parseInfo("""{"item_id":"1","name":"Abrazadera","item_number":"806",
            "unit_price":"20.00","cost_price":"9","promo_price":"15.00","start_date":"2026-12-01",
            "end_date":"2026-12-31 00:00:00","deleted":"0"}""") as ItemInfo.Found
        assertEquals(PriceInfo(1, "806", "Abrazadera", BigDecimal("20.00"), BigDecimal("15.00"),
            LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31)), found.info)
    }

    @Test fun nombreVacioEsNoEncontrado() =
        assertEquals(ItemInfo.Missing, PosItemParser.parseInfo("""{"item_id":"","name":"","unit_price":"","deleted":"0"}"""))

    @Test fun borradoEsNoEncontrado() = assertEquals(ItemInfo.Missing, PosItemParser.parseInfo(info("").replace("\"deleted\":\"0\"", "\"deleted\":\"1\"")))

    @Test fun sinPrecioEsNoEncontrado() =
        assertEquals(ItemInfo.Missing, PosItemParser.parseInfo("""{"item_id":"5","name":"X","unit_price":null,"deleted":"0"}"""))

    @Test fun ofertaYFechasVaciasSeIgnoran() {
        val found = PosItemParser.parseInfo(info("").replace("\"start_date\":null", "\"start_date\":\"0000-00-00\"")
            .replace("\"promo_price\":null", "\"promo_price\":\"\"")) as ItemInfo.Found
        assertNull(found.info.promoPrice)
        assertNull(found.info.promoStart)
    }

    @Test fun detalleQueNoEsObjetoEsNull() {
        assertNull(PosItemParser.parseInfo("<html>Error</html>"))
        assertNull(PosItemParser.parseInfo("[]"))
    }

    // --- Imagen ---
    @Test fun imagenUsaViewCacheable() =
        assertEquals("https://avitec.soluticgt.com/index.php/app_files/view_cacheable/18",
            PosEndpoints.imageRequest(store, 18).url)

    @Test fun imagenPrincipalTienePrioridad() =
        assertEquals(18L, (PosItemParser.parseInfo(info(",\"main_image_id\":\"18\",\"image_id\":\"7\"")) as ItemInfo.Found).info.imageId)

    @Test fun sinImagenPrincipalSeUsaImageId() =
        assertEquals(7L, (PosItemParser.parseInfo(info(",\"main_image_id\":null,\"image_id\":\"7\"")) as ItemInfo.Found).info.imageId)

    @Test fun sinImagenEsNull() {
        assertNull((PosItemParser.parseInfo(info(",\"main_image_id\":null,\"image_id\":null")) as ItemInfo.Found).info.imageId)
        assertNull((PosItemParser.parseInfo(info(",\"main_image_id\":\"\"")) as ItemInfo.Found).info.imageId)
    }
}
