package com.solupos.consultor.pricecheck

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchInputTest {
    @Test fun numeroSeBuscaPorCodigo() =
        assertEquals(SearchRequest.ByCode(CodeQuery.ByNumber(listOf("806"))), SearchInput.decide("806"))

    @Test fun etiquetaGeneradaSeBuscaPorId() =
        assertEquals(SearchRequest.ByCode(CodeQuery.ById(187)), SearchInput.decide(" 0000000187 "))

    @Test fun numeroSinFormatoDeCodigoEsCodigoNoReconocido() =
        assertEquals(SearchRequest.ByCode(CodeQuery.Unrecognized), SearchInput.decide("1234567890123456"))

    @Test fun textoConLetrasSeBuscaPorNombre() =
        assertEquals(SearchRequest.ByName("maíz amarillo"), SearchInput.decide("  maíz amarillo "))

    @Test fun letrasYNumerosEsNombre() =
        assertEquals(SearchRequest.ByName("Tabcin 500"), SearchInput.decide("Tabcin 500"))

    @Test fun vacioNoBusca() {
        assertEquals(SearchRequest.Empty, SearchInput.decide(""))
        assertEquals(SearchRequest.Empty, SearchInput.decide("   "))
    }
}
