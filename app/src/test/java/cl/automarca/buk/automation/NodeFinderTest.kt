package cl.automarca.buk.automation

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NodeFinderTest {

    /** Réplica del árbol real de Buk observado el 2026-11-18. */
    private val arbolBuk = NodeRef(
        viewId = "wrapper", texto = null, bounds = Bounds(0, 0, 1080, 2412), clickable = false,
        hijos = listOf(
            NodeRef(
                viewId = "pending-marks-container", texto = null,
                bounds = Bounds(0, 0, 0, 0), clickable = false,
                hijos = listOf(
                    NodeRef("entrada", "Entrada", Bounds(216, 822, 864, 1185), false),
                    NodeRef("salida", "Salida", Bounds(216, 1227, 864, 1590), false),
                ),
            ),
        ),
    )

    @Test
    fun `encuentra el nodo por id desnudo`() = runTest {
        val finder = NodeFinder(TreeSource { arbolBuk })
        val nodo = finder.esperarPorId("entrada", timeoutMs = 1_000)
        assertEquals(Bounds(216, 822, 864, 1185), nodo!!.bounds)
    }

    @Test
    fun `no encuentra el nodo si se pasa el id con prefijo de paquete`() = runTest {
        val finder = NodeFinder(TreeSource { arbolBuk })
        assertNull(finder.esperarPorId("cl.buk.asistencia.personal:id/entrada", timeoutMs = 1_000))
    }

    @Test
    fun `encuentra el nodo por texto visible`() = runTest {
        val finder = NodeFinder(TreeSource { arbolBuk })
        assertEquals("salida", finder.esperarPorTexto("Salida", timeoutMs = 1_000)!!.viewId)
    }

    @Test
    fun `reintenta hasta que el arbol aparece`() = runTest {
        var llamadas = 0
        val source = TreeSource { if (++llamadas < 3) null else arbolBuk }
        val nodo = NodeFinder(source).esperarPorId("entrada", timeoutMs = 5_000)
        assertEquals("entrada", nodo!!.viewId)
        assertEquals(3, llamadas)
    }

    @Test
    fun `devuelve null al agotar el timeout`() = runTest {
        val finder = NodeFinder(TreeSource { arbolBuk })
        assertNull(finder.esperarPorId("inexistente", timeoutMs = 1_000))
    }

    @Test
    fun `centro de bounds se calcula correctamente`() {
        assertEquals(540, Bounds(216, 822, 864, 1185).centroX)
        assertEquals(1003, Bounds(216, 822, 864, 1185).centroY)
    }

    @Test
    fun `bounds en cero se reconocen como colapsados`() {
        assertEquals(true, Bounds(0, 0, 0, 0).colapsado)
        assertEquals(false, Bounds(0, 0, 10, 10).colapsado)
    }
}
