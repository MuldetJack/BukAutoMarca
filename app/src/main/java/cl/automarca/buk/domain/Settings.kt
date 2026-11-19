package cl.automarca.buk.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

data class Settings(
    val habilitado: Boolean = false,
    val modoEnsayo: Boolean = true,
    val horaEntrada: LocalTime = LocalTime.of(9, 0),
    val horaSalida: LocalTime = LocalTime.of(18, 0),
    val diasActivos: Set<DayOfWeek> = setOf(
        DayOfWeek.MONDAY,
        DayOfWeek.TUESDAY,
        DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY,
        DayOfWeek.FRIDAY,
    ),
    val pausadoHasta: LocalDate? = null,
)

/**
 * La misma [Settings] con [Settings.pausadoHasta] borrado si ya quedó en el pasado
 * (B3 de la revisión final). `MarkScheduler.esDiaElegible` y
 * `GuardaEjecucion.pausadoHoy` ya dejan de honrar una fecha pasada, así que el
 * comportamiento era correcto — pero el valor rancio seguía guardado y la pantalla
 * seguía anunciando "Pausado hasta el … inclusive" con un botón "Reanudar" días
 * después de que las marcas se habían reanudado solas. Función pura para poder
 * probarla sin Android.
 */
fun Settings.sinPausaVencida(hoy: LocalDate): Settings {
    val hasta = pausadoHasta ?: return this
    return if (hasta.isBefore(hoy)) copy(pausadoHasta = null) else this
}
