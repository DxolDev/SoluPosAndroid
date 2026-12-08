package com.solupos.consultor.pos

// POR VERIFICAR con un usuario real
//
// Todo lo que la app supone sobre la web del POS vive en este archivo: rutas,
// nombres de campos, cómo se reconoce la página de login y cómo se leen los
// artículos. Son hipótesis (no hay usuario de prueba); si el POS responde
// distinto, solo se cambia este archivo y sus pruebas (PosProtocolTest).

import com.solupos.consultor.config.StoreUrl
import com.solupos.consultor.pricecheck.CodeQuery
import com.solupos.consultor.pricecheck.PriceInfo
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.math.BigDecimal
import java.net.URI
import java.net.URLEncoder
import java.time.LocalDate
import java.time.format.DateTimeParseException

object PosEndpoints {
    private const val LOGIN_PATH = "/index.php/login"
    private const val SEARCH_PATH = "/index.php/items/item_search"
    private const val LOGIN_FORM_MARKER = "id=\"loginform\""

    fun loginRequest(store: StoreUrl, username: String, password: String) = HttpRequest(
        url = store.base + LOGIN_PATH,
        form = mapOf("username" to username, "password" to password)
    )

    fun searchRequest(store: StoreUrl, term: String) = HttpRequest(
        url = store.base + SEARCH_PATH + "?term=" + URLEncoder.encode(term, Charsets.UTF_8.name())
    )

    /**
     * El POS no responde 401: cuando la sesión no vale redirige al login o
     * devuelve su HTML. Tras iniciar sesión, la misma prueba dice si falló.
     */
    fun isLoginPage(response: HttpResponse): Boolean {
        val path = runCatching { URI(response.finalUrl).path }.getOrNull().orEmpty()
        return path.endsWith(LOGIN_PATH) || response.body.contains(LOGIN_FORM_MARKER)
    }

    /** Tras enviar usuario y contraseña: éxito si la página final ya no trae el formulario de login. */
    fun loginAccepted(response: HttpResponse): Boolean =
        response.status in 200..299 && !response.body.contains(LOGIN_FORM_MARKER)

    /** La dirección responde pero ahí no hay un POS. */
    fun isMissingStore(response: HttpResponse): Boolean = response.status == 404

    /** Términos con que se busca un código; los candidatos pasan luego por LookupResolver. */
    fun searchTerms(query: CodeQuery): List<String> = when (query) {
        is CodeQuery.ById -> listOf(query.id.toString())
        is CodeQuery.ByNumber -> query.variants
        CodeQuery.Unrecognized -> emptyList()
    }
}

/**
 * Lee la respuesta de búsqueda una sola vez, en la frontera. Es tolerante con
 * los nombres de campo; un elemento sin id, nombre o precio se descarta.
 * Devuelve null si la respuesta no es un arreglo JSON.
 */
object PosItemParser {
    private val ID_KEYS = listOf("item_id", "value", "id")
    private val NAME_KEYS = listOf("name", "label")
    private val PRICE_KEYS = listOf("unit_price", "price")
    private const val NUMBER_KEY = "item_number"
    private const val PROMO_PRICE_KEY = "promo_price"
    private const val PROMO_START_KEY = "start_date"
    private const val PROMO_END_KEY = "end_date"
    private const val QUANTITY_KEY = "quantity"

    fun parse(body: String): List<PriceInfo>? {
        val array = try {
            JSONArray(body.trim())
        } catch (e: JSONException) {
            return null
        }
        return (0 until array.length()).mapNotNull { i -> (array.opt(i) as? JSONObject)?.let(::item) }
    }

    private fun item(json: JSONObject): PriceInfo? {
        val id = ID_KEYS.firstNotNullOfOrNull { json.text(it)?.toLongOrNull() } ?: return null
        val name = NAME_KEYS.firstNotNullOfOrNull { json.text(it) } ?: return null
        val price = PRICE_KEYS.firstNotNullOfOrNull { json.decimal(it) } ?: return null
        return PriceInfo(
            itemId = id,
            itemNumber = json.text(NUMBER_KEY),
            name = name,
            regularPrice = price,
            promoPrice = json.decimal(PROMO_PRICE_KEY),
            promoStart = json.date(PROMO_START_KEY),
            promoEnd = json.date(PROMO_END_KEY),
            quantity = json.decimal(QUANTITY_KEY)
        )
    }

    /** Texto no vacío del campo, venga como texto o como número. */
    private fun JSONObject.text(key: String): String? {
        val value = opt(key)
        if (value == null || value == JSONObject.NULL) return null
        return value.toString().trim().ifEmpty { null }
    }

    private fun JSONObject.decimal(key: String): BigDecimal? = text(key)?.toBigDecimalOrNull()

    /** Acepta `2026-12-31` y `2026-12-31 00:00:00`; `0000-00-00` y vacío son "sin fecha". */
    private fun JSONObject.date(key: String): LocalDate? {
        val day = text(key)?.take(10) ?: return null
        return try {
            LocalDate.parse(day)
        } catch (e: DateTimeParseException) {
            null
        }
    }
}
