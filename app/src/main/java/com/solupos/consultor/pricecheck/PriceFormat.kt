package com.solupos.consultor.pricecheck

import java.math.BigDecimal
import java.time.ZoneId
import java.util.Locale

/** Las ofertas se evalúan en hora de Guatemala, sin importar la zona del equipo. */
val GuatemalaZone: ZoneId = ZoneId.of("America/Guatemala")

fun formatQuetzales(value: BigDecimal): String = "Q" + String.format(Locale.US, "%,.2f", value)

data class LookupMessage(val title: String, val detail: String?)

/**
 * Texto para los resultados que no son un precio. Lo lee el cliente, así que
 * no lleva jerga técnica ni el código; ante cualquier problema se le pide ayuda
 * al personal.
 */
fun LookupResult.message(): LookupMessage? = when (this) {
    is LookupResult.Found -> null
    LookupResult.NotFound, LookupResult.Ambiguous ->
        LookupMessage("No encontramos este producto", "Pida ayuda a un vendedor")
    LookupResult.Unrecognized -> LookupMessage("No pudimos leer el código", "Intente de nuevo")
    LookupResult.Unauthorized -> LookupMessage("Consultador no disponible", "Pida ayuda al personal")
    LookupResult.Offline -> LookupMessage("Sin conexión", "Intente de nuevo en unos segundos")
    is LookupResult.Failure -> LookupMessage("No se pudo consultar", "Intente de nuevo")
}
