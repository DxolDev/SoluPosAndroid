package com.solupos.escaner.pos

import java.net.CookieHandler
import java.net.CookieManager
import java.net.CookiePolicy
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Transporte real con java.net: sin dependencias extra. HttpURLConnection
 * sigue las redirecciones (también el 302 tras el POST de login) y guarda las
 * cookies de cada salto en el CookieManager global, que es por proceso; el
 * equipo tiene una sola tienda, así que no hace falta un almacén por tienda.
 */
class UrlConnectionTransport(private val timeoutMs: Int = 15_000) : HttpTransport {
    init {
        if (CookieHandler.getDefault() !is CookieManager) {
            CookieHandler.setDefault(CookieManager(null, CookiePolicy.ACCEPT_ORIGINAL_SERVER))
        }
    }

    override fun execute(request: HttpRequest): HttpResponse {
        val connection = URL(request.url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("Accept", "application/json, text/html, image/*")
            request.form?.let { form ->
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                connection.outputStream.use { it.write(encode(form).toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status >= 400) connection.errorStream else connection.inputStream
            val bytes = stream?.use { it.readBytes() } ?: ByteArray(0)
            return HttpResponse(status, connection.url.toString(), bytes, connection.contentType)
        } finally {
            connection.disconnect()
        }
    }

    private fun encode(form: Map<String, String>): String =
        form.entries.joinToString("&") { (k, v) ->
            URLEncoder.encode(k, Charsets.UTF_8.name()) + "=" + URLEncoder.encode(v, Charsets.UTF_8.name())
        }
}
