package cl.automarca.buk.automation

sealed interface TapResult {
    data object ClickNativo : TapResult
    data class Gesto(val x: Int, val y: Int) : TapResult
    data class Fallo(val razon: String) : TapResult
}

/**
 * Intenta ACTION_CLICK y cae a un gesto sintético.
 * En la app objetivo se espera que ACTION_CLICK falle siempre (ver spec §3.2);
 * el intento se mantiene por si Buk agrega semántica de botón.
 */
class Tapper(
    private val clicker: NodeClicker,
    private val gestos: GestureDispatcher,
) {
    suspend fun tocar(nodo: NodeRef): TapResult {
        val id = nodo.viewId
        if (id != null && clicker.clickPorId(id)) return TapResult.ClickNativo

        if (nodo.bounds.colapsado) return TapResult.Fallo("El nodo no tiene bounds utilizables")

        val x = nodo.bounds.centroX
        val y = nodo.bounds.centroY
        return if (gestos.tap(x, y)) TapResult.Gesto(x, y)
        else TapResult.Fallo("El gesto no fue despachado por el sistema")
    }
}
