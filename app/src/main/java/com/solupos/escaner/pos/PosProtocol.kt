package com.solupos.escaner.pos

// Verificado contra soluticgt.com/demo el 2026-12-08
//
// Todo lo que la app sabe de la web del POS ("PHP Point Of Sale", cookie de
// sesión `phppos`, sin CSRF) vive en este archivo: rutas, nombres de campos,
// cómo se reconoce la página de login y cómo se leen las respuestas.
//
// - Login: POST {base}/index.php/login (username, password). Éxito: 303 a
//   {base}/index.php/home/index/1 y la página final sin id="loginform".
//   Fallo: 200 con la página de login.
// - Sin sesión, cualquier ruta responde 307 a {base}/index.php/login?continue=...
// - GET {base}/index.php/items/item_search?term=X: arreglo JSON (aunque el
//   content-type diga text/html) de {"value": item_id, "label": "...",
//   "quantity": existencia, "item_number": número o null, ...}. Coincide por
//   subcadena, por eso los códigos se filtran exacto con LookupResolver.
//   `label` mezcla número, nombre y precio: NO se lee.
// - GET {base}/index.php/items/get_info/{id}: objeto JSON (~84 campos). Se
//   leen item_id, name, item_number, unit_price, promo_price, start_date,
//   end_date, deleted, main_image_id e image_id. No trae existencia. Trae cost_price, que se ignora.
//   Un id inexistente responde 200 con name "". La imagen es main_image_id o,
//   si falta, image_id (texto, p. ej. "18", o null).
// - GET {base}/index.php/app_files/view_cacheable/{image_id}: 200 image/jpeg.
//   Requiere sesión: sin cookie responde 401 con cuerpo vacío; un id
//   inexistente responde 405 text/html.

import com.solupos.escaner.config.StoreUrl
import com.solupos.escaner.pricecheck.PriceInfo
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

    private const val INFO_PATH = "/index.php/items/get_info/"

    fun infoRequest(store: StoreUrl, itemId: Long) = HttpRequest(url = store.base + INFO_PATH + itemId)

    private const val IMAGE_PATH = "/index.php/app_files/view_cacheable/"

    fun imageRequest(store: StoreUrl, imageId: Long) = HttpRequest(url = store.base + IMAGE_PATH + imageId)

    /**
     * Sesión caducada: el POS redirige al login o devuelve su HTML; las
     * imágenes responden 401 con cuerpo vacío.
     */
    fun isSessionExpired(response: HttpResponse): Boolean {
        val path = runCatching { URI(response.finalUrl).path }.getOrNull().orEmpty()
        return response.status == 401 || path.endsWith(LOGIN_PATH) || response.body.contains(LOGIN_FORM_MARKER)
    }

    /** Tras enviar usuario y contraseña: éxito si la página final ya no trae el formulario de login. */
    fun loginAccepted(response: HttpResponse): Boolean =
        response.status in 200..299 && !response.body.contains(LOGIN_FORM_MARKER)

    /** La dirección responde pero ahí no hay un POS. */
    fun isMissingStore(response: HttpResponse): Boolean = response.status == 404

    /** Por nombre se consulta el detalle de, como máximo, esta cantidad de candidatos. */
    const val MAX_NAME_RESULTS = 15
}

/**
 * Lee las respuestas del POS una sola vez, en la frontera. Devuelve null si la
 * respuesta no tiene la forma esperada (por ejemplo, HTML de error).
 */
object PosItemParser {
    // item_search
    private const val CANDIDATE_ID_KEY = "value"
    private const val QUANTITY_KEY = "quantity"

    // get_info
    private const val ID_KEY = "item_id"
    private const val NAME_KEY = "name"
    private const val PRICE_KEY = "unit_price"
    private const val PROMO_PRICE_KEY = "promo_price"
    private const val PROMO_START_KEY = "start_date"
    private const val PROMO_END_KEY = "end_date"
    private const val DELETED_KEY = "deleted"
    private const val DELETED = "1"
    private val IMAGE_KEYS = listOf("main_image_id", "image_id")

    // ambos
    private const val NUMBER_KEY = "item_number"

    /** Candidatos de item_search; un elemento sin id se descarta. */
    fun parseCandidates(body: String): List<SearchCandidate>? {
        val array = try {
            JSONArray(body.trim())
        } catch (e: JSONException) {
            return null
        }
        return (0 until array.length()).mapNotNull { i ->
            val json = array.opt(i) as? JSONObject ?: return@mapNotNull null
            val id = json.text(CANDIDATE_ID_KEY)?.toLongOrNull() ?: return@mapNotNull null
            SearchCandidate(id, json.text(NUMBER_KEY), json.decimal(QUANTITY_KEY))
        }
    }

    /** Detalle de get_info, sin existencia. Sin nombre, sin precio o borrado = no encontrado. */
    fun parseInfo(body: String): ItemInfo? {
        val json = try {
            JSONObject(body.trim())
        } catch (e: JSONException) {
            return null
        }
        if (json.text(DELETED_KEY) == DELETED) return ItemInfo.Missing
        val id = json.text(ID_KEY)?.toLongOrNull() ?: return ItemInfo.Missing
        val name = json.text(NAME_KEY) ?: return ItemInfo.Missing
        val price = json.decimal(PRICE_KEY) ?: return ItemInfo.Missing
        return ItemInfo.Found(
            PriceInfo(
                itemId = id,
                itemNumber = json.text(NUMBER_KEY),
                name = name,
                regularPrice = price,
                promoPrice = json.decimal(PROMO_PRICE_KEY),
                promoStart = json.date(PROMO_START_KEY),
                promoEnd = json.date(PROMO_END_KEY),
                imageId = IMAGE_KEYS.firstNotNullOfOrNull { json.text(it)?.toLongOrNull() }
            )
        )
    }

    /** Bytes de la imagen solo si la respuesta es 2xx con content-type de imagen. Decodificarla es cosa de la pantalla. */
    fun parseImage(response: HttpResponse): ByteArray? =
        response.bytes.takeIf {
            response.status in 200..299 && response.contentType.orEmpty().startsWith("image/") && it.isNotEmpty()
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

/** Lo que se usa de item_search: el id, el número para resolver códigos y la existencia. */
data class SearchCandidate(val itemId: Long, val itemNumber: String?, val quantity: BigDecimal?)

/** Resultado de get_info: el artículo sin existencia, o que no existe (o está borrado). */
sealed interface ItemInfo {
    data class Found(val info: PriceInfo) : ItemInfo
    data object Missing : ItemInfo
}
