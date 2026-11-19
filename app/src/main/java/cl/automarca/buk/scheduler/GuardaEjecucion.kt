package cl.automarca.buk.scheduler

import cl.automarca.buk.data.MarkLogEntry
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Reloj
import cl.automarca.buk.domain.Resultado
import cl.automarca.buk.domain.Settings
import cl.automarca.buk.domain.ZONA
import java.time.Instant
import java.time.ZonedDateTime

/**
 * Guardas puras que [EjecucionService] consulta justo antes de tocar la app de
 * Buk — Critical 1 de la revisión de la Tarea 10: el reintento programado por
 * alarma puede sobrevivir a que, mientras esperaba, el usuario deshabilite la
 * automatización, la pause, o ya haya marcado por otra vía (el botón manual de
 * la Tarea 11, que también pasa por acá). Por eso el chequeo se hace con el
 * estado *actual*, no con el que había cuando se armó el reintento — y no solo
 * para el camino de reintento: cualquier disparo (incluido el normal) respeta
 * estas guardas.
 *
 * Deliberadamente puras: sin `Context`, sin Room, sin `AlarmManager`. Son
 * testeables en JVM sin Robolectric ni dispositivo. [evaluar] es la función que
 * [EjecucionService.ejecutarYRegistrar] llama de verdad — no hay una copia
 * paralela en el servicio; el servicio solo interpreta el [ResultadoEvaluacion]
 * que esto devuelve.
 */
object GuardaEjecucion {

    /**
     * Prefijo común de los tres detalles de abstención. La UI lo usa para distinguir
     * una abstención deliberada de un resultado real (B1 de la revisión final):
     * [ResultadoEvaluacion.Abstenerse] reutiliza `Resultado.FALLO` y `Resultado.EXITO`
     * —cinco desenlaces reales metidos en tres constantes— porque ese enum lo
     * consumen la política de reintento y la guarda de duplicados, y cambiarlo sería
     * peor. El acoplamiento existe igual; esta constante lo hace explícito en vez de
     * dejarlo como una comparación de texto suelta en la capa de UI.
     */
    const val PREFIJO_ABSTENCION = "No se intentó:"

    /** Resultado de decidir si corresponde tocar la app de Buk ahora mismo. */
    sealed interface ResultadoEvaluacion {
        /** Hay que ejecutar la automatización de verdad. */
        object Proceder : ResultadoEvaluacion

        /** No hay que tocar nada; esto es lo que hay que dejar registrado y notificar. */
        data class Abstenerse(val resultado: Resultado, val detalle: String) : ResultadoEvaluacion

        /**
         * No se puede marcar ahora porque la pantalla está bloqueada, pero tampoco
         * es un fallo: hay que dejar la marca esperando un desbloqueo. Caso
         * distinto de [Abstenerse] — una abstención cierra el asunto, esto lo deja
         * abierto con una ventana y una alarma que la cierra. Ver [PoliticaDiferida].
         */
        object Diferir : ResultadoEvaluacion
    }

    /**
     * Única puerta de entrada: decide si [EjecucionService] debe ejecutar la
     * automatización para [tipo] o abstenerse, y por qué. Revisión de la Tarea 10
     * (ronda 2): antes esto eran dos `return` sueltos en el servicio — cada uno
     * saltándose el `finally` que reprograma la siguiente marca (el bug nuevo que
     * encontró la revisión). Centralizar la decisión acá, como un valor y no como
     * un efecto (`return`), hace que el servicio no tenga forma de "olvidarse" de
     * reprogramar: solo recibe un [ResultadoEvaluacion] y decide qué registrar y
     * notificar, pero el `finally` que reprograma envuelve todos los casos por igual.
     *
     * [pantallaBloqueada] es explícito y sin valor por defecto a propósito: es una
     * entrada de una decisión de seguridad, y un `false` por omisión convertiría
     * silenciosamente cualquier llamador nuevo en "intenta igual, aunque esté
     * bloqueado". El orden del `when` ES la precedencia, y la línea que más importa
     * es que [yaMarcadoHoy] va ANTES que [pantallaBloqueada]: si el usuario ya marcó
     * por otra vía, la diferida no debe ni crearse — una marca no se despacha dos
     * veces, y una espera armada sobre una marca que ya ocurrió es justo el camino
     * a despacharla dos veces.
     *
     * [recibeDesbloqueos] es `BukAccessibilityService.recibeDesbloqueos`: el estado
     * REAL del registro del receptor de `ACTION_USER_PRESENT`, no `instancia != null`
     * (residual de la revisión — el registro se traga su propio throw, así que la
     * instancia puede estar viva sin receptor, y diferir ahí es prometer una espera
     * que nadie puede cumplir). Entra como dato y no se consulta acá para que esto
     * siga siendo puro y probable en JVM.
     */
    fun evaluar(
        settings: Settings,
        tipo: MarkType,
        entries: List<MarkLogEntry>,
        reloj: Reloj,
        pantallaBloqueada: Boolean,
        recibeDesbloqueos: Boolean,
    ): ResultadoEvaluacion = when {
        !settings.habilitado ->
            ResultadoEvaluacion.Abstenerse(
                Resultado.FALLO,
                "$PREFIJO_ABSTENCION la automatización está deshabilitada.",
            )

        pausadoHoy(settings, reloj) ->
            ResultadoEvaluacion.Abstenerse(
                Resultado.FALLO,
                "$PREFIJO_ABSTENCION la automatización está pausada hasta " +
                    "${settings.pausadoHasta} inclusive.",
            )

        yaMarcadoHoy(entries, tipo, reloj) ->
            ResultadoEvaluacion.Abstenerse(
                Resultado.EXITO,
                "$PREFIJO_ABSTENCION ya hay un intento de ${tipo.textoVisible} hoy (confirmado o sin " +
                    "confirmar). Si fue sin confirmar, verifica manualmente en Buk.",
            )

        // Último, después de todas las guardas: solo se difiere lo que de verdad
        // correspondía marcar. Medido en hardware el 2026-11-18 — bloqueado, la
        // automatización falló 3 de 3 gastando ~16 s cada vez (el árbol de
        // accesibilidad del WebView de Buk no se puebla tras el keyguard);
        // desbloqueado, 2 de 2 en menos de 7 s. Intentarlo igual no es "intentar":
        // es gastar 16 s para escribir un FALLO que miente sobre lo que pasó.
        //
        // Pero SOLO si hay un receptor de ACTION_USER_PRESENT registrado de verdad
        // (Important 1 de la revisión, y su residual): ese receptor vive dentro del
        // servicio de accesibilidad, así que sin él la diferida es inalcanzable — y
        // "sin él" incluye el caso de un servicio conectado cuyo registerReceiver
        // falló, que es por lo que esto NO es `instancia != null`. El usuario leería
        // "se marcará apenas desbloquees" en un canal de importancia baja y se
        // enteraría de la verdad una hora después. Sin servicio, el camino que ya
        // existía es estrictamente mejor: un SERVICIO_NO_ACTIVO inmediato, visible,
        // con su reintento de 2 minutos. Caer a `Proceder` es precisamente caer a
        // ese camino.
        pantallaBloqueada && recibeDesbloqueos -> ResultadoEvaluacion.Diferir

        else -> ResultadoEvaluacion.Proceder
    }

    /** `true` si la automatización no debería tocar nada ahora mismo. */
    fun debeAbstenerse(settings: Settings, reloj: Reloj): Boolean =
        !settings.habilitado || pausadoHoy(settings, reloj)

    private fun pausadoHoy(settings: Settings, reloj: Reloj): Boolean {
        val hasta = settings.pausadoHasta ?: return false
        return !reloj.ahora().toLocalDate().isAfter(hasta)
    }

    /**
     * `true` si hoy ya hay, para [tipo], en [entries]: un EXITO *real* (no de
     * ensayo), o un INDETERMINADO.
     *
     * Elección deliberada sobre INDETERMINADO (revisión de la Tarea 10, ronda 2):
     * un INDETERMINADO significa que el tap se despachó pero no se pudo confirmar
     * el cambio en pantalla — puede ser una marca real que simplemente no se
     * verificó. Contarlo acá bloquea un segundo intento el mismo día (manual o un
     * disparo que quedó encolado), consistente con el sesgo del proyecto: "ante la
     * duda, no marcar" — marcar dos veces es peor que no marcar. El costo es que un
     * FALLO genuino que por error quedara registrado como INDETERMINADO no podría
     * reintentarse manualmente ese mismo día; la notificación de abstención (ver
     * [evaluar]) es la vía de escape: le dice al usuario que verifique en Buk.
     */
    fun yaMarcadoHoy(entries: List<MarkLogEntry>, tipo: MarkType, reloj: Reloj): Boolean {
        val hoy = reloj.ahora().toLocalDate()
        return entries.any { e ->
            e.tipo == tipo &&
                esMismoDia(e.epochMillis, hoy) &&
                (
                    (e.resultado == Resultado.EXITO && !e.modoEnsayo) ||
                        e.resultado == Resultado.INDETERMINADO
                    )
        }
    }

    private fun esMismoDia(epochMillis: Long, dia: java.time.LocalDate): Boolean =
        ZonedDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZONA).toLocalDate() == dia
}
