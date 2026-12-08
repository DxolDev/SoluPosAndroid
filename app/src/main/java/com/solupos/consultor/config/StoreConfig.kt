package com.solupos.consultor.config

/** Configuración del equipo: una sola tienda con el usuario del POS. */
data class StoreConfig(val store: StoreUrl, val username: String, val password: String) {
    /** Nunca imprimir la contraseña, ni en logs ni en errores. */
    override fun toString() = "StoreConfig(store=${store.base}, username=$username, password=***)"
}
