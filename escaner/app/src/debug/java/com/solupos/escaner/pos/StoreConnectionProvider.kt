package com.solupos.escaner.pos

import com.solupos.escaner.config.StoreConfig

/** Versión de desarrollo: la tienda "demo" usa el catálogo de ejemplo, sin red. */
object StoreConnectionProvider {
    private const val DEMO_STORE = "https://demo.soluticgt.com"

    fun create(config: StoreConfig): StoreConnection =
        if (config.store.base == DEMO_STORE) DemoCatalogService()
        else PosCatalogService(config, UrlConnectionTransport())
}
