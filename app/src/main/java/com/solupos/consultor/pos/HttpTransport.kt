package com.solupos.consultor.pos

import java.io.IOException

/** Petición al POS. Con [form] se envía como POST form-urlencoded; sin él, GET. */
data class HttpRequest(val url: String, val form: Map<String, String>? = null)

/** Respuesta ya seguida por las redirecciones: [finalUrl] es la última dirección visitada. */
data class HttpResponse(val status: Int, val finalUrl: String, val body: String)

/**
 * Transporte HTTP que conserva las cookies entre llamadas. Se inyecta para
 * poder probar la sesión sin red. Los errores de red se lanzan como [IOException].
 */
fun interface HttpTransport {
    @Throws(IOException::class)
    fun execute(request: HttpRequest): HttpResponse
}
