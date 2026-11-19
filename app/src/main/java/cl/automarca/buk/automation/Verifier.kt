package cl.automarca.buk.automation

/**
 * Confirma que el tap tuvo efecto comparando el árbol antes y después.
 *
 * Criterio primario: `pending-marks-container` deja de estar colapsado, lo que
 * indica una marca encolada. Es una HIPÓTESIS derivada del volcado del
 * 2026-11-18, a confirmar en la primera ejecución supervisada (Task 12).
 *
 * Criterio secundario: cualquier cambio estructural del árbol.
 */
class Verifier {

    /**
     * `false` si falta cualquiera de los dos extremos (A4 de la revisión final). La
     * versión anterior devolvía `true` cuando [antes] era null — es decir, reportaba
     * `Exito("Marca confirmada")` sin una sola prueba previa contra la cual comparar.
     * Un snapshot previo nulo es la definición misma de "no confirmado": el tap pudo
     * haber aterrizado, pero nada lo acredita. Devolver `false` hace que el resultado
     * sea `Indeterminado`, que es lo que el proyecto quiere que el usuario vea.
     */
    fun evaluar(antes: NodeRef?, despues: NodeRef?): Boolean {
        if (antes == null || despues == null) return false

        val pendientesAntes = contenedorPendientes(antes)
        val pendientesDespues = contenedorPendientes(despues)
        if (pendientesAntes?.colapsado == true && pendientesDespues?.colapsado == false) {
            return true
        }
        return huella(antes) != huella(despues)
    }

    private fun contenedorPendientes(arbol: NodeRef): Bounds? =
        arbol.recorrer().firstOrNull { it.viewId == ID_PENDIENTES }?.bounds

    /** Firma estructural: ids, textos y bounds de todos los nodos. */
    private fun huella(arbol: NodeRef): String =
        arbol.recorrer().joinToString("|") { "${it.viewId}/${it.texto}/${it.bounds}" }

    private companion object {
        const val ID_PENDIENTES = "pending-marks-container"
    }
}
