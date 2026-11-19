package cl.automarca.buk.scheduler

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import cl.automarca.buk.domain.MarkType

/**
 * Cierra la ventana de espera de una marca diferida.
 *
 * Receptor propio y no una rama más de [AlarmReceiver] por dos razones. La
 * primera es de seguridad: este camino NO debe poder terminar en un tap, y
 * separarlo lo hace estructural en vez de depender de un `if` correcto dentro del
 * receptor que sí marca. La segunda es de `PendingIntent`: el componente destino
 * forma parte de la identidad de un `PendingIntent`, así que con un receptor
 * distinto la alarma de expiración no puede colisionar con la de marcar ni
 * siquiera por accidente de request codes.
 *
 * El trabajo es corto (una fila en Room y una notificación), muy por debajo de lo
 * que `goAsync()` sostiene, así que acá no hace falta un servicio en primer plano
 * — a diferencia de [AlarmReceiver], donde la automatización dura 30 s o más.
 *
 * Todo dentro de `runCatching`: si esto lanza, el proceso se cae y el usuario
 * nunca se entera de que su marca no ocurrió. Es justamente la notificación que
 * no puede faltar.
 */
class ExpiracionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION) return
        val tipo = intent.getStringExtra(EXTRA_TIPO)
            ?.let { runCatching { MarkType.valueOf(it) }.getOrNull() }
            ?: return

        val pendingResult = goAsync()
        try {
            runCatching { GestorDiferidas(context).alExpirar(tipo) }
        } finally {
            pendingResult.finish()
        }
    }

    companion object {
        const val EXTRA_TIPO = "tipo"
        const val ACTION = "cl.automarca.buk.EXPIRO_DIFERIDA"

        fun intentPara(context: Context, tipo: MarkType): Intent =
            Intent(context, ExpiracionReceiver::class.java).apply {
                action = ACTION
                putExtra(EXTRA_TIPO, tipo.name)
            }
    }
}
