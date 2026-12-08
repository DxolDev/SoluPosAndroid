package com.solupos.consultor.pos

import com.solupos.consultor.config.StoreConfig

/** Versión de tienda: siempre la sesión real del POS; la demo no existe. */
object StoreConnectionProvider {
    fun create(config: StoreConfig): StoreConnection = PosCatalogService(config, UrlConnectionTransport())
}
