package com.solupos.consultor.pos

import com.solupos.consultor.config.StoreConfig
import com.solupos.consultor.config.StoreUrl
import com.solupos.consultor.config.StoreUrlResult
import com.solupos.consultor.pricecheck.CodeQuery
import com.solupos.consultor.pricecheck.LookupResult
import com.solupos.consultor.pricecheck.NameSearchResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Responde en orden lo que se le programe y anota cada petición. */
private class FakeTransport(vararg steps: Any) : HttpTransport {
    private val pending = ArrayDeque(steps.toList())
    val requests = mutableListOf<HttpRequest>()

    override fun execute(request: HttpRequest): HttpResponse {
        requests += request
        return when (val step = pending.removeFirstOrNull() ?: error("Petición no esperada: ${request.url}")) {
            is HttpResponse -> step
            is IOException -> throw step
            else -> error("Paso inválido: $step")
        }
    }

    /** "login" o "search", para leer las secuencias en las pruebas. */
    val kinds get() = requests.map { if (it.form != null) "login" else "search" }
}

class PosCatalogServiceTest {
    private val base = "https://avitec.soluticgt.com"
    private val config = StoreConfig((StoreUrl.parse("avitec") as StoreUrlResult.Valid).url, "caja1", "s3cr3t")

    private fun json(body: String) = HttpResponse(200, "$base/index.php/items/item_search?term=x", body)
    private val loginPage = HttpResponse(200, "$base/index.php/login", "<form id=\"loginform\"></form>")
    private val home = HttpResponse(200, "$base/index.php/home", "<h1>Inicio</h1>")
    private val maiz = """[{"item_id":187,"name":"Maíz","item_number":"806","unit_price":"187.50"}]"""

    private fun service(t: FakeTransport) = PosCatalogService(config, t)

    // --- Búsqueda y sesión ---
    @Test fun conSesionValidaNoVuelveAIniciarSesion() = runBlocking {
        val t = FakeTransport(json(maiz))
        val r = service(t).searchByName("maíz")
        assertEquals(listOf(187L), (r as NameSearchResult.Results).items.map { it.itemId })
        assertEquals(listOf("search"), t.kinds)
    }

    @Test fun sesionCaducadaIniciaSesionYReintentaUnaVez() = runBlocking {
        val t = FakeTransport(loginPage, home, json(maiz))
        val r = service(t).searchByName("maíz")
        assertTrue(r is NameSearchResult.Results)
        assertEquals(listOf("search", "login", "search"), t.kinds)
        assertEquals(mapOf("username" to "caja1", "password" to "s3cr3t"), t.requests[1].form)
    }

    @Test fun siElNuevoLoginFallaEsNoAutorizado() = runBlocking {
        val t = FakeTransport(loginPage, loginPage)
        assertEquals(NameSearchResult.Unauthorized, service(t).searchByName("maíz"))
        assertEquals(listOf("search", "login"), t.kinds)
    }

    @Test fun soloSeReintentaUnaVez() = runBlocking {
        val t = FakeTransport(loginPage, home, loginPage)
        assertEquals(NameSearchResult.Unauthorized, service(t).searchByName("maíz"))
        assertEquals(listOf("search", "login", "search"), t.kinds)
    }

    @Test fun errorDeRedEsSinConexion() = runBlocking {
        assertEquals(NameSearchResult.Offline, service(FakeTransport(IOException("red"))).searchByName("x"))
        assertEquals(NameSearchResult.Offline, service(FakeTransport(SocketTimeoutException())).searchByName("x"))
        assertEquals(NameSearchResult.Offline, service(FakeTransport(UnknownHostException())).searchByName("x"))
    }

    @Test fun sinRedAlReiniciarSesionEsSinConexion() = runBlocking {
        assertEquals(NameSearchResult.Offline, service(FakeTransport(loginPage, IOException())).searchByName("x"))
    }

    @Test fun respuestaQueNoEsJsonNiLoginEsFalla() = runBlocking {
        assertEquals(NameSearchResult.Failure("Respuesta inesperada de la tienda"),
            service(FakeTransport(json("<html>Error 500</html>"))).searchByName("x"))
    }

    // --- Por código ---
    @Test fun codigoBuscaCadaVarianteYResuelveExacto() = runBlocking {
        val t = FakeTransport(json("[]"), json(maiz))
        val r = service(t).lookup(CodeQuery.ByNumber(listOf("0806", "806")))
        assertTrue(r is LookupResult.Found && r.info.itemId == 187L)
        assertTrue(t.requests[0].url.endsWith("term=0806"))
        assertTrue(t.requests[1].url.endsWith("term=806"))
    }

    @Test fun idGeneradoSeBuscaSinCeros() = runBlocking {
        val t = FakeTransport(json(maiz))
        val r = service(t).lookup(CodeQuery.ById(187))
        assertTrue(r is LookupResult.Found)
        assertTrue(t.requests.single().url.endsWith("term=187"))
    }

    @Test fun coincidenciaParcialNoEsEncontrado() = runBlocking {
        assertEquals(LookupResult.NotFound, service(FakeTransport(json(maiz))).lookup(CodeQuery.ByNumber(listOf("80"))))
    }

    @Test fun codigoConSesionRechazadaEsNoAutorizado() = runBlocking {
        assertEquals(LookupResult.Unauthorized,
            service(FakeTransport(loginPage, loginPage)).lookup(CodeQuery.ByNumber(listOf("806"))))
    }

    @Test fun codigoSinRedEsSinConexion() = runBlocking {
        assertEquals(LookupResult.Offline, service(FakeTransport(IOException())).lookup(CodeQuery.ById(1)))
    }

    @Test fun codigoNoReconocidoNoConsulta() = runBlocking {
        val t = FakeTransport()
        assertEquals(LookupResult.Unrecognized, service(t).lookup(CodeQuery.Unrecognized))
        assertEquals(emptyList<HttpRequest>(), t.requests)
    }

    // --- Probar login (configuración inicial) ---
    @Test fun loginCorrecto() = runBlocking { assertEquals(LoginCheck.Ok, service(FakeTransport(home)).login()) }

    @Test fun loginConCredencialesMalas() = runBlocking {
        assertEquals(LoginCheck.WrongCredentials, service(FakeTransport(loginPage)).login())
    }

    @Test fun tiendaInexistente() = runBlocking {
        assertEquals(LoginCheck.StoreNotFound, service(FakeTransport(UnknownHostException())).login())
        assertEquals(LoginCheck.StoreNotFound,
            service(FakeTransport(HttpResponse(404, "$base/index.php/login", "Not found"))).login())
    }

    @Test fun loginSinInternet() = runBlocking {
        assertEquals(LoginCheck.Offline, service(FakeTransport(SocketTimeoutException())).login())
    }

    @Test fun laConfiguracionNoMuestraLaContrasena() =
        assertTrue("s3cr3t" !in config.toString())
}
