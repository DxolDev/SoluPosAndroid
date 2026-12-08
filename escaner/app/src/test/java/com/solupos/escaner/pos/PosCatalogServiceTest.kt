package com.solupos.escaner.pos

import com.solupos.escaner.config.StoreConfig
import com.solupos.escaner.config.StoreUrl
import com.solupos.escaner.config.StoreUrlResult
import com.solupos.escaner.pricecheck.CodeQuery
import com.solupos.escaner.pricecheck.LookupResult
import com.solupos.escaner.pricecheck.NameSearchResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.math.BigDecimal
import java.net.SocketTimeoutException
import java.net.URLDecoder
import java.net.UnknownHostException

private const val BASE = "https://soluticgt.com/demo"
private val loginPage = HttpResponse(200, "$BASE/index.php/login?continue=x", "<form id=\"loginform\"></form>")
private val home = HttpResponse(200, "$BASE/index.php/home/index/1", "<h1>Inicio</h1>")

private fun json(body: String) = HttpResponse(200, "$BASE/index.php/items/x", body)

/** Fila de item_search con la forma real (label no se lee). */
private fun row(id: Long, number: String?, qty: String?) =
    """{"value":"$id","label":"no se lee - Q1.00","item_number":${number?.let { "\"$it\"" }},"quantity":${qty?.let { "\"$it\"" }}}"""

private fun search(vararg rows: String) = json(rows.joinToString(",", "[", "]"))

/** Respuesta de get_info con la forma real, incluido cost_price que debe ignorarse. */
private fun info(id: Long, name: String, number: String? = null, price: String = "210.0000000000", deleted: String = "0") =
    json("""{"item_id":"$id","name":"$name","item_number":${number?.let { "\"$it\"" }},"unit_price":"$price",
        "cost_price":"1.00","promo_price":null,"start_date":null,"end_date":null,"deleted":"$deleted"}""")

/**
 * Transporte falso que responde según la ruta. Cada lista se consume en orden y
 * el último paso se repite. Anota las peticiones (puede llamarse en paralelo).
 */
private class FakeTransport(
    private val search: Map<String, List<Any>> = emptyMap(),
    private val info: Map<Long, List<Any>> = emptyMap(),
    private val login: List<Any> = listOf(home),
    private val image: Map<Long, List<Any>> = emptyMap()
) : HttpTransport {
    private val served = mutableMapOf<String, Int>()
    val requests = mutableListOf<HttpRequest>()

    @Synchronized
    override fun execute(request: HttpRequest): HttpResponse {
        requests += request
        val (key, steps) = when {
            request.form != null -> "login" to login
            "get_info/" in request.url -> request.url.substringAfterLast('/').let { "info:$it" to info[it.toLong()] }
            "view_cacheable/" in request.url -> request.url.substringAfterLast('/').let { "image:$it" to image[it.toLong()] }
            else -> term(request).let { "search:$it" to search[it] }
        }
        steps ?: error("Petición no esperada: ${request.url}")
        val index = served.getOrDefault(key, 0)
        served[key] = index + 1
        return when (val step = steps[minOf(index, steps.lastIndex)]) {
            is HttpResponse -> step
            is IOException -> throw step
            else -> error("Paso inválido: $step")
        }
    }

    @get:Synchronized
    val kinds get() = requests.map {
        when {
            it.form != null -> "login"
            "get_info/" in it.url -> "info"
            "view_cacheable/" in it.url -> "image"
            else -> "search"
        }
    }

    @get:Synchronized
    val searchedTerms get() = requests.filter { "item_search" in it.url }.map(::term)

    private fun term(request: HttpRequest) = URLDecoder.decode(request.url.substringAfter("term="), "UTF-8")
}

private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
private val imageOk = HttpResponse(200, "$BASE/index.php/app_files/view_cacheable/18", jpeg, "image/jpeg")
private val unauthorized = HttpResponse(401, "$BASE/index.php/app_files/view_cacheable/18", ByteArray(0), null)

class PosCatalogServiceTest {
    private val config = StoreConfig((StoreUrl.parse("soluticgt.com/demo") as StoreUrlResult.Valid).url, "caja1", "s3cr3t")

    private fun service(t: FakeTransport) = PosCatalogService(config, t)

    // --- Sesión ---
    @Test fun conSesionValidaNoVuelveAIniciarSesion() = runBlocking {
        val t = FakeTransport(search = mapOf("maiz" to listOf(search(row(187, null, "2360")))),
            info = mapOf(187L to listOf(info(187, "Maiz"))))
        val r = service(t).searchByName("maiz") as NameSearchResult.Results
        assertEquals(listOf("search", "info"), t.kinds)
        assertEquals(BigDecimal("210.0000000000"), r.items.single().regularPrice)
        assertEquals(BigDecimal("2360"), r.items.single().quantity)
    }

    @Test fun sesionCaducadaIniciaSesionYReintentaUnaVez() = runBlocking {
        val t = FakeTransport(search = mapOf("maiz" to listOf(loginPage, search(row(187, null, "1")))),
            info = mapOf(187L to listOf(info(187, "Maiz"))))
        assertTrue(service(t).searchByName("maiz") is NameSearchResult.Results)
        assertEquals(listOf("search", "login", "search", "info"), t.kinds)
        assertEquals(mapOf("username" to "caja1", "password" to "s3cr3t"), t.requests[1].form)
        assertEquals("$BASE/index.php/login", t.requests[1].url)
    }

    @Test fun sesionCaducadaEnElDetalleTambienReintenta() = runBlocking {
        val t = FakeTransport(search = mapOf("maiz" to listOf(search(row(187, null, "1")))),
            info = mapOf(187L to listOf(loginPage, info(187, "Maiz"))))
        assertTrue(service(t).searchByName("maiz") is NameSearchResult.Results)
        assertEquals(listOf("search", "info", "login", "info"), t.kinds)
    }

    @Test fun siElNuevoLoginFallaEsNoAutorizado() = runBlocking {
        val t = FakeTransport(search = mapOf("maiz" to listOf(loginPage)), login = listOf(loginPage))
        assertEquals(NameSearchResult.Unauthorized, service(t).searchByName("maiz"))
        assertEquals(listOf("search", "login"), t.kinds)
    }

    @Test fun soloSeReintentaUnaVez() = runBlocking {
        val t = FakeTransport(search = mapOf("maiz" to listOf(loginPage)))
        assertEquals(NameSearchResult.Unauthorized, service(t).searchByName("maiz"))
        assertEquals(listOf("search", "login", "search"), t.kinds)
    }

    @Test fun errorDeRedEsSinConexion() = runBlocking {
        listOf(IOException("red"), SocketTimeoutException(), UnknownHostException()).forEach { e ->
            assertEquals(NameSearchResult.Offline, service(FakeTransport(search = mapOf("x" to listOf(e)))).searchByName("x"))
        }
    }

    @Test fun sinRedAlReiniciarSesionEsSinConexion() = runBlocking {
        val t = FakeTransport(search = mapOf("x" to listOf(loginPage)), login = listOf(IOException()))
        assertEquals(NameSearchResult.Offline, service(t).searchByName("x"))
    }

    @Test fun respuestaQueNoEsJsonNiLoginEsFalla() = runBlocking {
        val unexpected = NameSearchResult.Failure("Respuesta inesperada de la tienda")
        assertEquals(unexpected, service(FakeTransport(search = mapOf("x" to listOf(json("<html>500</html>"))))).searchByName("x"))
        val t = FakeTransport(search = mapOf("x" to listOf(search(row(1, null, "1")))), info = mapOf(1L to listOf(json("<html>"))))
        assertEquals(unexpected, service(t).searchByName("x"))
    }

    // --- Por nombre ---
    @Test fun porNombreConsultaComoMaximo15() = runBlocking {
        val ids = (1L..20L)
        val t = FakeTransport(search = mapOf("tornillo" to listOf(search(*ids.map { row(it, null, "5") }.toTypedArray()))),
            info = ids.associateWith { listOf(info(it, "Tornillo $it")) })
        val r = service(t).searchByName("tornillo") as NameSearchResult.Results
        assertEquals((1L..15L).toList(), r.items.map { it.itemId })
        assertEquals(15, t.kinds.count { it == "info" })
    }

    @Test fun porNombreDescartaNoEncontradosYBorrados() = runBlocking {
        val t = FakeTransport(search = mapOf("x" to listOf(search(row(1, null, "1"), row(2, null, "1"), row(3, null, "1"), row(1, null, "1")))),
            info = mapOf(1L to listOf(info(1, "Bueno")), 2L to listOf(info(2, "")), 3L to listOf(info(3, "Viejo", deleted = "1"))))
        val r = service(t).searchByName("x") as NameSearchResult.Results
        assertEquals(listOf(1L), r.items.map { it.itemId })
        assertEquals(3, t.kinds.count { it == "info" })
    }

    // --- Por número ---
    @Test fun coincidenciaPorSubcadenaSeFiltraExacto() = runBlocking {
        // Real: el término "806" devolvió el artículo 76 porque su número contiene 806.
        val t = FakeTransport(search = mapOf("806" to listOf(search(row(76, "076174928068", "100"), row(1, "806", "490")))),
            info = mapOf(1L to listOf(info(1, "Abrazadera", number = "806", price = "20.00"))))
        val r = service(t).lookup(CodeQuery.ByNumber(listOf("806")))
        assertTrue(r is LookupResult.Found && r.info.itemId == 1L && r.info.quantity == BigDecimal("490"))
        assertEquals(listOf("search", "info"), t.kinds)
    }

    @Test fun seBuscaCadaVariante() = runBlocking {
        val t = FakeTransport(search = mapOf("0806" to listOf(search()), "806" to listOf(search(row(1, "806", "1")))),
            info = mapOf(1L to listOf(info(1, "Abrazadera", number = "806"))))
        assertTrue(service(t).lookup(CodeQuery.ByNumber(listOf("0806", "806"))) is LookupResult.Found)
        assertEquals(listOf("0806", "806"), t.searchedTerms)
    }

    @Test fun dosArticulosConElCodigoEsAmbiguoSinConsultarDetalle() = runBlocking {
        val t = FakeTransport(search = mapOf(
            "011418218700" to listOf(search(row(5, "011418218700", "1"))),
            "0011418218700" to listOf(search(row(6, "0011418218700", "1")))))
        assertEquals(LookupResult.Ambiguous, service(t).lookup(CodeQuery.ByNumber(listOf("011418218700", "0011418218700"))))
        assertEquals(0, t.kinds.count { it == "info" })
    }

    @Test fun sinCoincidenciaExactaEsNoEncontrado() = runBlocking {
        val t = FakeTransport(search = mapOf("80" to listOf(search(row(1, "806", "1")))))
        assertEquals(LookupResult.NotFound, service(t).lookup(CodeQuery.ByNumber(listOf("80"))))
        assertEquals(listOf("search"), t.kinds)
    }

    @Test fun coincidenciaBorradaEsNoEncontrado() = runBlocking {
        val t = FakeTransport(search = mapOf("806" to listOf(search(row(1, "806", "1")))),
            info = mapOf(1L to listOf(info(1, "Abrazadera", deleted = "1"))))
        assertEquals(LookupResult.NotFound, service(t).lookup(CodeQuery.ByNumber(listOf("806"))))
    }

    // --- Por id generado ---
    @Test fun idGeneradoUsaGetInfoYLaExistenciaDeItemSearch() = runBlocking {
        val t = FakeTransport(info = mapOf(187L to listOf(info(187, "Maiz"))),
            search = mapOf("Maiz" to listOf(search(row(1870, null, "9"), row(187, null, "2360")))))
        val r = service(t).lookup(CodeQuery.ById(187))
        assertTrue(r is LookupResult.Found && r.info.quantity == BigDecimal("2360"))
        assertEquals(listOf("info", "search"), t.kinds)
        assertTrue(t.requests[0].url.endsWith("/demo/index.php/items/get_info/187"))
    }

    @Test fun idQueNoApareceEnLaBusquedaTieneExistenciaDesconocida() = runBlocking {
        val t = FakeTransport(info = mapOf(187L to listOf(info(187, "Maiz"))), search = mapOf("Maiz" to listOf(search())))
        val r = service(t).lookup(CodeQuery.ById(187)) as LookupResult.Found
        assertNull(r.info.available)
    }

    @Test fun idInexistenteEsNoEncontrado() = runBlocking {
        val t = FakeTransport(info = mapOf(999L to listOf(info(0, ""))))
        assertEquals(LookupResult.NotFound, service(t).lookup(CodeQuery.ById(999)))
        assertEquals(listOf("info"), t.kinds)
    }

    @Test fun codigoConSesionRechazadaEsNoAutorizado() = runBlocking {
        val t = FakeTransport(search = mapOf("806" to listOf(loginPage)), login = listOf(loginPage))
        assertEquals(LookupResult.Unauthorized, service(t).lookup(CodeQuery.ByNumber(listOf("806"))))
    }

    @Test fun codigoSinRedEsSinConexion() = runBlocking {
        assertEquals(LookupResult.Offline, service(FakeTransport(info = mapOf(1L to listOf(IOException())))).lookup(CodeQuery.ById(1)))
    }

    @Test fun codigoNoReconocidoNoConsulta() = runBlocking {
        val t = FakeTransport()
        assertEquals(LookupResult.Unrecognized, service(t).lookup(CodeQuery.Unrecognized))
        assertEquals(emptyList<HttpRequest>(), t.requests)
    }

    // --- Imagen ---
    private val withImage = com.solupos.escaner.pricecheck.PriceInfo(112, null, "Con foto", BigDecimal.ONE, imageId = 18)

    @Test fun imagenConSesionValida() = runBlocking {
        val t = FakeTransport(image = mapOf(18L to listOf(imageOk)))
        assertTrue(jpeg.contentEquals(service(t).image(withImage)))
        assertEquals(listOf("image"), t.kinds)
    }

    @Test fun imagen401IniciaSesionYReintentaUnaVez() = runBlocking {
        val t = FakeTransport(image = mapOf(18L to listOf(unauthorized, imageOk)))
        assertTrue(jpeg.contentEquals(service(t).image(withImage)))
        assertEquals(listOf("image", "login", "image"), t.kinds)
    }

    @Test fun imagen401DosVecesEsNull() = runBlocking {
        val t = FakeTransport(image = mapOf(18L to listOf(unauthorized)))
        assertNull(service(t).image(withImage))
        assertEquals(listOf("image", "login", "image"), t.kinds)
    }

    @Test fun imagenInexistente405EsNull() = runBlocking {
        val t = FakeTransport(image = mapOf(18L to listOf(HttpResponse(405, "$BASE/x", "<html>405</html>"))))
        assertNull(service(t).image(withImage))
    }

    @Test fun imagenQueNoEsImagenEsNull() = runBlocking {
        assertNull(service(FakeTransport(image = mapOf(18L to listOf(json("<html></html>"))))).image(withImage))
    }

    @Test fun imagenSinRedEsNull() = runBlocking {
        assertNull(service(FakeTransport(image = mapOf(18L to listOf(IOException())))).image(withImage))
    }

    @Test fun sinImagenNoConsulta() = runBlocking {
        val t = FakeTransport()
        assertNull(service(t).image(withImage.copy(imageId = null)))
        assertEquals(emptyList<HttpRequest>(), t.requests)
    }

    // --- Probar login (configuración inicial) ---
    @Test fun loginCorrecto() = runBlocking { assertEquals(LoginCheck.Ok, service(FakeTransport()).login()) }

    @Test fun loginConCredencialesMalas() = runBlocking {
        assertEquals(LoginCheck.WrongCredentials, service(FakeTransport(login = listOf(loginPage))).login())
    }

    @Test fun tiendaInexistente() = runBlocking {
        assertEquals(LoginCheck.StoreNotFound, service(FakeTransport(login = listOf(UnknownHostException()))).login())
        assertEquals(LoginCheck.StoreNotFound,
            service(FakeTransport(login = listOf(HttpResponse(404, "$BASE/index.php/login", "Not found")))).login())
    }

    @Test fun loginSinInternet() = runBlocking {
        assertEquals(LoginCheck.Offline, service(FakeTransport(login = listOf(SocketTimeoutException()))).login())
    }

    @Test fun laConfiguracionNoMuestraLaContrasena() =
        assertTrue("s3cr3t" !in config.toString())
}
