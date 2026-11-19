package cl.automarca.buk.scheduler

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import cl.automarca.buk.data.AppDatabase
import cl.automarca.buk.data.MarkLogEntry
import cl.automarca.buk.data.SettingsRepositoryPrefs
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.RelojSistema
import cl.automarca.buk.domain.Resultado
import cl.automarca.buk.notify.Notifier
import kotlinx.coroutines.runBlocking

/**
 * El proceso puede congelarse o morir apenas retorna [onReceive]: la automatización
 * dura 30 s o más, muy por encima de lo que `goAsync()` por sí solo puede sostener
 * (~10 s). Por eso [goAsync] solo sirve para sobrevivir hasta que el servicio en
 * primer plano toma la posta — el `PendingResult` se cierra apenas se le pide a
 * Android que arranque ese servicio, no cuando la automatización termina.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val tipo = intent.getStringExtra(EXTRA_TIPO)
            ?.let { runCatching { MarkType.valueOf(it) }.getOrNull() }
            ?: return
        val esReintento = intent.getBooleanExtra(EXTRA_ES_REINTENTO, false)

        val pendingResult = goAsync()
        try {
            try {
                EjecucionCoordinator.obtener(context).disparar(tipo, esReintento)
            } catch (_: Throwable) {
                // A3 de la revisión final: `startForegroundService` puede lanzar
                // (ForegroundServiceStartNotAllowedException, SecurityException). El
                // `finally` cerraba el PendingResult, pero la excepción seguía
                // escapando de onReceive: proceso caído, nada registrado, nada
                // notificado y la cadena de alarmas cortada para siempre. El servicio
                // guarda la otra mitad de esta misma falla (ver
                // EjecucionService.onStartCommand) — pero si el servicio nunca
                // arranca, esa guarda no corre nunca y este es el único frame que
                // queda. Mismo contrato que allá: dejar constancia, avisar, y
                // reprogramar.
                recuperar(context, tipo)
            }
        } finally {
            // El servicio en primer plano ya tomó la posta: liberar el proceso.
            pendingResult.finish()
        }
    }

    /**
     * Corre síncrono dentro de `onReceive`, con el `goAsync()` todavía abierto: es la
     * única ventana protegida que queda (el servicio en primer plano, la otra, es
     * justo lo que acaba de fallar). Cada paso va en su propio `runCatching` para que
     * el fallo de uno no se lleve a los otros dos — y para que nada escape de nuevo.
     */
    private fun recuperar(context: Context, tipo: MarkType) = runBlocking {
        val mensaje = "No se pudo iniciar la marca; no se intentó. Verifica manualmente en Buk."
        val config = runCatching { SettingsRepositoryPrefs(context).cargar() }.getOrNull()
        runCatching {
            AppDatabase.obtener(context.applicationContext).marcas().insertar(
                MarkLogEntry(
                    epochMillis = System.currentTimeMillis(),
                    tipo = tipo,
                    modoEnsayo = config?.modoEnsayo ?: false,
                    resultado = Resultado.FALLO,
                    detalle = mensaje,
                    duracionMs = 0,
                ),
            )
        }
        runCatching { Notifier(context).notificarAbstencion(tipo, mensaje) }
        // Si cargar() falló no hay config con la que reprogramar sin riesgo: un
        // Settings() por defecto tiene habilitado=false y cancelaría todo lo vigente.
        config?.let {
            runCatching {
                MarkScheduler(RelojSistema, AlarmManagerGateway(context.applicationContext))
                    .programarSiguiente(it)
            }
        }
        // `programarSiguiente` barre también el espacio de expiración (ver
        // AlarmManagerGateway.cancelarTodo), así que si había una marca diferida
        // esperando, este camino de recuperación le acaba de quitar la alarma que
        // iba a anunciar su cierre. Rearmarla es gratis y evita convertir un fallo
        // de arranque en una segunda marca perdida, esta vez en silencio.
        runCatching { GestorDiferidas(context).rearmarExpiraciones() }
        Unit
    }

    companion object {
        const val EXTRA_TIPO = "tipo"
        const val EXTRA_ES_REINTENTO = "es_reintento"
        const val ACTION = "cl.automarca.buk.MARCAR"

        fun intentPara(context: Context, tipo: MarkType, esReintento: Boolean = false): Intent =
            Intent(context, AlarmReceiver::class.java).apply {
                action = ACTION
                putExtra(EXTRA_TIPO, tipo.name)
                putExtra(EXTRA_ES_REINTENTO, esReintento)
            }
    }
}
