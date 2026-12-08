package com.solupos.escaner.pos

import java.io.IOException

/** Petición al POS. Con [form] se envía como POST form-urlencoded; sin él, GET. */
data class HttpRequest(val url: String, val form: Map<String, String>? = null)

/**
 * Respuesta ya seguida por las redirecciones: [finalUrl] es la última dirección
 * visitada. Guarda los bytes tal cual (las imágenes no son texto) y el
 * content-type para saber qué llegó.
 */
class HttpResponse(val status: Int, val finalUrl: String, val bytes: ByteArray, val contentType: String?) {
    /** Respuesta de texto (HTML o JSON), como las de las pruebas. */
    constructor(status: Int, finalUrl: String, body: String, contentType: String? = "text/html") :
        this(status, finalUrl, body.toByteArray(Charsets.UTF_8), contentType)

    val body: String by lazy { String(bytes, Charsets.UTF_8) }
}

/**
 * Transporte HTTP que conserva las cookies entre llamadas. Se inyecta para
 * poder probar la sesión sin red. Los errores de red se lanzan como [IOException].
 */
fun interface HttpTransport {
    @Throws(IOException::class)
    fun execute(request: HttpRequest): HttpResponse
}
