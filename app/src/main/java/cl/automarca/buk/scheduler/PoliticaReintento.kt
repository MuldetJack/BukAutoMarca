package cl.automarca.buk.scheduler

import cl.automarca.buk.domain.MarkOutcome

/**
 * Sesgo explícito: ante la duda, no marcar.
 * Un INDETERMINADO jamás se reintenta — marcar dos veces es peor que no marcar.
 */
object PoliticaReintento {

    const val ESPERA_REINTENTO_MS = 2 * 60 * 1000L

    fun debeReintentar(outcome: MarkOutcome, esReintento: Boolean): Boolean =
        outcome is MarkOutcome.Fallo && !esReintento
}
