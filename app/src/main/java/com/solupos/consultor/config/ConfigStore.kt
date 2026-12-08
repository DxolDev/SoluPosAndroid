package com.solupos.consultor.config

import android.content.Context
import com.solupos.consultor.security.CredentialStore

/**
 * Configuración del equipo. La dirección y el usuario van en preferencias; la
 * contraseña, cifrada en [CredentialStore]. Si falta cualquiera de las tres,
 * no hay configuración y se vuelve a la pantalla inicial.
 */
class ConfigStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val credentials = CredentialStore(context)

    fun load(): StoreConfig? {
        val store = (StoreUrl.parse(prefs.getString(KEY_URL, null).orEmpty()) as? StoreUrlResult.Valid)?.url
            ?: return null
        val username = prefs.getString(KEY_USERNAME, null) ?: return null
        val password = credentials.password() ?: return null
        return StoreConfig(store, username, password)
    }

    fun save(config: StoreConfig) {
        credentials.setPassword(config.password)
        prefs.edit()
            .putString(KEY_URL, config.store.base)
            .putString(KEY_USERNAME, config.username)
            .apply()
    }

    var kioskMode: Boolean
        get() = prefs.getBoolean(KEY_KIOSK, false)
        set(value) = prefs.edit().putBoolean(KEY_KIOSK, value).apply()

    fun clear() {
        credentials.clear()
        prefs.edit().clear().apply()
    }

    private companion object {
        const val PREFS = "store_config"
        const val KEY_URL = "store_url"
        const val KEY_USERNAME = "username"
        const val KEY_KIOSK = "kiosk_mode"
    }
}
