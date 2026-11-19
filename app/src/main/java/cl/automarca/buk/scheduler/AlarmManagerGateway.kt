package cl.automarca.buk.scheduler

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import cl.automarca.buk.domain.MarcaDiferida
import cl.automarca.buk.domain.MarkRequest
import cl.automarca.buk.domain.MarkType

class AlarmManagerGateway(private val context: Context) : AlarmGateway {

    private val alarmManager =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    override fun programar(req: MarkRequest) {
        alarmManager.setExactAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            req.programadaPara.toInstant().toEpochMilli(),
            pendingIntent(req.tipo),
        )
    }

    /**
     * Cancela TODO lo pendiente de ambos tipos: la marca regularmente programada,
     * cualquier reintento armado, y el cierre de cualquier ventana de marca
     * diferida. Critical 1 de la revisión de la Tarea 10: antes este método solo
     * tocaba el espacio regular, así que un reintento armado por
     * [programarReintento] no se cancelaba nunca — ni al deshabilitar la
     * automatización, ni al pausarla, ni al correr cualquier otra marca (que
     * siempre termina llamando a este método vía `MarkScheduler.programarSiguiente`).
     * Eso dejaba un camino concreto a una marca duplicada.
     *
     * Itera literalmente sobre [AlarmRequestCodes.espacios] — no una copia
     * paralela — para que el test de esa lista (ronda 2 de la revisión) pruebe
     * exactamente lo que esto barre, no una aproximación.
     *
     * Consecuencia para la marca diferida: como esto barre también el espacio de
     * expiración, cualquiera que llame a `programarSiguiente` (toda ejecución, el
     * arranque, un cambio de opciones) desarma las expiraciones vigentes. Por eso
     * [GestorDiferidas.rearmarExpiraciones] se llama DESPUÉS de cada
     * `programarSiguiente`, igual que [programarReintento] se arma después del
     * `finally` de [EjecucionService].
     */
    override fun cancelarTodo() {
        AlarmRequestCodes.espacios().forEach { (tipo, espacio) ->
            alarmManager.cancel(pendingIntentPara(tipo, espacio))
        }
    }

    /**
     * Reintento como alarma de un solo disparo (no `Handler.postDelayed`): el proceso
     * puede morir entre el fallo y los 2 minutos de espera, así que el reintento tiene
     * que sobrevivir a eso igual que una marca programada. Usa su propio espacio de
     * request codes ([AlarmRequestCodes.Espacio.REINTENTO]) para no colisionar con el
     * espacio regular — pero sigue siendo cancelado por [cancelarTodo], ver arriba.
     */
    fun programarReintento(tipo: MarkType, enMs: Long) {
        alarmManager.setExactAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            System.currentTimeMillis() + enMs,
            pendingIntentPara(tipo, AlarmRequestCodes.Espacio.REINTENTO),
        )
    }

    /**
     * Arma el cierre de la ventana de espera de [diferida].
     *
     * Sin esta alarma la ventana no anunciaría su propio cierre: el usuario
     * desbloquearía a las 20:00 y recién ahí se enteraría de que la marca de las
     * 08:00 nunca ocurrió. Es la mitad de "una marca omitida nunca es silenciosa"
     * que el desbloqueo no puede cubrir, justamente porque el desbloqueo es lo que
     * no pasó.
     *
     * Idempotente: mismo request code ⇒ `FLAG_UPDATE_CURRENT` reemplaza la alarma
     * anterior de ese tipo en vez de acumular una segunda.
     */
    fun programarExpiracion(diferida: MarcaDiferida) {
        alarmManager.setExactAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            diferida.expiraEn.toInstant().toEpochMilli(),
            pendingIntentPara(diferida.tipo, AlarmRequestCodes.Espacio.EXPIRACION),
        )
    }

    /** Cancela el cierre de ventana de [tipo]: su diferida ya se consumió. */
    fun cancelarExpiracion(tipo: MarkType) {
        alarmManager.cancel(pendingIntentPara(tipo, AlarmRequestCodes.Espacio.EXPIRACION))
    }

    private fun pendingIntent(tipo: MarkType): PendingIntent =
        pendingIntentPara(tipo, AlarmRequestCodes.Espacio.REGULAR)

    private fun pendingIntentPara(tipo: MarkType, espacio: AlarmRequestCodes.Espacio): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            AlarmRequestCodes.codigo(tipo, espacio),
            intentDe(tipo, espacio),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    /**
     * El `Intent` de cada espacio. REGULAR y REINTENTO difieren solo en un extra
     * —que `Intent.filterEquals` ignora— y lo que de verdad los separa es el
     * request code; EXPIRACION además va a otro receptor, porque su trabajo no es
     * marcar sino cerrar una ventana, y no debe tener forma de terminar en un tap.
     */
    private fun intentDe(tipo: MarkType, espacio: AlarmRequestCodes.Espacio): Intent =
        when (espacio) {
            AlarmRequestCodes.Espacio.REGULAR ->
                AlarmReceiver.intentPara(context, tipo, esReintento = false)

            AlarmRequestCodes.Espacio.REINTENTO ->
                AlarmReceiver.intentPara(context, tipo, esReintento = true)

            AlarmRequestCodes.Espacio.EXPIRACION ->
                ExpiracionReceiver.intentPara(context, tipo)
        }
}
