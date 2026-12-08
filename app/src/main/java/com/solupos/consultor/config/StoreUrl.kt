package com.solupos.consultor.config

/** URL base de una tienda ya validada: siempre https, con su ruta si la tiene y sin barra final. */
@JvmInline
value class StoreUrl private constructor(val base: String) {
    companion object {
        private const val DEFAULT_DOMAIN = "soluticgt.com"
        private const val HTTPS = "https://"
        private const val POS_ENTRY = "/index.php"
        private val PATH = Regex("^(/[A-Za-z0-9._~-]+)*$")
        private val HOST = Regex("^[a-z0-9]([a-z0-9-]*[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]*[a-z0-9])?)*$")

        /**
         * Acepta lo que escribe el encargado: solo el subdominio (`avitec`),
         * el dominio con o sin esquema y con o sin ruta (`soluticgt.com/demo`),
         * incluso copiado con la ruta del POS: se corta desde `/index.php`.
         * La ruta se conserva tal cual; solo el dominio pasa a minúsculas.
         * Solo se acepta https.
         */
        fun parse(input: String): StoreUrlResult {
            val text = input.trim()
            if (text.isEmpty()) return StoreUrlResult.Invalid("Escriba el nombre o la dirección de la tienda")

            if ("://" in text && !text.lowercase().startsWith(HTTPS)) {
                return StoreUrlResult.Invalid("Solo se aceptan direcciones https")
            }
            val address = text.drop(if (text.lowercase().startsWith(HTTPS)) HTTPS.length else 0)
                .substringBefore(POS_ENTRY)
                .trimEnd('/')
            val host = address.substringBefore('/').lowercase()
            val path = address.drop(host.length)
            if (!HOST.matches(host) || !PATH.matches(path)) {
                return StoreUrlResult.Invalid("La dirección de la tienda no es válida")
            }

            val fullHost = if ('.' in host) host else "$host.$DEFAULT_DOMAIN"
            return StoreUrlResult.Valid(StoreUrl(HTTPS + fullHost + path))
        }
    }
}

sealed interface StoreUrlResult {
    data class Valid(val url: StoreUrl) : StoreUrlResult
    data class Invalid(val reason: String) : StoreUrlResult
}
