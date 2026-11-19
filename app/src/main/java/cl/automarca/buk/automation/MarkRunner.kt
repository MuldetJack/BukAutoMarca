package cl.automarca.buk.automation

import cl.automarca.buk.domain.Causa
import cl.automarca.buk.domain.Estado
import cl.automarca.buk.domain.MarkOutcome
import cl.automarca.buk.domain.MarkRequest
import kotlinx.coroutines.delay

/**
 * Máquina de estados: LAUNCH → AWAIT_SCREEN → LOCATE → TAP → VERIFY → DONE.
 * Cada estado tiene su propio timeout y su propia causa de fallo.
 */
class MarkRunner(
    private val launcher: AppLauncher,
    private val source: TreeSource,
    private val finder: NodeFinder,
    private val tapper: Tapper,
    private val verifier: Verifier,
) {
    suspend fun ejecutar(req: MarkRequest, ensayo: Boolean): MarkOutcome {
        // LAUNCH
        if (!launcher.lanzar()) return MarkOutcome.Fallo(Estado.LAUNCH, Causa.BUK_NO_ABRE)

        // AWAIT_SCREEN
        finder.esperarPorId(ID_RAIZ, TIMEOUT_PANTALLA_MS)
            ?: return MarkOutcome.Fallo(Estado.AWAIT_SCREEN, Causa.PANTALLA_NO_CARGA)

        // LOCATE — por id desnudo, con respaldo por texto visible.
        val boton = finder.esperarPorId(req.tipo.viewId, TIMEOUT_BOTON_MS)
            ?: finder.esperarPorTexto(req.tipo.textoVisible, TIMEOUT_BOTON_MS)
            ?: return MarkOutcome.Fallo(Estado.LOCATE, Causa.BOTON_NO_ENCONTRADO)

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

    private companion object {
        const val ID_RAIZ = "wrapper"
        const val TIMEOUT_PANTALLA_MS = 15_000L
        const val TIMEOUT_BOTON_MS = 10_000L
        const val ESPERA_VERIFICACION_MS = 3_000L
    }
}
