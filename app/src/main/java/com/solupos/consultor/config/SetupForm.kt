package com.solupos.consultor.config

import com.solupos.consultor.security.PinCrypto

sealed interface FormCheck<out T> {
    data class Ok<T>(val value: T) : FormCheck<T>
    data class Error(val message: String) : FormCheck<Nothing>
}

/** Valida lo que escribe el encargado en Configuración inicial y Ajustes. */
object SetupForm {
    /** La contraseña no se recorta: puede tener espacios a propósito. */
    fun store(url: String, username: String, password: String): FormCheck<StoreConfig> {
        val store = when (val parsed = StoreUrl.parse(url)) {
            is StoreUrlResult.Valid -> parsed.url
            is StoreUrlResult.Invalid -> return FormCheck.Error(parsed.reason)
        }
        val user = username.trim()
        if (user.isEmpty()) return FormCheck.Error("Escriba el usuario del POS")
        if (password.isEmpty()) return FormCheck.Error("Escriba la contraseña del POS")
        return FormCheck.Ok(StoreConfig(store, user, password))
    }

    /** Mensaje de error del PIN nuevo, o null si está bien. */
    fun pinError(pin: String, confirm: String): String? = when {
        !PinCrypto.isValidFormat(pin) -> "El PIN debe tener de ${PinCrypto.MIN_LENGTH} a ${PinCrypto.MAX_LENGTH} dígitos"
        pin != confirm -> "Los PIN no coinciden"
        else -> null
    }
}
