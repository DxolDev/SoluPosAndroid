package com.solupos.escaner.pos

import com.solupos.escaner.config.StoreConfig
import com.solupos.escaner.pricecheck.CodeMatch
import com.solupos.escaner.pricecheck.CodeQuery
import com.solupos.escaner.pricecheck.LookupResolver
import com.solupos.escaner.pricecheck.LookupResult
import com.solupos.escaner.pricecheck.NameSearchResult
import com.solupos.escaner.pricecheck.PriceInfo
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.UnknownHostException

sealed interface LoginCheck {
    data object Ok : LoginCheck
    data object WrongCredentials : LoginCheck
    data object StoreNotFound : LoginCheck
    data object Offline : LoginCheck
}

private enum class PosError { Unauthorized, Offline, Unexpected }

/** Resultado de una llamada al POS, ya con el reintento de sesión resuelto. */
private sealed interface PosCall<out T> {
    data class Ok<T>(val value: T) : PosCall<T>
    data class Failed(val error: PosError) : PosCall<Nothing>
}

private const val UNEXPECTED = "Respuesta inesperada de la tienda"
private const val PARALLEL_DETAILS = 4

private fun PosError.toLookup(): LookupResult = when (this) {
    PosError.Unauthorized -> LookupResult.Unauthorized
    PosError.Offline -> LookupResult.Offline
    PosError.Unexpected -> LookupResult.Failure(UNEXPECTED)
}

private fun PosError.toName(): NameSearchResult = when (this) {
    PosError.Unauthorized -> NameSearchResult.Unauthorized
    PosError.Offline -> NameSearchResult.Offline
    PosError.Unexpected -> NameSearchResult.Failure(UNEXPECTED)
}

/**
 * Consulta la tienda con la sesión web del POS. item_search da los candidatos
 * (id, número, existencia) y get_info el nombre y los precios. No inicia
 * sesión por adelantado: si una respuesta resulta ser la página de login,
 * inicia sesión una vez con las credenciales guardadas y repite la petición.
 */
class PosCatalogService(
    private val config: StoreConfig,
    private val transport: HttpTransport,
    private val io: CoroutineDispatcher = Dispatchers.IO
) : StoreConnection {
    // Una consulta a la vez; dentro de ella, hasta 4 get_info en paralelo.
    private val mutex = Mutex()

    override suspend fun login(): LoginCheck = withContext(io) { loginBlocking() }

    override suspend fun lookup(query: CodeQuery): LookupResult = mutex.withLock {
        when (query) {
            CodeQuery.Unrecognized -> LookupResult.Unrecognized
            is CodeQuery.ById -> lookupById(query.id)
            is CodeQuery.ByNumber -> lookupByNumber(query)
        }
    }

    override suspend fun searchByName(text: String): NameSearchResult = mutex.withLock {
        val candidates = when (val c = candidates(text.trim())) {
            is PosCall.Ok -> c.value.distinctBy { it.itemId }.take(PosEndpoints.MAX_NAME_RESULTS)
            is PosCall.Failed -> return@withLock c.error.toName()
        }
        when (val d = details(candidates)) {
            is PosCall.Ok -> NameSearchResult.Results(d.value)
            is PosCall.Failed -> d.error.toName()
        }
    }

    /** Sin el mutex: la imagen se pide después del precio y no debe retrasar la siguiente consulta. */
    override suspend fun image(info: PriceInfo): ByteArray? {
        val id = info.imageId ?: return null
        return (call(PosEndpoints.imageRequest(config.store, id), PosItemParser::parseImage) as? PosCall.Ok)?.value
    }

    /** Etiqueta generada: get_info directo; la existencia sale de buscar por el nombre. */
    private suspend fun lookupById(id: Long): LookupResult {
        val info = when (val i = info(id)) {
            is PosCall.Ok -> i.value
            is PosCall.Failed -> return i.error.toLookup()
        }
        if (info !is ItemInfo.Found) return LookupResult.NotFound
        val stock = (candidates(info.info.name) as? PosCall.Ok)?.value?.firstOrNull { it.itemId == id }?.quantity
        return LookupResult.Found(info.info.copy(quantity = stock))
    }

    /** item_search con cada variante, coincidencia exacta y get_info del único artículo. */
    private suspend fun lookupByNumber(query: CodeQuery.ByNumber): LookupResult {
        val found = mutableListOf<SearchCandidate>()
        for (variant in query.variants) {
            when (val c = candidates(variant)) {
                is PosCall.Ok -> found += c.value
                is PosCall.Failed -> return c.error.toLookup()
            }
        }
        val candidate = when (val m = LookupResolver.match(query, found, SearchCandidate::itemId, SearchCandidate::itemNumber)) {
            CodeMatch.None -> return LookupResult.NotFound
            CodeMatch.Many -> return LookupResult.Ambiguous
            is CodeMatch.One -> m.item
        }
        return when (val i = info(candidate.itemId)) {
            is PosCall.Ok -> (i.value as? ItemInfo.Found)
                ?.let { LookupResult.Found(it.info.copy(quantity = candidate.quantity)) }
                ?: LookupResult.NotFound
            is PosCall.Failed -> i.error.toLookup()
        }
    }

    /** Detalle de cada candidato, en paralelo; los no encontrados o borrados se descartan. */
    private suspend fun details(candidates: List<SearchCandidate>): PosCall<List<PriceInfo>> = coroutineScope {
        val permits = Semaphore(PARALLEL_DETAILS)
        val calls = candidates.map { c -> async { permits.withPermit { c to info(c.itemId) } } }.awaitAll()
        calls.firstNotNullOfOrNull { (_, call) -> call as? PosCall.Failed }?.let { return@coroutineScope it }
        PosCall.Ok(calls.mapNotNull { (c, call) ->
            ((call as? PosCall.Ok)?.value as? ItemInfo.Found)?.info?.copy(quantity = c.quantity)
        })
    }

    private suspend fun candidates(term: String) =
        call(PosEndpoints.searchRequest(config.store, term)) { PosItemParser.parseCandidates(it.body) }

    private suspend fun info(id: Long) = call(PosEndpoints.infoRequest(config.store, id)) { PosItemParser.parseInfo(it.body) }

    private suspend fun <T : Any> call(request: HttpRequest, parse: (HttpResponse) -> T?): PosCall<T> =
        withContext(io) { callBlocking(request, parse) }

    private fun <T : Any> callBlocking(request: HttpRequest, parse: (HttpResponse) -> T?): PosCall<T> = try {
        val first = transport.execute(request)
        if (!PosEndpoints.isSessionExpired(first)) {
            parsed(first, parse)
        } else {
            when (loginBlocking()) {
                LoginCheck.Ok -> {
                    val retry = transport.execute(request)
                    if (PosEndpoints.isSessionExpired(retry)) PosCall.Failed(PosError.Unauthorized) else parsed(retry, parse)
                }
                LoginCheck.Offline -> PosCall.Failed(PosError.Offline)
                LoginCheck.WrongCredentials, LoginCheck.StoreNotFound -> PosCall.Failed(PosError.Unauthorized)
            }
        }
    } catch (e: IOException) {
        PosCall.Failed(PosError.Offline)
    }

    private fun <T : Any> parsed(response: HttpResponse, parse: (HttpResponse) -> T?): PosCall<T> =
        parse(response)?.let { PosCall.Ok(it) } ?: PosCall.Failed(PosError.Unexpected)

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
}
