package com.solupos.consultor.pos

import com.solupos.consultor.config.StoreConfig
import com.solupos.consultor.pricecheck.CatalogService
import com.solupos.consultor.pricecheck.CodeQuery
import com.solupos.consultor.pricecheck.LookupResolver
import com.solupos.consultor.pricecheck.LookupResult
import com.solupos.consultor.pricecheck.NameSearchResult
import com.solupos.consultor.pricecheck.PriceInfo
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.UnknownHostException

sealed interface LoginCheck {
    data object Ok : LoginCheck
    data object WrongCredentials : LoginCheck
    data object StoreNotFound : LoginCheck
    data object Offline : LoginCheck
}

/**
 * Consulta la tienda con la sesión web del POS. No inicia sesión por
 * adelantado: si una respuesta resulta ser la página de login, inicia sesión
 * una vez con las credenciales guardadas y repite la petición.
 */
class PosCatalogService(
    private val config: StoreConfig,
    private val transport: HttpTransport,
    private val io: CoroutineDispatcher = Dispatchers.IO
) : CatalogService {
    // Una consulta a la vez: comparten la cookie de sesión y un reinicio de sesión.
    private val mutex = Mutex()

    suspend fun login(): LoginCheck = withContext(io) { loginBlocking() }

    override suspend fun lookup(query: CodeQuery): LookupResult {
        if (query is CodeQuery.Unrecognized) return LookupResult.Unrecognized
        val candidates = mutableListOf<PriceInfo>()
        for (term in PosEndpoints.searchTerms(query)) {
            when (val r = search(term)) {
                is NameSearchResult.Results -> candidates += r.items
                NameSearchResult.Unauthorized -> return LookupResult.Unauthorized
                NameSearchResult.Offline -> return LookupResult.Offline
                is NameSearchResult.Failure -> return LookupResult.Failure(r.message)
            }
        }
        return LookupResolver.resolve(query, candidates)
    }

    override suspend fun searchByName(text: String): NameSearchResult = search(text.trim())

    private suspend fun search(term: String): NameSearchResult = mutex.withLock {
        withContext(io) { searchBlocking(term) }
    }

    private fun searchBlocking(term: String): NameSearchResult {
        val request = PosEndpoints.searchRequest(config.store, term)
        return try {
            val first = transport.execute(request)
            if (!PosEndpoints.isLoginPage(first)) return parse(first)
            when (loginBlocking()) {
                LoginCheck.Ok -> Unit
                LoginCheck.Offline -> return NameSearchResult.Offline
                LoginCheck.WrongCredentials, LoginCheck.StoreNotFound -> return NameSearchResult.Unauthorized
            }
            val retry = transport.execute(request)
            if (PosEndpoints.isLoginPage(retry)) NameSearchResult.Unauthorized else parse(retry)
        } catch (e: IOException) {
            NameSearchResult.Offline
        }
    }

    private fun loginBlocking(): LoginCheck = try {
        val response = transport.execute(PosEndpoints.loginRequest(config.store, config.username, config.password))
        when {
            PosEndpoints.isMissingStore(response) -> LoginCheck.StoreNotFound
            PosEndpoints.loginAccepted(response) -> LoginCheck.Ok
            else -> LoginCheck.WrongCredentials
        }
    } catch (e: UnknownHostException) {
        // Sin DNS no se distingue "no existe" de "sin internet"; el mensaje menciona ambos.
        LoginCheck.StoreNotFound
    } catch (e: IOException) {
        LoginCheck.Offline
    }

    private fun parse(response: HttpResponse): NameSearchResult =
        PosItemParser.parse(response.body)?.let { NameSearchResult.Results(it) }
            ?: NameSearchResult.Failure("Respuesta inesperada de la tienda")
}
