package cl.automarca.buk.scheduler

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import cl.automarca.buk.data.SettingsRepositoryPrefs
import cl.automarca.buk.domain.RelojSistema

/**
 * Rearma la cadena de alarmas cuando Android las borra sin avisarle a nadie más.
 *
 * Dos acciones, no una (revisión final, A1): Android borra las alarmas de la app
 * tanto al reiniciar el teléfono (`BOOT_COMPLETED`) como al reemplazar el paquete
 * (`MY_PACKAGE_REPLACED`, una actualización). Antes solo se escuchaba la primera,
 * así que cada actualización dejaba la cadena muerta para siempre mientras la UI
 * seguía anunciando una "Próxima marca" que nada iba a disparar. El tercer caso —
 * el force-stop, que el gestor de batería de ColorOS puede aplicar solo — no emite
 * ningún broadcast a la propia app, y lo cubre `MainViewModel.init`.
 *
 * Todo el cuerpo va dentro de `runCatching` (A3): este receiver es la recuperación
 * de último recurso; si lanza, el proceso se cae y la recuperación de la
 * recuperación no existe. `cargar()` nullable a propósito — mismo razonamiento que
 * en `EjecucionService`: un `Settings()` por defecto tiene `habilitado=false`, y
 * pasarlo a `programarSiguiente` cancelaría todo lo vigente sin poder calcular un
 * reemplazo.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in ACCIONES) return
        runCatching {
            val settings = SettingsRepositoryPrefs(context).cargar()
            MarkScheduler(RelojSistema, AlarmManagerGateway(context))
                .programarSiguiente(settings)
        }
        // La marca diferida persiste en disco, pero su alarma de cierre no: el
        // reinicio y el reemplazo del paquete la borran igual que a las demás, y
        // `programarSiguiente` de arriba también (cancelarTodo barre el espacio de
        // expiración). Sin esto, apagar el teléfono durante la ventana de espera
        // dejaría una marca esperando un cierre que nunca llegaría — exactamente el
        // silencio que esa alarma existe para evitar. Su propio runCatching: que
        // falle no puede llevarse la reprogramación de la cadena.
        runCatching { GestorDiferidas(context).rearmarExpiraciones() }
    }

    private companion object {
        val ACCIONES = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
        )
    }
}
