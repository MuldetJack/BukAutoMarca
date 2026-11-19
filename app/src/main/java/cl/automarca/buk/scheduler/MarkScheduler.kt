package cl.automarca.buk.scheduler

import cl.automarca.buk.domain.MarkRequest
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Reloj
import cl.automarca.buk.domain.Settings
import cl.automarca.buk.domain.ZONA
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.temporal.ChronoUnit

class MarkScheduler(
    private val reloj: Reloj,
    private val gateway: AlarmGateway,
) {
    /**
     * Primera marca posterior a [Reloj.ahora] dentro del horizonte de búsqueda.
     * Función pura sobre (ahora, settings): es el núcleo testeable del sistema.
     */
    fun proximaMarca(settings: Settings): MarkRequest? {
        if (!settings.habilitado) return null
        if (settings.diasActivos.isEmpty()) return null

        val ahora = reloj.ahora()
        var fecha: LocalDate = ahora.toLocalDate()

        repeat(horizonte(ahora.toLocalDate(), settings)) {
            if (esDiaElegible(fecha, settings)) {
                candidatosDe(fecha, settings)
                    .firstOrNull { it.programadaPara.isAfter(ahora) }
                    ?.let { return it }
            }
            fecha = fecha.plusDays(1)
        }
        return null
    }

    fun programarSiguiente(settings: Settings) {
        gateway.cancelarTodo()
        proximaMarca(settings)?.let { gateway.programar(it) }
    }

    private fun esDiaElegible(fecha: LocalDate, s: Settings): Boolean {
        if (fecha.dayOfWeek !in s.diasActivos) return false
        val pausa = s.pausadoHasta
        return pausa == null || fecha.isAfter(pausa)
    }

    /** Candidatos del día, ordenados por hora. */
    private fun candidatosDe(fecha: LocalDate, s: Settings): List<MarkRequest> =
        listOf(
            MarkRequest(MarkType.ENTRADA, ZonedDateTime.of(fecha, s.horaEntrada, ZONA)),
            MarkRequest(MarkType.SALIDA, ZonedDateTime.of(fecha, s.horaSalida, ZONA)),
        ).sortedBy { it.programadaPara }

    /**
     * Días a explorar. Son [DIAS_HORIZONTE], más los que falten para que termine una
     * pausa que se extienda más allá (C3 de la revisión final).
     *
     * Sin ese ajuste, una pausa de más de 14 días —ahora expresable desde la UI, con
     * el selector de fecha— hacía que [proximaMarca] devolviera `null`,
     * `programarSiguiente` cancelara todo sin armar nada, y la cadena se quedara sin
     * nada que la reviviera: ninguna alarma dispararía para rearmarla, y hasta que el
     * usuario abriera la app o reiniciara el teléfono (los otros dos rearmadores) no
     * volvería a haber marcas. Vacaciones de tres semanas bastaban. Se acota a un
     * año para que una fecha absurda no se traduzca en un bucle absurdo.
     */
    private fun horizonte(hoy: LocalDate, s: Settings): Int {
        val pausa = s.pausadoHasta ?: return DIAS_HORIZONTE
        val extra = ChronoUnit.DAYS.between(hoy, pausa).coerceIn(0, MAX_DIAS_PAUSA).toInt()
        return DIAS_HORIZONTE + extra
    }

    companion object {
        private const val DIAS_HORIZONTE = 14

        /**
         * Tope en días de cuánto puede extender el horizonte una pausa (ver
         * [horizonte]). Público para que la UI que elige la fecha de pausa (el
         * selector de fecha en `MainScreen`) pueda limitar su `maxDate` a este mismo
         * valor en vez de duplicarlo como un segundo número mágico que podría
         * desincronizarse de este.
         */
        const val MAX_DIAS_PAUSA = 366L
    }
}
