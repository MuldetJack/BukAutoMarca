package cl.automarca.buk.domain

import java.time.ZonedDateTime

/**
 * Una marca que llegó a su hora con el teléfono bloqueado y quedó esperando a que
 * el usuario lo desbloquee.
 *
 * Existe por una limitación medida en hardware el 2026-11-18: `lanzarBuk` *sí*
 * abre la app detrás del keyguard (`SYSTEM_ALERT_WINDOW` permite el inicio de
 * actividad en segundo plano, y se confirmó `ResumedActivity` = Buk con
 * `mDreamingLockscreen=true`), pero el árbol de accesibilidad del WebView de Buk
 * no se puebla mientras la pantalla está bloqueada, así que `esperarPorId` agota
 * sus 15 s. Bloqueado: 0 de 3. Desbloqueado: 2 de 2. No es un fallo intermitente,
 * es trabajo imposible — y gastarlo igual cuesta ~16 s y ensucia el historial con
 * un FALLO que no describe lo que pasó.
 *
 * [expiraEn] es el cierre de la ventana de espera. Más allá de él la marca ya no
 * tiene sentido (nadie quiere que su entrada de las 08:00 se registre a las 20:00
 * cuando por fin saca el teléfono del bolsillo) y lo único que corresponde es
 * dejar constancia y avisar.
 */
data class MarcaDiferida(
    val tipo: MarkType,
    /**
     * El instante en que se observó la pantalla bloqueada y empezó la espera — NO
     * la hora que el usuario configuró. El nombre dice eso a propósito: ver
     * [PoliticaDiferida.diferir] para por qué el ancla es el momento de ejecución
     * y no el horario programado.
     */
    val diferidaEn: ZonedDateTime,
    val expiraEn: ZonedDateTime,
)
