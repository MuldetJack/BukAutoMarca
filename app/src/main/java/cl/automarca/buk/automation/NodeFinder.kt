package cl.automarca.buk.automation

import kotlinx.coroutines.delay

class NodeFinder(
    private val source: TreeSource,
    private val intervaloMs: Long = 300,
) {
    suspend fun esperarPorId(viewId: String, timeoutMs: Long): NodeRef? =
        esperar(timeoutMs) { nodo -> nodo.viewId == viewId }

    suspend fun esperarPorTexto(texto: String, timeoutMs: Long): NodeRef? =
        esperar(timeoutMs) { nodo -> nodo.texto == texto }

    private suspend fun esperar(timeoutMs: Long, criterio: (NodeRef) -> Boolean): NodeRef? {
        var transcurrido = 0L
        while (true) {
            source.snapshot()?.recorrer()?.firstOrNull(criterio)?.let { return it }
            if (transcurrido >= timeoutMs) return null
            delay(intervaloMs)
            transcurrido += intervaloMs
        }
    }
}
