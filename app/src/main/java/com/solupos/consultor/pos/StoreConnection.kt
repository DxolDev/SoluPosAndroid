package com.solupos.consultor.pos

import com.solupos.consultor.pricecheck.CatalogService

/** Catálogo de una tienda más la prueba de login de "Probar y guardar". */
interface StoreConnection : CatalogService {
    suspend fun login(): LoginCheck
}
