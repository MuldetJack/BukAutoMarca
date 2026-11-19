package cl.automarca.buk.automation

import cl.automarca.buk.domain.Causa
import cl.automarca.buk.domain.Estado
import cl.automarca.buk.domain.MarkOutcome
import cl.automarca.buk.domain.MarkRequest
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.ZONA
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZonedDateTime

class MarkRunnerTest {

    private val peticion = MarkRequest(
        MarkType.ENTRADA,
        ZonedDateTime.of(LocalDateTime.parse("2026-11-16T09:00"), ZONA),
    )

    private fun arbol(pendientes: Bounds) = NodeRef(
        "wrapper", null, Bounds(0, 0, 1080, 2412), false,
        hijos = listOf(
            NodeRef(
                "pending-marks-container", null, pendientes, false,
                hijos = listOf(NodeRef("entrada", "Entrada", Bounds(216, 822, 864, 1185), false)),
            ),
        ),
    )

    private val colapsado get() = arbol(Bounds(0, 0, 0, 0))
    private val expandido get() = arbol(Bounds(60, 400, 1020, 560))

    /**
     * El árbol cambia CUANDO ocurre el tap, no por número de llamada: así el
     * escenario modela la app real y los tests no dependen de cuántas veces
     * MarkRunner consulte el árbol.
     */
    private class Escenario(
        inicial: NodeRef?,
        val trasTap: NodeRef? = null,
        val lanza: Boolean = true,
        val tapOk: Boolean = true,
    ) {
        var actual: NodeRef? = inicial
        var taps = 0

        private val source = TreeSource { actual }

        fun runner(): MarkRunner {
            val tapper = Tapper(
                clicker = { false },
                gestos = { _, _ ->
                    taps++
                    if (tapOk && trasTap != null) actual = trasTap
                    tapOk
                },
            )
            return MarkRunner({ lanza }, source, NodeFinder(source), tapper, Verifier())
        }
    }

    @Test
    fun `exito cuando el contenedor de pendientes se expande tras el tap`() = runTest {
        val esc = Escenario(inicial = colapsado, trasTap = expandido)
        val outcome = esc.runner().ejecutar(peticion, ensayo = false)
        assertTrue("fue $outcome", outcome is MarkOutcome.Exito)
        assertEquals(1, esc.taps)
    }

    @Test
    fun `modo ensayo reporta coordenadas sin tocar`() = runTest {
        val esc = Escenario(inicial = colapsado, trasTap = expandido)
        val outcome = esc.runner().ejecutar(peticion, ensayo = true)
        assertEquals(MarkOutcome.Ensayo(540, 1003), outcome)
        assertEquals("el modo ensayo no debe despachar gestos", 0, esc.taps)
    }

    @Test
    fun `fallo si la app no abre`() = runTest {
        val esc = Escenario(inicial = colapsado, lanza = false)
        assertEquals(
            MarkOutcome.Fallo(Estado.LAUNCH, Causa.BUK_NO_ABRE),
            esc.runner().ejecutar(peticion, ensayo = false),
        )
    }

    @Test
    fun `fallo si la pantalla nunca carga`() = runTest {
        val esc = Escenario(inicial = null)
        assertEquals(
            MarkOutcome.Fallo(Estado.AWAIT_SCREEN, Causa.PANTALLA_NO_CARGA),
            esc.runner().ejecutar(peticion, ensayo = false),
        )
    }

    @Test
    fun `fallo si el boton no esta en el arbol`() = runTest {
        val sinBoton = NodeRef("wrapper", null, Bounds(0, 0, 1080, 2412), false)
        val esc = Escenario(inicial = sinBoton)
        assertEquals(
            MarkOutcome.Fallo(Estado.LOCATE, Causa.BOTON_NO_ENCONTRADO),
            esc.runner().ejecutar(peticion, ensayo = false),
        )
    }

    @Test
    fun `fallo si el gesto no se despacha`() = runTest {
        val esc = Escenario(inicial = colapsado, trasTap = expandido, tapOk = false)
        assertEquals(
            MarkOutcome.Fallo(Estado.TAP, Causa.TAP_FALLIDO),
            esc.runner().ejecutar(peticion, ensayo = false),
        )
    }

    @Test
    fun `indeterminado si el tap se despacha pero nada cambia`() = runTest {
        val esc = Escenario(inicial = colapsado, trasTap = null)
        val outcome = esc.runner().ejecutar(peticion, ensayo = false)
        assertTrue("fue $outcome", outcome is MarkOutcome.Indeterminado)
        assertEquals(1, esc.taps)
    }
}
