package cl.automarca.buk.scheduler

import cl.automarca.buk.domain.MarkType

/**
 * Aritmética pura de request codes de `PendingIntent`, separada de
 * [AlarmManagerGateway] para que sea testeable en JVM sin un `AlarmManager` real
 * (no hay Robolectric en este proyecto).
 *
 * Critical 1 de la revisión de la Tarea 10: el reintento armado por
 * [AlarmManagerGateway.programarReintento] vivía en su propio espacio de
 * request codes precisamente para no ser cancelado por el barrido de
 * [AlarmManagerGateway.cancelarTodo] sobre el espacio regular — pero eso
 * significaba que *nada* lo cancelaba nunca. `cancelarTodo()` ahora cancela
 * todos los espacios para cada [MarkType], y lo hace iterando literalmente sobre
 * [espacios] — no una copia paralela de esa lista — así que un test contra
 * [espacios] prueba exactamente lo que `cancelarTodo()` barre, no una
 * aproximación que podría desincronizarse.
 *
 * El tercer espacio ([Espacio.EXPIRACION], el cierre de la ventana de una
 * [cl.automarca.buk.domain.MarcaDiferida]) obligó a cambiar el `Boolean
 * esReintento` por este enum: con dos espacios un booleano alcanzaba, con tres
 * ya no, y mantener una lista paralela de pares era exactamente lo que la
 * revisión prohibió. [codigo] conserva los valores previos de REGULAR (0, 1) y
 * REINTENTO (100, 101) a propósito: si cambiaran, una actualización de la app
 * dejaría huérfana una alarma ya armada por la versión anterior — y una alarma
 * que `cancelarTodo()` no puede cancelar es un camino directo a marcar dos veces.
 */
internal object AlarmRequestCodes {

    /**
     * Los espacios disjuntos de request codes. El orden define la base de cada uno
     * (ver [codigo]) y por eso no se reordena: REGULAR debe seguir en 0 y
     * REINTENTO en 100.
     */
    enum class Espacio {
        /** La marca regularmente programada por [MarkScheduler]. */
        REGULAR,

        /** El reintento de un solo disparo de [PoliticaReintento]. */
        REINTENTO,

        /** El cierre de la ventana de espera de una marca diferida. */
        EXPIRACION,
    }

    /** Request code de [tipo] dentro de [espacio]. */
    fun codigo(tipo: MarkType, espacio: Espacio): Int = espacio.ordinal * PASO + tipo.ordinal

    /** Request code de la marca regularmente programada. */
    fun regular(tipo: MarkType): Int = codigo(tipo, Espacio.REGULAR)

    /** Request code del reintento de un solo disparo de ese tipo. */
    fun reintento(tipo: MarkType): Int = codigo(tipo, Espacio.REINTENTO)

    /** Request code de la alarma que cierra la ventana de una marca diferida. */
    fun expiracion(tipo: MarkType): Int = codigo(tipo, Espacio.EXPIRACION)

    /**
     * Todo lo que [AlarmManagerGateway.cancelarTodo] debe barrer: cada
     * [MarkType], en cada [Espacio].
     */
    fun espacios(): List<Pair<MarkType, Espacio>> =
        MarkType.entries.flatMap { tipo -> Espacio.entries.map { tipo to it } }

    /**
     * Separación entre espacios. 100 — y no `MarkType.entries.size` — para que
     * agregar un tipo de marca no corra los request codes de los espacios
     * siguientes bajo los pies de las alarmas ya armadas.
     */
    private const val PASO = 100
}
