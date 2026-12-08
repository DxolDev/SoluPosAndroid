package com.solupos.consultor.pricecheck

/** Cuántos candidatos coinciden exacto con un código. */
sealed interface CodeMatch<out T> {
    data object None : CodeMatch<Nothing>
    data class One<T>(val item: T) : CodeMatch<T>
    /** Dos artículos distintos: no se muestra ningún precio. */
    data object Many : CodeMatch<Nothing>
}

/**
 * Decide qué artículo corresponde a un código entre los resultados que devolvió
 * la búsqueda. La búsqueda del POS coincide por subcadena y con nombres, por eso
 * se exige igualdad exacta. Ante la duda se prefiere no mostrar precio a
 * mostrar uno equivocado.
 */
object LookupResolver {
    /** Sirve para cualquier forma de candidato que tenga id y número. */
    fun <T> match(query: CodeQuery, candidates: List<T>, id: (T) -> Long, number: (T) -> String?): CodeMatch<T> {
        val matches = when (query) {
            is CodeQuery.ById -> candidates.filter { id(it) == query.id }
            is CodeQuery.ByNumber -> candidates.filter { number(it) in query.variants }
            CodeQuery.Unrecognized -> emptyList()
        }.distinctBy(id)

        return when (matches.size) {
            0 -> CodeMatch.None
            1 -> CodeMatch.One(matches.single())
            else -> CodeMatch.Many
        }
    }

    fun resolve(query: CodeQuery, candidates: List<PriceInfo>): LookupResult {
        if (query is CodeQuery.Unrecognized) return LookupResult.Unrecognized
        return when (val m = match(query, candidates, PriceInfo::itemId, PriceInfo::itemNumber)) {
            CodeMatch.None -> LookupResult.NotFound
            is CodeMatch.One -> LookupResult.Found(m.item)
            CodeMatch.Many -> LookupResult.Ambiguous
        }
    }
}
