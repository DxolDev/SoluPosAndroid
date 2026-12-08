package com.solupos.consultor.pricecheck

/** Qué hacer con el texto que se envía desde el buscador. */
sealed interface SearchRequest {
    data class ByCode(val query: CodeQuery) : SearchRequest
    data class ByName(val text: String) : SearchRequest
    data object Empty : SearchRequest
}

object SearchInput {
    /**
     * Solo dígitos = código (lo interpreta [CodeInterpreter], que puede
     * decir que no es reconocible); cualquier otra cosa = nombre.
     */
    fun decide(text: String): SearchRequest {
        val clean = text.trim()
        return when {
            clean.isEmpty() -> SearchRequest.Empty
            clean.all { it in '0'..'9' } -> SearchRequest.ByCode(CodeInterpreter.interpret(clean))
            else -> SearchRequest.ByName(clean)
        }
    }
}
