package cl.automarca.buk.scheduler

import android.content.Context
import cl.automarca.buk.data.AppDatabase
import cl.automarca.buk.data.DiferidoRepository
import cl.automarca.buk.data.DiferidoRepositoryPrefs
import cl.automarca.buk.data.MarkLogEntry
import cl.automarca.buk.data.SettingsRepositoryPrefs
import cl.automarca.buk.domain.MarcaDiferida
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Reloj
import cl.automarca.buk.domain.RelojSistema
import cl.automarca.buk.domain.Resultado
import cl.automarca.buk.notify.Notifier
import kotlinx.coroutines.runBlocking

/**
 * Lo que [GestorDiferidas] necesita de Android, detrás de una costura.
 *
 * No es abstracción por gusto: los tres efectos que sostienen las propiedades de
 * seguridad de esta función —despachar una sola vez, rearmar el cierre de la
 * ventana, y no dejar nada en silencio— solo son observables si se pueden
 * sustituir por dobles. Sin esto, `GestorDiferidas` sería la única pieza de la
 * cadena sin una sola prueba ejecutada, y es justo donde vive el orden
 * "consumir antes de despachar".
 */
internal interface EntornoDiferidas {
    fun programarExpiracion(diferida: MarcaDiferida)
    fun cancelarExpiracion(tipo: MarkType)

    /** Arranca la ejecución real de la marca. Puede lanzar. */
    fun despachar(tipo: MarkType)

    /** Fila final + notificación de fallo: esta marca ya no va a ocurrir. */
    fun registrarFinal(diferida: MarcaDiferida, detalle: String)

    /** Baja el aviso de "en espera hasta desbloquear" de la barra de notificaciones. */
    fun cancelarAvisoDeEspera(tipo: MarkType)
}

/**
 * El pegamento de la marca diferida: lee el estado persistido, le pregunta a
 * [PoliticaDiferida] qué corresponde, y ejecuta esa decisión (despachar la marca,
 * escribir la fila final, rearmar la alarma de cierre).
 *
 * Sin ninguna decisión propia — toda la lógica decidible vive en
 * [PoliticaDiferida], que es pura. Lo que queda acá es ORDEN de efectos, y el
 * orden es exactamente lo que importa: "consumir antes de despachar" y "solo
 * despachar si consumir tuvo éxito" son las dos líneas que impiden que una marca
 * se despache dos veces. Por eso [EntornoDiferidas] existe: para que ese orden
 * esté probado y no solo documentado.
 *
 * Dos llamadores, un solo cuerpo: el receptor de `ACTION_USER_PRESENT` que vive
 * en [cl.automarca.buk.automation.BukAccessibilityService] y la alarma de
 * [ExpiracionReceiver]. Que compartan [consumir] no es comodidad: es lo que
 * impide que existan dos nociones distintas de "esta diferida ya se usó".
 */
internal class GestorDiferidas(
    private val diferidas: DiferidoRepository,
    private val entorno: EntornoDiferidas,
    private val reloj: Reloj,
) {

    constructor(context: Context) : this(
        DiferidoRepositoryPrefs(context.applicationContext),
        EntornoAndroid(context.applicationContext),
        RelojSistema,
    )

    /**
     * Deja la marca de [tipo] esperando un desbloqueo y devuelve qué corresponde
     * decirle al usuario.
     *
     * Vive acá y no en [EjecucionService] (residual de la revisión): el servicio es
     * código Android que ninguna prueba JVM puede ejecutar, así que mientras este
     * `guardar` estuviera allá, la mitad "escribir" del contrato de disco
     * —`guardar` devuelve el `commit()`, y "no lanzó" no es "quedó escrito"— era
     * documentación sin prueba. `borrar` ya tenía la suya en [consumir]; esto le da
     * la propia a `guardar`, con el mismo doble y la misma costura. El servicio
     * queda solo con lo que le toca: escribir la fila y elegir el canal.
     *
     * No arma la alarma de cierre: el `finally` de [EjecucionService] llama a
     * `programarSiguiente` —que barre el espacio de expiración— y justo después a
     * [rearmarExpiraciones], que arma la de ESTA y la de cualquier otra pendiente.
     * Armarla acá sería armarla para que ese `cancelarTodo` se la lleve.
     */
    fun diferir(tipo: MarkType): PoliticaDiferida.Aviso {
        // La pendiente se lee con runCatching: si falla la lectura se trata como "no
        // había ninguna", que abre una ventana nueva. Es el peor caso aceptable (una
        // espera un poco más larga), y la alternativa —no diferir— es peor.
        val existente = runCatching { diferidas.pendiente(tipo) }.getOrNull()
        val diferida = PoliticaDiferida.diferir(existente, tipo, reloj)
        val persistida = runCatching { diferidas.guardar(diferida) }.getOrDefault(false)
        return PoliticaDiferida.avisoDeDiferir(diferida, persistida)
    }

    /**
     * El usuario acaba de desbloquear: corre lo que esté esperando.
     *
     * Recorre ambos tipos porque entrada y salida pueden estar diferidas a la vez.
     * Cada tipo va en su propio `runCatching`: que uno falle no puede llevarse al
     * otro.
     */
    fun alDesbloquear() {
        MarkType.entries.forEach { tipo -> runCatching { alDesbloquear(tipo) } }
    }

    private fun alDesbloquear(tipo: MarkType) {
        when (val decision = PoliticaDiferida.evaluar(diferidas.pendiente(tipo), reloj)) {
            PoliticaDiferida.Decision.SinDiferida -> Unit

            is PoliticaDiferida.Decision.Vigente ->
                // Se consume ANTES de despachar, y solo se despacha si consumir tuvo
                // éxito. `ACTION_USER_PRESENT` puede llegar dos veces (y el usuario
                // puede bloquear y desbloquear de nuevo en segundos); si el borrado
                // ocurriera después del despacho, dos entregas producirían dos
                // ejecuciones y, con suerte de milisegundos, dos taps. Una marca no
                // se despacha dos veces: ante la duda, no marcar.
                if (consumir(tipo)) {
                    // esReintento = false: es el primer intento real de esta marca, y
                    // si falla merece el reintento de 2 minutos que tendría cualquier
                    // otra. La guarda de duplicados (incluido yaMarcadoHoy, por si el
                    // usuario marcó a mano mientras tanto) la vuelve a aplicar
                    // GuardaEjecucion dentro del servicio, con el estado de ESE
                    // instante.
                    //
                    // El onFailure NO es decorativo: la diferida ya se consumió y su
                    // alarma de cierre ya se canceló, así que si el arranque del
                    // servicio lanza y nadie lo registra, esta marca desaparece sin
                    // dejar rastro — justo el silencio que el proyecto no se permite.
                    // Este es el único frame que le queda.
                    runCatching { entorno.despachar(tipo) }
                        .onFailure { entorno.registrarFinal(decision.diferida, NO_SE_PUDO_DESPACHAR) }
                }

            is PoliticaDiferida.Decision.Vencida -> cerrarVencida(decision.diferida)
        }
    }

    /**
     * La ventana de [tipo] llegó a su fin. Si sigue pendiente, esto es lo último
     * que va a pasar con esa marca, y tiene que quedar dicho.
     */
    fun alExpirar(tipo: MarkType) {
        when (val decision = PoliticaDiferida.evaluar(diferidas.pendiente(tipo), reloj)) {
            PoliticaDiferida.Decision.SinDiferida -> Unit

            // La alarma llegó antes de tiempo (el reloj del sistema se movió hacia
            // atrás; `setExactAndAllowWhileIdle` llega tarde, no temprano, pero el
            // reloj sí puede retroceder). No se escribe la fila final —la ventana
            // sigue abierta— pero tampoco se deja sin alarma: se rearma, para que el
            // cierre siga teniendo quién lo anuncie.
            is PoliticaDiferida.Decision.Vigente ->
                runCatching { entorno.programarExpiracion(decision.diferida) }

            is PoliticaDiferida.Decision.Vencida -> cerrarVencida(decision.diferida)
        }
    }

    private fun cerrarVencida(diferida: MarcaDiferida) {
        if (consumir(diferida.tipo)) {
            entorno.registrarFinal(diferida, PoliticaDiferida.detalleVencida(diferida))
        }
    }

    /**
     * Rearma la alarma de cierre de toda diferida pendiente.
     *
     * Existe porque `AlarmManager` pierde las alarmas en tres momentos que no
     * tocan el estado persistido: `cancelarTodo()` (que barre también el espacio de
     * expiración — ver [AlarmManagerGateway.cancelarTodo]), el reinicio del
     * teléfono y el reemplazo del paquete. Llamarlo después de cada
     * `programarSiguiente` hace que cualquiera de esos tres eventos repare la
     * alarma en vez de dejar una ventana que nunca se cierra.
     *
     * Idempotente: `FLAG_UPDATE_CURRENT` reemplaza, no acumula.
     */
    fun rearmarExpiraciones() {
        runCatching { diferidas.pendientes().forEach(entorno::programarExpiracion) }
    }

    /**
     * Marca la diferida de [tipo] como usada. Devuelve `false` si no se pudo —y en
     * ese caso el llamador NO debe actuar: sin la garantía de que el estado quedó
     * borrado en disco, actuar es arriesgar un segundo despacho de la misma marca.
     *
     * El costo de devolver `false` está acotado: si el borrado falló, la diferida
     * sigue pendiente y su alarma de expiración sigue armada, así que la marca
     * terminará anunciándose igual cuando la ventana se cierre. Silenciosa no queda.
     */
    private fun consumir(tipo: MarkType): Boolean {
        // `getOrDefault(false)` y no `isSuccess` (Important 3 de la revisión): en la
        // ronda 1 esto descartaba el resultado de `borrar` y devolvía `true` pase lo
        // que pase, así que la guarda documentada —"solo despachar si el borrado
        // llegó a disco"— no existía. `borrar` devuelve el `commit()`: "no lanzó" y
        // "quedó escrito" son cosas distintas, y acá solo sirve la segunda.
        if (!runCatching { diferidas.borrar(tipo) }.getOrDefault(false)) return false

        // Después del borrado, y cada uno por separado: estos dos son recuperables
        // (una alarma de más escribiría una fila final sobrante; un aviso de más es
        // cosmético), mientras que perder el borrado no lo es. Que fallen no cambia
        // que la diferida YA está consumida.
        runCatching { entorno.cancelarExpiracion(tipo) }
        // Baja "en espera hasta desbloquear" de la barra: esa espera terminó. Sin
        // esto el aviso queda ahí para siempre, junto a "no se pudo marcar" o a la
        // notificación de la marca que sí ocurrió — dos estados contradictorios de
        // la misma marca.
        runCatching { entorno.cancelarAvisoDeEspera(tipo) }
        return true
    }

    private companion object {
        const val NO_SE_PUDO_DESPACHAR =
            "Se desbloqueó el teléfono pero no se pudo iniciar la marca que estaba en espera. " +
                "Verifica manualmente en Buk."
    }
}

/** La implementación real de [EntornoDiferidas]: `AlarmManager`, Room y notificaciones. */
internal class EntornoAndroid(private val app: Context) : EntornoDiferidas {

    private val alarmas = AlarmManagerGateway(app)

    override fun programarExpiracion(diferida: MarcaDiferida) = alarmas.programarExpiracion(diferida)

    override fun cancelarExpiracion(tipo: MarkType) = alarmas.cancelarExpiracion(tipo)

    override fun despachar(tipo: MarkType) =
        EjecucionCoordinator.obtener(app).disparar(tipo, esReintento = false)

    override fun cancelarAvisoDeEspera(tipo: MarkType) = Notifier(app).cancelarDiferida(tipo)

    /**
     * `Resultado.FALLO` y un [detalle] SIN el prefijo de [PoliticaDiferida]: ya no
     * hay nada en espera, y el historial tiene que leerse "No se pudo marcar"
     * —porque es la verdad— y no "Diferida hasta desbloquear" para siempre. Canal
     * de fallo, no de abstención: enterarse de que la entrada de las 08:00 no
     * existe es urgente y hay que corregirlo el mismo día.
     *
     * Cada paso en su propio `runCatching`, igual que en `AlarmReceiver.recuperar`:
     * esto es el último frame que le queda a esa marca.
     */
    override fun registrarFinal(diferida: MarcaDiferida, detalle: String) = runBlocking {
        val ensayo = runCatching { SettingsRepositoryPrefs(app).cargar().modoEnsayo }.getOrNull() ?: false
        runCatching {
            AppDatabase.obtener(app).marcas().insertar(
                MarkLogEntry(
                    epochMillis = System.currentTimeMillis(),
                    tipo = diferida.tipo,
                    modoEnsayo = ensayo,
                    resultado = Resultado.FALLO,
                    detalle = detalle,
                    duracionMs = 0,
                ),
            )
        }
        runCatching { Notifier(app).notificarFallo(diferida.tipo, detalle) }
        Unit
    }
}
