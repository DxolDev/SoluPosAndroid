package com.solupos.escaner.pos

import com.solupos.escaner.pricecheck.CodeQuery
import com.solupos.escaner.pricecheck.LookupResolver
import com.solupos.escaner.pricecheck.LookupResult
import com.solupos.escaner.pricecheck.NameSearchResult
import com.solupos.escaner.pricecheck.PriceInfo
import kotlinx.coroutines.delay
import java.math.BigDecimal
import java.time.LocalDate

/**
 * Catálogo de ejemplo, sin red, que pasa por el mismo [LookupResolver] que la
 * tienda real. Solo existe en debug. Códigos para probar: 806 (oferta),
 * 0000000187 (id generado), 011418218703 (UPC-A agotado), 011418218700
 * (duplicado: sus dos variantes apuntan a artículos distintos), cualquier otro
 * (no encontrado). Por nombre: "maíz", "producto", "tabcin".
 */
class DemoCatalogService : StoreConnection {
    private val catalog = listOf(
        PriceInfo(1, "806", "Abrazadera con llave para bebedero campana", BigDecimal("20.00"),
            BigDecimal("15.00"), null, LocalDate.now().plusDays(9), BigDecimal("490")),
        PriceInfo(187, null, "\tMaíz amarillo  quintal ", BigDecimal("187.50"), quantity = BigDecimal("12")),
        PriceInfo(184, "011418218703", "Tabcin Gripe y Tos", BigDecimal("10.00"), quantity = BigDecimal("-1")),
        PriceInfo(5, "011418218700", "Producto repetido A", BigDecimal("5.00"), quantity = BigDecimal("3")),
        PriceInfo(6, "0011418218700", "Producto repetido B", BigDecimal("9.00"), quantity = BigDecimal("3"))
    )

    override suspend fun login(): LoginCheck = LoginCheck.Ok

    override suspend fun lookup(query: CodeQuery): LookupResult {
        delay(400)
        return LookupResolver.resolve(query, catalog)
    }

    /** La demo no tiene imágenes: la hoja se ve igual que un producto sin foto. */
    override suspend fun image(info: PriceInfo): ByteArray? = null

    override suspend fun searchByName(text: String): NameSearchResult {
        delay(400)
        val term = text.trim().lowercase()
        return NameSearchResult.Results(catalog.filter { term in it.displayName.lowercase() })
    }
}
