package com.solupos.consultor.config

/** URL base de una tienda ya validada: siempre https y sin barra final. */
@JvmInline
value class StoreUrl private constructor(val base: String) {
    companion object {
        private const val DEFAULT_DOMAIN = "soluticgt.com"
        private const val HTTPS = "https://"
        private val HOST = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)*$")

        /**
         * Acepta lo que escribe el encargado: solo el subdominio (`avitec`),
         * el dominio sin esquema o la URL completa, incluso copiada con la
         * ruta del POS (`/index.php/login`); la ruta se descarta porque el POS
         * vive en la raíz del dominio. Solo se acepta https.
         */
        fun parse(input: String): StoreUrlResult {
            val text = input.trim().lowercase()
            if (text.isEmpty()) return StoreUrlResult.Invalid("Escriba el nombre o la dirección de la tienda")

            val schemeEnd = text.indexOf("://")
            if (schemeEnd >= 0 && !text.startsWith(HTTPS)) {
                return StoreUrlResult.Invalid("Solo se aceptan direcciones https")
            }
            val withoutScheme = text.removePrefix(HTTPS)
            val host = withoutScheme.substringBefore('/')
            if (!HOST.matches(host)) return StoreUrlResult.Invalid("La dirección de la tienda no es válida")

            val fullHost = if ('.' in host) host else "$host.$DEFAULT_DOMAIN"
            return StoreUrlResult.Valid(StoreUrl(HTTPS + fullHost))
        }
    }
}

sealed interface StoreUrlResult {
    data class Valid(val url: StoreUrl) : StoreUrlResult
    data class Invalid(val reason: String) : StoreUrlResult
}
