package cl.automarca.buk.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.media.AudioAttributes
import android.media.RingtoneManager
import androidx.core.app.NotificationCompat
import cl.automarca.buk.domain.MarkOutcome
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Resultado

class Notifier(private val context: Context) {

    private val manager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        // El canal de éxito vivía en IMPORTANCE_LOW, o sea mudo: la entrada o la
        // salida —lo único que el usuario está esperando— era el único desenlace que
        // ocurría en silencio, mientras duda y fallo ya sonaban por su
        // IMPORTANCE_HIGH. Sube a IMPORTANCE_DEFAULT: suena y vibra, pero no irrumpe
        // como heads-up, porque la marca ya ocurrió y no hay nada que decidir.
        //
        // El id es nuevo a propósito. La importancia de un canal es inmutable una vez
        // creado —el sistema ignora el valor de las llamadas siguientes para respetar
        // lo que el usuario haya ajustado a mano—, así que reusar "marcas_exito"
        // habría dejado mudas para siempre justo las instalaciones que ya existen. Se
        // borra el canal viejo para no dejar dos "Marcas exitosas" en los ajustes del
        // sistema, uno de ellos muerto.
        manager.deleteNotificationChannel(CANAL_EXITO_LEGADO)
        listOf(
            NotificationChannel(CANAL_EXITO, "Marcas exitosas", NotificationManager.IMPORTANCE_DEFAULT)
                .apply {
                    // Explícito y no heredado de la importancia: deja el sonido
                    // anclado al canal, y declara que esto es un evento de
                    // notificación — así respeta el modo silencio, el volumen de
                    // notificaciones y el No molestar del teléfono, que es lo que
                    // corresponde para algo que suena a las 09:00 y a las 18:00.
                    setSound(
                        RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                        AudioAttributes.Builder()
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .setUsage(AudioAttributes.USAGE_NOTIFICATION_EVENT)
                            .build(),
                    )
                    enableVibration(true)
                },
            NotificationChannel(CANAL_DUDA, "Marcas sin confirmar", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(CANAL_FALLO, "Marcas fallidas", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(CANAL_INFO, "Marcas no intentadas", NotificationManager.IMPORTANCE_LOW),
        ).forEach(manager::createNotificationChannel)
    }

    fun notificar(tipo: MarkType, outcome: MarkOutcome) {
        val canal = when (outcome.resultado) {
            Resultado.EXITO -> CANAL_EXITO
            Resultado.INDETERMINADO -> CANAL_DUDA
            Resultado.FALLO -> CANAL_FALLO
        }
        // Ensayo también resuelve a Resultado.EXITO (nada se tocó de verdad), así que
        // se distingue del éxito real ANTES de mirar outcome.resultado — si no, el
        // título dice "marcada" en modo ensayo (el modo por defecto de la app) cuando
        // no se tocó nada. El cuerpo (outcome.detalle) ya lo aclaraba; el título no.
        val titulo = when {
            outcome is MarkOutcome.Ensayo -> "${tipo.textoVisible}: ensayo (no se tocó nada)"
            outcome.resultado == Resultado.EXITO -> "${tipo.textoVisible} marcada"
            outcome.resultado == Resultado.INDETERMINADO -> "${tipo.textoVisible}: sin confirmar"
            else -> "${tipo.textoVisible}: no se pudo marcar"
        }
        val notificacion = NotificationCompat.Builder(context, canal)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(titulo)
            .setContentText(outcome.detalle)
            .setStyle(NotificationCompat.BigTextStyle().bigText(outcome.detalle))
            .setAutoCancel(true)
            .build()
        manager.notify(tipo.ordinal, notificacion)
    }

    /**
     * Informa que, deliberadamente, no se intentó marcar [tipo] (automatización
     * deshabilitada/pausada, ya había una marca hoy, o el servicio en primer
     * plano no pudo arrancar) — revisión de la Tarea 10, ronda 2: antes esos
     * caminos eran completamente silenciosos. Canal de baja importancia porque es
     * información, no una alarma — el proyecto siempre notifica cuando NO marca,
     * para que el usuario pueda corregirlo el mismo día si corresponde.
     */
    fun notificarAbstencion(tipo: MarkType, mensaje: String) {
        val notificacion = NotificationCompat.Builder(context, CANAL_INFO)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("${tipo.textoVisible}: no se intentó")
            .setContentText(mensaje)
            .setStyle(NotificationCompat.BigTextStyle().bigText(mensaje))
            .setAutoCancel(true)
            .build()
        // Id distinto del de notificar(): no debe pisar la notificación de resultado.
        manager.notify(ID_ABSTENCION_BASE + tipo.ordinal, notificacion)
    }

    /**
     * La marca quedó esperando un desbloqueo (pantalla bloqueada a la hora
     * programada). Canal de información y no de fallo: nada se perdió todavía, y
     * el usuario no necesita actuar — basta con que desbloquee el teléfono, que es
     * lo que iba a hacer igual. Comparte id con [notificarAbstencion] porque es el
     * mismo renglón de la historia de esa marca: "no se intentó, y por qué".
     */
    fun notificarDiferida(tipo: MarkType, mensaje: String) {
        val notificacion = NotificationCompat.Builder(context, CANAL_INFO)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("${tipo.textoVisible}: en espera hasta desbloquear")
            .setContentText(mensaje)
            .setStyle(NotificationCompat.BigTextStyle().bigText(mensaje))
            .setAutoCancel(true)
            .build()
        manager.notify(ID_ABSTENCION_BASE + tipo.ordinal, notificacion)
    }

    /**
     * Desenlace final y negativo de una marca que no pasó por la máquina de
     * estados, así que no hay un [MarkOutcome] que entregarle a [notificar]: hoy,
     * la ventana de una marca diferida que se cerró sin desbloqueo.
     *
     * Canal de fallo (importancia alta) y no el de abstención: que la entrada de
     * las 08:00 no exista es urgente y hay que corregirlo el mismo día. Mismo id
     * que [notificar] a propósito — es LA notificación de resultado de esa marca,
     * y debe pisar cualquier otra de resultado del mismo tipo.
     */
    fun notificarFallo(tipo: MarkType, mensaje: String) {
        val notificacion = NotificationCompat.Builder(context, CANAL_FALLO)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("${tipo.textoVisible}: no se pudo marcar")
            .setContentText(mensaje)
            .setStyle(NotificationCompat.BigTextStyle().bigText(mensaje))
            .setAutoCancel(true)
            .build()
        manager.notify(tipo.ordinal, notificacion)
    }

    /**
     * Baja el aviso de [notificarDiferida]: esa espera ya se resolvió.
     *
     * Sin esto, "Entrada: en espera hasta desbloquear" se queda en la barra para
     * siempre —vive en `ID_ABSTENCION_BASE + ordinal`, un id distinto del de
     * [notificar] y [notificarFallo]— y el usuario termina viendo "en espera"
     * junto a "no se pudo marcar", dos estados contradictorios de la misma marca.
     *
     * Cancela el id compartido con [notificarAbstencion]: ambos son el renglón
     * "no se intentó, y por qué" de esa marca, y cuando la marca se resuelve
     * ninguno de los dos sigue siendo cierto.
     */
    fun cancelarDiferida(tipo: MarkType) {
        manager.cancel(ID_ABSTENCION_BASE + tipo.ordinal)
    }

    private companion object {
        const val CANAL_EXITO = "marcas_exito_v2"

        /** Canal mudo (IMPORTANCE_LOW) de las versiones anteriores a [CANAL_EXITO]. */
        const val CANAL_EXITO_LEGADO = "marcas_exito"
        const val CANAL_DUDA = "marcas_duda"
        const val CANAL_FALLO = "marcas_fallo"
        const val CANAL_INFO = "marcas_abstencion"
        const val ID_ABSTENCION_BASE = 200
    }
}
