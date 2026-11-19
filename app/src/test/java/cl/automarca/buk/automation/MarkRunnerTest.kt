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
     * El mismo árbol, con el loader de Buk encima. Buk es Cordova: publica el DOM
     * completo —`wrapper`, `entrada`, bounds definitivos— mientras
     * `loader-progress-div` sigue tapando la pantalla. Medido en hardware el
     * 2026-11-19: los botones aparecen a ~1063 ms del `startActivity` con el
     * loader presente, y recién a ~1098 ms sin él.
     */
    private fun conLoader(base: NodeRef) = base.copy(
        hijos = base.hijos + NodeRef("loader-progress-div", null, Bounds(0, 0, 1080, 2412), false),
    )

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
        /** Reloj virtual del test; null cuando el escenario no depende del tiempo. */
        val reloj: (() -> Long)? = null,
        /** Árbol en función del tiempo; tiene prioridad sobre [actual]. */
        val arbolEnT: ((Long) -> NodeRef?)? = null,
    ) {
        var actual: NodeRef? = inicial
        var taps = 0

        /** Bitácora ordenada de efectos: "home", "lanzar", "tap". */
        val eventos = mutableListOf<String>()

        /** Instante virtual del tap, para afirmar CUÁNDO se tocó y no solo que se tocó. */
        var tapEnMs: Long = -1

        private val source = TreeSource {
            val t = reloj?.invoke()
            if (arbolEnT != null && t != null && taps == 0) arbolEnT.invoke(t) else actual
        }

        fun runner(): MarkRunner {
            val tapper = Tapper(
                clicker = { false },
                gestos = { _, _ ->
                    taps++
                    eventos += "tap"
                    tapEnMs = reloj?.invoke() ?: -1
                    if (tapOk && trasTap != null) actual = trasTap
                    tapOk
                },
            )
            return MarkRunner(
                launcher = {
                    eventos += "lanzar"
                    lanza
                },
                home = {
                    eventos += "home"
                    true
                },
                source = source,
                finder = NodeFinder(source),
                estabilizador = Estabilizador(source),
                tapper = tapper,
                verifier = Verifier(),
            )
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

    /**
     * La regresión del 2026-11-19 18:00: disparo automático, Buk viene de segundo
     * plano, `MarkRunner` encuentra `entrada` en cuanto el WebView publica el DOM y
     * despacha el gesto a ~940 ms del `startActivity` — contra una pantalla que
     * todavía mostraba `loader-progress-div`. El gesto se despachó bien
     * (`onCompleted`), no aterrizó en nada, y la marca no quedó registrada en Buk.
     */
    @Test
    fun `no toca mientras Buk sigue mostrando su loader`() = runTest {
        val esc = Escenario(
            inicial = colapsado,
            trasTap = expandido,
            reloj = { testScheduler.currentTime },
            arbolEnT = { t -> if (t < 1_000) conLoader(colapsado) else colapsado },
        )
        val outcome = esc.runner().ejecutar(peticion, ensayo = false)
        assertEquals("debe tocar exactamente una vez", 1, esc.taps)
        assertTrue(
            "tocó a los ${esc.tapEnMs} ms, con el loader de Buk todavía en pantalla",
            esc.tapEnMs >= 1_000,
        )
        assertTrue("fue $outcome", outcome is MarkOutcome.Exito)
    }

    /**
     * Dejar Buk al frente al terminar es una trampa cargada: la pantalla de marcar
     * queda expuesta a cualquier toque posterior —del usuario, del bolsillo, o de
     * un `adb input tap` a ciegas, que fue exactamente como se marcó una ENTRADA
     * no deseada el 2026-11-19 a las 18:24— y el toque va directo a un botón que
     * alimenta nómina. Por eso el home es un corchete: antes de lanzar, para
     * arrancar siempre desde el mismo estado, y después de ejecutar, pase lo que
     * pase.
     */
    @Test
    fun `deja el home al frente antes de lanzar y despues de marcar`() = runTest {
        val esc = Escenario(inicial = colapsado, trasTap = expandido)
        esc.runner().ejecutar(peticion, ensayo = false)
        assertEquals(listOf("home", "lanzar", "tap", "home"), esc.eventos)
    }

    @Test
    fun `tambien vuelve al home despues de un ensayo`() = runTest {
        val esc = Escenario(inicial = colapsado, trasTap = expandido)
        esc.runner().ejecutar(peticion, ensayo = true)
        assertEquals(listOf("home", "lanzar", "home"), esc.eventos)
    }

    /**
     * Arranque en frio, medido en hardware el 2026-11-19 con `am force-stop` sobre
     * Buk. La forma del arbol en el tiempo es la de esa traza:
     *
     * ```
     * t= 3392ms  wrapper + loader-progress-div
     * t= 4592ms  wrapper + loading + version-label   <- intermedia, y ESTABLE
     * t=12252ms  ... + loader-progress-div
     * t=12614ms  entrada + salida, sin loader        <- recien aca esta el boton
     * ```
     *
     * La primera version del arreglo estabilizaba ANTES de localizar, asi que se
     * daba por satisfecha sobre esa pantalla intermedia —que no contiene el
     * boton— y cuando el boton aparecia 8 s despues no quedaba ninguna compuerta:
     * se tapeaba a primera vista, que es el bug original entrando por otra puerta.
     * Lo que hay que estabilizar es la pantalla QUE CONTIENE el boton.
     */
    @Test
    fun `no toca el boton apenas aparece tras una pantalla intermedia estable`() = runTest {
        val intermedia = NodeRef(
            "wrapper", null, Bounds(0, 0, 1080, 2412), false,
            hijos = listOf(NodeRef("loading", null, Bounds(0, 0, 1080, 2412), false)),
        )
        val esc = Escenario(
            inicial = colapsado,
            trasTap = expandido,
            reloj = { testScheduler.currentTime },
            arbolEnT = { t ->
                when {
                    // Intermedia y quieta: tiene `wrapper`, no tiene el boton.
                    t < 1_000 -> intermedia
                    // El boton ya esta, pero el loader sigue encima.
                    t < 1_800 -> conLoader(colapsado)
                    else -> colapsado
                }
            },
        )
        val outcome = esc.runner().ejecutar(peticion, ensayo = false)
        assertEquals("debe tocar exactamente una vez", 1, esc.taps)
        assertTrue(
            "tocó a los ${esc.tapEnMs} ms, con el loader de Buk todavía encima",
            esc.tapEnMs >= 1_800,
        )
        assertTrue("fue $outcome", outcome is MarkOutcome.Exito)
    }

    @Test
    fun `indeterminado si el tap se despacha pero nada cambia`() = runTest {
        val esc = Escenario(inicial = colapsado, trasTap = null)
        val outcome = esc.runner().ejecutar(peticion, ensayo = false)
        assertTrue("fue $outcome", outcome is MarkOutcome.Indeterminado)
        assertEquals(1, esc.taps)
    }
}
