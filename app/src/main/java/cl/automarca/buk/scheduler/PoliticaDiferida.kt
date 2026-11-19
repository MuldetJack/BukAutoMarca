package cl.automarca.buk.scheduler

import cl.automarca.buk.domain.MarcaDiferida
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Reloj
import java.time.Duration
import java.time.format.DateTimeFormatter

/**
 * Decisiones puras sobre una [MarcaDiferida]: cuánto dura su ventana, si sigue
 * vigente, si ya venció, y qué texto le corresponde.
 *
 * Deliberadamente sin `Context`, sin `KeyguardManager`, sin `AlarmManager` y sin
 * Room — misma disciplina que [GuardaEjecucion] y [MarkScheduler]: el núcleo que
 * sostiene las dos propiedades de seguridad del proyecto (una marca nunca se
 * despacha dos veces; una marca omitida nunca es silenciosa) se prueba en la JVM,
 * y lo Android-dependiente queda reducido a pegamento que se valida en hardware.
 *
 * Lo que NO vive acá, a propósito: leer el keyguard y registrar el receptor de
 * `ACTION_USER_PRESENT`. Fingirlos en una prueba JVM daría una prueba que pasa
 * contra un doble, no contra Android — justo lo que el proyecto evita.
 */
object PoliticaDiferida {

    /**
     * Cuánto se espera un desbloqueo antes de dar la marca por perdida.
     *
     * Una hora: suficiente para el caso real (el teléfono en el bolsillo a las
     * 08:00, sacado al llegar a la oficina) y corto para que una marca no aterrice
     * absurdamente tarde. Pasado este plazo la ventana se cierra sola y lo anuncia
     * — ver la alarma de [AlarmRequestCodes.Espacio.EXPIRACION]: sin ella el
     * usuario se enteraría a las 20:00 de que la marca de las 08:00 nunca ocurrió.
     */
    val VENTANA: Duration = Duration.ofHours(1)

    /**
     * Prefijo del `detalle` de la fila que deja una marca diferida. Mismo patrón
     * que [GuardaEjecucion.PREFIJO_ABSTENCION] y por la misma razón: [cl.automarca.buk.domain.Resultado]
     * tiene tres constantes que consumen [PoliticaReintento] y
     * [GuardaEjecucion.yaMarcadoHoy], y agregarle una cuarta cambiaría la política
     * de reintento y la guarda de duplicados. La fila se registra como `FALLO`
     * —así no cuenta para `yaMarcadoHoy` y la ejecución al desbloquear no queda
     * bloqueada por su propia fila— y es la capa de UI
     * ([cl.automarca.buk.ui.etiquetaHistorial]) la que, viendo este prefijo, la
     * rotula "Diferida hasta desbloquear" en vez de "No se pudo marcar".
     */
    const val PREFIJO_DIFERIDA = "Diferida:"

    /**
     * La pantalla estaba bloqueada pero tampoco se pudo persistir la espera (el
     * `SharedPreferences` lanzó). Sin estado persistido no habrá ejecución al
     * desbloquear ni alarma de cierre, así que esto NO lleva [PREFIJO_DIFERIDA]:
     * es un fallo liso y el historial debe decir "No se pudo marcar", no prometer
     * una espera que no existe.
     */
    const val DETALLE_NO_SE_PUDO_DIFERIR =
        "La pantalla estaba bloqueada y no se pudo dejar la marca en espera; no se intentó. " +
            "Verifica manualmente en Buk."

    /**
     * Qué corresponde decirle al usuario después de INTENTAR dejar la marca en
     * espera. Un tipo y no un `Boolean` suelto: el llamador tiene que elegir además
     * el canal de la notificación, y las dos ramas no son "la misma noticia con otro
     * texto" — una abre una espera real y la otra es un fallo liso.
     */
    sealed interface Aviso {
        val detalle: String

        /** La espera quedó escrita en disco: hay algo real esperando un desbloqueo. */
        data class EnEspera(override val detalle: String) : Aviso

        /** No se pudo persistir: no hay espera, y no se puede prometer una. */
        data class SinEspera(override val detalle: String) : Aviso
    }

    /**
     * Traduce "¿llegó a disco?" al aviso que corresponde.
     *
     * [persistida] es el `commit()` de [cl.automarca.buk.data.DiferidoRepository.guardar],
     * no un "no lanzó" (Important 3 de la revisión). La asimetría es deliberada:
     * prometer una espera que no sobrevivirá a la muerte del proceso es peor que no
     * prometer nada — el usuario leería "se marcará apenas desbloquees" en un canal
     * de importancia baja y se enteraría de la verdad horas después.
     */
    fun avisoDeDiferir(diferida: MarcaDiferida, persistida: Boolean): Aviso =
        if (persistida) Aviso.EnEspera(detalleDiferida(diferida))
        else Aviso.SinEspera(DETALLE_NO_SE_PUDO_DIFERIR)

    /** Qué corresponde hacer con lo que haya pendiente, ahora mismo. */
    sealed interface Decision {
        /** No hay nada esperando; no hay nada que hacer. */
        object SinDiferida : Decision

        /** La ventana sigue abierta: corresponde ejecutar la marca de verdad. */
        data class Vigente(val diferida: MarcaDiferida) : Decision

        /** La ventana se cerró sin desbloqueo: corresponde dejar constancia y avisar. */
        data class Vencida(val diferida: MarcaDiferida) : Decision
    }

    /**
     * La [MarcaDiferida] que corresponde registrar al encontrar la pantalla
     * bloqueada.
     *
     * El ancla es [Reloj.ahora] —el instante en que se observó la pantalla
     * bloqueada— y no el horario configurado por el usuario. Es deliberado, y la
     * razón es la ventana más que el texto: anclar `expiraEn` a un horario que
     * quizá ya pasó puede producir una diferida que nace vencida (una alarma
     * entregada con 70 min de retraso daría una ventana ya cerrada), un estado
     * nuevo y raro que habría que manejar aparte. Con el ancla en el momento de
     * ejecución, "una hora de espera" significa siempre una hora de espera real
     * desde que empezó la espera. Además es lo único verdadero: a las 08:47 lo que
     * se observó bloqueado fue las 08:47. El riesgo de deriva está acotado — la
     * cadena usa `setExactAndAllowWhileIdle` con `USE_EXACT_ALARM`, así que el
     * retraso es de segundos — y el camino de reintento, que legítimamente ocurre
     * a una hora distinta de la programada, también queda bien anclado.
     *
     * Si ya había una del mismo tipo esperando, se conserva TAL CUAL. El caso que
     * esto cubre es real: el usuario desbloquea, se dispara la ejecución, y la
     * pantalla vuelve a bloquearse antes de que el servicio alcance a leer el
     * árbol. Si cada re-diferimiento abriera una ventana nueva, la espera se
     * podría extender indefinidamente a punta de desbloqueos cortos y la marca de
     * las 08:00 seguiría "viva" a las 20:00 — exactamente lo que [VENTANA] existe
     * para impedir. La ventana la fija el primer diferimiento y nadie la mueve.
     */
    fun diferir(existente: MarcaDiferida?, tipo: MarkType, reloj: Reloj): MarcaDiferida {
        existente?.takeIf { it.tipo == tipo }?.let { return it }
        val ahora = reloj.ahora()
        return MarcaDiferida(tipo, ahora, ahora.plus(VENTANA))
    }

    /**
     * Única puerta de decisión sobre lo pendiente, compartida por los dos caminos
     * que la consultan (el desbloqueo y la alarma de expiración) para que no haya
     * dos nociones distintas de "sigue viva".
     *
     * El borde es inclusivo hacia [Decision.Vencida]: la alarma de expiración se
     * arma justo en `expiraEn`, así que si ese instante contara como vigente la
     * alarma no encontraría nada que cerrar y la ventana se quedaría abierta sin
     * anunciar su propio cierre.
     */
    fun evaluar(diferida: MarcaDiferida?, reloj: Reloj): Decision {
        val d = diferida ?: return Decision.SinDiferida
        return if (reloj.ahora().isBefore(d.expiraEn)) Decision.Vigente(d) else Decision.Vencida(d)
    }

    /** Texto de la fila y la notificación que deja una marca puesta en espera. */
    fun detalleDiferida(diferida: MarcaDiferida): String =
        "$PREFIJO_DIFERIDA la pantalla estaba bloqueada a las ${hora(diferida.diferidaEn)}, " +
            "y Buk no se puede leer con el teléfono bloqueado. La ${diferida.tipo.textoVisible} " +
            "se marcará apenas desbloquees el teléfono, hasta las ${hora(diferida.expiraEn)}."

    /**
     * Texto de la fila final cuando la ventana se cerró sin que hubiera desbloqueo.
     *
     * "que quedó en espera desde las HH:mm" y no "de las HH:mm" (residual de la
     * revisión): [MarcaDiferida.diferidaEn] es el instante en que se vio la pantalla
     * bloqueada —ver [diferir], donde el ancla es [Reloj.ahora] y no el horario
     * configurado— así que "la Entrada de las 08:47" le atribuía a la marca un
     * horario que el usuario nunca configuró. En el caso real (entrada de las 08:00
     * que se difiere a las 08:47, porque la alarma la despachó un reintento) la
     * frase anterior era, literalmente, falsa. Esta dice lo único que ese campo
     * sabe: desde cuándo está esperando.
     */
    fun detalleVencida(diferida: MarcaDiferida): String =
        "No se marcó la ${diferida.tipo.textoVisible} que quedó en espera desde las " +
            "${hora(diferida.diferidaEn)}: el teléfono siguió bloqueado hasta las " +
            "${hora(diferida.expiraEn)} y la espera venció. Verifica manualmente en Buk."

    private fun hora(cuando: java.time.ZonedDateTime): String = cuando.format(HORA)

    private val HORA: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
}
