package com.solupos.escaner.pricecheck

import java.math.BigDecimal
import java.time.LocalDate

/** Lo único que la app necesita saber de un producto; nada de costos ni proveedores. */
data class PriceInfo(
    val itemId: Long,
    val itemNumber: String?,
    val name: String,
    val regularPrice: BigDecimal,
    val promoPrice: BigDecimal? = null,
    val promoStart: LocalDate? = null,
    val promoEnd: LocalDate? = null,
    /** Existencia total; null si no se conoce. */
    val quantity: BigDecimal? = null,
    /** Imagen del producto en el POS; null si no tiene. */
    val imageId: Long? = null
) {
    /** Nombre sin tabulaciones ni espacios sobrantes (la API los trae a veces). */
    val displayName: String get() = name.replace(Regex("\\s+"), " ").trim()

    /** La oferta solo cuenta si hoy está dentro de su rango; sin fechas se considera vigente. */
    fun activePromo(today: LocalDate): BigDecimal? {
        val promo = promoPrice ?: return null
        if (promo.signum() <= 0 || promo >= regularPrice) return null
        if (promoStart != null && today.isBefore(promoStart)) return null
        if (promoEnd != null && today.isAfter(promoEnd)) return null
        return promo
    }

    fun finalPrice(today: LocalDate): BigDecimal = activePromo(today) ?: regularPrice

    /** null = no se sabe; cero o negativo (se ha visto -1) = agotado. */
    val available: Boolean? get() = quantity?.let { it.signum() > 0 }
}

sealed interface LookupResult {
    data class Found(val info: PriceInfo) : LookupResult
    data object NotFound : LookupResult
    /** El código coincide con dos artículos distintos: no se muestra ningún precio. */
    data object Ambiguous : LookupResult
    data object Unrecognized : LookupResult
    /** La tienda rechazó el usuario guardado (por ejemplo, cambiaron la contraseña). */
    data object Unauthorized : LookupResult
    data object Offline : LookupResult
    data class Failure(val message: String) : LookupResult
}

/** Resultado de buscar por nombre: la lista de coincidencias o por qué no hay lista. */
sealed interface NameSearchResult {
    data class Results(val items: List<PriceInfo>) : NameSearchResult
    data object Unauthorized : NameSearchResult
    data object Offline : NameSearchResult
    data class Failure(val message: String) : NameSearchResult
}

/** Punto de unión con la tienda. Las pantallas solo conocen esta interfaz. */
interface CatalogService {
    suspend fun lookup(query: CodeQuery): LookupResult
    suspend fun searchByName(text: String): NameSearchResult
    /** Bytes de la imagen del producto, o null si no tiene o falla. Nunca bloquea el precio. */
    suspend fun image(info: PriceInfo): ByteArray?
}
