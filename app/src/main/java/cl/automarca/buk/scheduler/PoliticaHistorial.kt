package cl.automarca.buk.scheduler

import cl.automarca.buk.domain.Reloj
import cl.automarca.buk.domain.ZONA

/**
 * Dónde está el borde entre el historial que se puede borrar y el que no.
 *
 * El historial NO es solo informativo: [GuardaEjecucion.yaMarcadoHoy] lo lee para
 * decidir si ya hubo un intento de marca hoy, y es lo único que impide que una
 * marca se despache dos veces cuando algo la vuelve a disparar (un reintento, el
 * desbloqueo de una diferida, el botón manual). Borrar las filas de hoy dejaría
 * ciega a esa guarda — es decir, el botón "limpiar historial" sería un permiso
 * para marcar dos veces el mismo día, justo la primera propiedad de seguridad del
 * proyecto. Por eso lo que se borra es todo lo ANTERIOR a hoy, y nunca hoy.
 *
 * Pura y sobre un [Reloj] inyectado, igual que [GuardaEjecucion],
 * [PoliticaDiferida] y [MarkScheduler]: el cálculo del borde es exactamente la
 * clase de aritmética de calendario que se equivoca en silencio una vez al año, y
 * acá equivocarse significa borrar filas de hoy.
 */
object PoliticaHistorial {

    /**
     * El primer instante de hoy, en milisegundos epoch. Todo lo estrictamente
     * anterior es "historial anterior" y se puede borrar.
     *
     * `atStartOfDay(ZONA)` y no `truncatedTo(DAYS)` ni aritmética sobre el epoch:
     * en [ZONA] los días no miden siempre 24 h. El primer domingo de septiembre el
     * reloj salta de las 23:59 a la 01:00 —las 00:00 de ese día no existen— y
     * cualquier cálculo que asuma medianoche dejaría el borde una hora antes del
     * día real, contando como "de ayer" las marcas de esa hora. `atStartOfDay`
     * resuelve el hueco hacia adelante y devuelve el primer instante que de verdad
     * existe.
     *
     * [ZONA] explícita y no la zona por defecto del JVM: el teléfono puede estar
     * en otra (o reportar UTC tras un arranque raro), y el resto del proyecto
     * —`yaMarcadoHoy`, `MarkScheduler`, la pausa— ya razona en `America/Santiago`.
     * Dos nociones distintas de "hoy" en la misma app es cómo se borra una fila
     * que la guarda de duplicados necesitaba.
     */
    fun inicioDeHoyMillis(reloj: Reloj): Long =
        reloj.ahora()
            .withZoneSameInstant(ZONA)
            .toLocalDate()
            .atStartOfDay(ZONA)
            .toInstant()
            .toEpochMilli()
}
