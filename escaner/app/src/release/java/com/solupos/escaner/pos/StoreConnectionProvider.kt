package com.solupos.escaner.pos

import com.solupos.escaner.config.StoreConfig

/** Versión de tienda: siempre la sesión real del POS; la demo no existe. */
object StoreConnectionProvider {
    fun create(config: StoreConfig): StoreConnection = PosCatalogService(config, UrlConnectionTransport())
}
