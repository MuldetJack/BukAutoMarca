package cl.automarca.buk.automation

import cl.automarca.buk.domain.Causa
import cl.automarca.buk.domain.Estado
import cl.automarca.buk.domain.MarkOutcome
import cl.automarca.buk.domain.MarkRequest
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Máquina de estados: HOME → LAUNCH → AWAIT_SCREEN → LOCATE → SETTLE →
 * RELOCATE → TAP → VERIFY → HOME. Cada estado tiene su propio timeout y su
 * propia causa de fallo.
 *
 * El home que abre y el que cierra NO son simetría decorativa. El de cierre es
 * el que importa: terminar dejando la pantalla de marcar de Buk al frente deja
 * un botón que alimenta nómina expuesto a cualquier toque posterior — así se
 * registró una ENTRADA no deseada el 2026-11-19 a las 18:24, con un `adb input
 * tap` a ciegas que creía estar tocando otra app. El de apertura es el que hace
 * que todas las ejecuciones arranquen desde el mismo estado: Buk siempre viene
 * de segundo plano, que es el camino lento, y es justo el que [Estabilizador]
 * cubre.
 */
class MarkRunner(
    private val launcher: AppLauncher,
    private val home: HomeNavigator,
    private val source: TreeSource,
    private val finder: NodeFinder,
    private val estabilizador: Estabilizador,
    private val tapper: Tapper,
    private val verifier: Verifier,
) {
    suspend fun ejecutar(req: MarkRequest, ensayo: Boolean): MarkOutcome {
        // HOME (apertura) — estado de partida único para toda ejecución.
        home.irAlHome()
        delay(ESPERA_HOME_MS)

        // LAUNCH
        if (!launcher.lanzar()) return MarkOutcome.Fallo(Estado.LAUNCH, Causa.BUK_NO_ABRE)

        return try {
            ejecutarSobreBuk(req, ensayo)
        } finally {
            // HOME (cierre) — en `finally` y NonCancellable porque es precisamente
            // en los caminos raros donde hace falta: un `return` temprano (ensayo,
            // botón no encontrado, tap fallido), un throw, o el onTimeout del
            // shortService cancelando la corrutina justo después del tap. Si
            // cualquiera de esos se saltara el home, Buk quedaría al frente con su
            // botón de marcar expuesto, que es el escenario que esto existe para
            // cerrar.
            withContext(NonCancellable) {
                // Antes de irse: el tap ya aterrizó, pero Buk todavía puede estar
                // esperando la respuesta del servidor y pintando su "Marca
                // recibida". Mandarla al fondo en ese instante es el único modo en
                // que este cierre podría costar una marca.
                delay(ESPERA_CIERRE_MS)
                home.irAlHome()
            }
        }
    }

    private suspend fun ejecutarSobreBuk(req: MarkRequest, ensayo: Boolean): MarkOutcome {
        // AWAIT_SCREEN
        finder.esperarPorId(ID_RAIZ, TIMEOUT_PANTALLA_MS)
            ?: return MarkOutcome.Fallo(Estado.AWAIT_SCREEN, Causa.PANTALLA_NO_CARGA)

        // LOCATE — por id desnudo, con respaldo por texto visible.
        localizar(req) ?: return MarkOutcome.Fallo(Estado.LOCATE, Causa.BOTON_NO_ENCONTRADO)

        // SETTLE — DESPUÉS de localizar, y ese orden es el arreglo entero.
        //
        // Que el nodo exista NO significa que se pueda tocar: Buk publica el DOM
        // completo mientras su loader sigue tapando la pantalla. Pero estabilizar
        // ANTES de localizar no sirve —fue el primer intento, 2026-11-19— porque
        // en frío Buk pasa por una pantalla intermedia (`wrapper` + `loading`)
        // que se queda quieta ocho segundos sin contener el botón: la espera se
        // daba por satisfecha ahí, y cuando el botón por fin aparecía ya no
        // quedaba ninguna compuerta. Lo que hay que aquietar es la pantalla QUE
        // CONTIENE el botón.
        //
        // No se aborta si devuelve false: una pantalla que no se aquieta en
        // TIMEOUT_ESTABILIDAD_MS igual puede ser tocable, y no marcar nunca es
        // peor que marcar sobre una pantalla inquieta — para ese caso están el
        // Verifier y el reintento de 2 minutos.
        estabilizador.esperarQuieto(TIMEOUT_ESTABILIDAD_MS)

        // RELOCATE — los bounds de antes de estabilizar pueden haber quedado
        // viejos; tocar coordenadas viejas es errarle al botón. Se vuelve a leer.
        val boton = localizar(req)
            ?: return MarkOutcome.Fallo(Estado.LOCATE, Causa.BOTON_NO_ENCONTRADO)

        // El ensayo informa las coordenadas DEFINITIVAS, y de paso recorre la
        // misma espera que la marca real: un ensayo que se saltara la
        // estabilización mediría un tiempo que la corrida real no tiene.
        if (ensayo) return MarkOutcome.Ensayo(boton.bounds.centroX, boton.bounds.centroY)

        // TAP
        val antes = source.snapshot()
        val via = when (val r = tapper.tocar(boton)) {
            is TapResult.ClickNativo -> "ACTION_CLICK"
            is TapResult.Gesto -> "gesto en (${r.x}, ${r.y})"
            is TapResult.Fallo -> return MarkOutcome.Fallo(Estado.TAP, Causa.TAP_FALLIDO)
        }

        // VERIFY
        delay(ESPERA_VERIFICACION_MS)
        val despues = source.snapshot()
        return if (verifier.evaluar(antes, despues)) {
            MarkOutcome.Exito(via)
        } else {
            MarkOutcome.Indeterminado(
                "Se despachó el tap ($via) pero no se pudo confirmar el cambio en pantalla. " +
                    "Verifica manualmente en Buk.",
            )
        }
    }

    private suspend fun localizar(req: MarkRequest): NodeRef? =
        finder.esperarPorId(req.tipo.viewId, TIMEOUT_BOTON_MS)
            ?: finder.esperarPorTexto(req.tipo.textoVisible, TIMEOUT_BOTON_MS)

    private companion object {
        const val ID_RAIZ = "wrapper"
        const val TIMEOUT_PANTALLA_MS = 15_000L
        const val TIMEOUT_ESTABILIDAD_MS = 8_000L
        const val TIMEOUT_BOTON_MS = 10_000L
        const val ESPERA_VERIFICACION_MS = 3_000L

        /** Lo que tarda la animación del launcher antes de lanzar a Buk. */
        const val ESPERA_HOME_MS = 700L

        /** Margen para que Buk cierre su marca antes de mandarla al fondo. */
        const val ESPERA_CIERRE_MS = 1_500L
    }
}
