package cl.automarca.buk.automation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VerifierTest {

    private fun arbol(boundsPendientes: Bounds, textoBoton: String = "Entrada") = NodeRef(
        "wrapper", null, Bounds(0, 0, 1080, 2412), false,
        hijos = listOf(
            NodeRef(
                "pending-marks-container", null, boundsPendientes, false,
                hijos = listOf(NodeRef("entrada", textoBoton, Bounds(216, 822, 864, 1185), false)),
            ),
        ),
    )

    @Test
    fun `criterio primario - el contenedor de pendientes deja de estar colapsado`() {
        val antes = arbol(Bounds(0, 0, 0, 0))
        val despues = arbol(Bounds(60, 400, 1020, 560))
        assertTrue(Verifier().evaluar(antes, despues))
    }

    @Test
    fun `sin cambios no confirma`() {
        val igual = arbol(Bounds(0, 0, 0, 0))
        assertFalse(Verifier().evaluar(igual, igual))
    }

    @Test
    fun `criterio secundario - cambio estructural del arbol confirma`() {
        val antes = arbol(Bounds(0, 0, 0, 0))
        val despues = arbol(Bounds(0, 0, 0, 0), textoBoton = "Marcando...")
        assertTrue(Verifier().evaluar(antes, despues))
    }

    @Test
    fun `arbol posterior nulo no confirma`() {
        assertFalse(Verifier().evaluar(arbol(Bounds(0, 0, 0, 0)), null))
    }

    @Test
    fun `arbol previo nulo no confirma`() {
        assertFalse(Verifier().evaluar(null, arbol(Bounds(60, 400, 1020, 560))))
    }

    @Test
    fun `ambos arboles nulos no confirma`() {
        assertFalse(Verifier().evaluar(null, null))
    }
}
