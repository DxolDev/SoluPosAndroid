package com.solupos.escaner.pos

import com.solupos.escaner.pricecheck.CatalogService

/** Catálogo de una tienda más la prueba de login de "Probar y guardar". */
interface StoreConnection : CatalogService {
    suspend fun login(): LoginCheck
}
