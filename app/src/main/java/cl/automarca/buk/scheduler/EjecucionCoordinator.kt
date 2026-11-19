package cl.automarca.buk.scheduler

import android.content.Context
import cl.automarca.buk.domain.MarkType

/**
 * Punto de entrada único entre la alarma (o la UI, Tarea 11) y la capa de
 * automatización.
 *
 * Su único trabajo es pedirle a Android que arranque [EjecucionService]: todo
 * lo que el stub de la Tarea 4 y el brief original de la Tarea 10 ponían acá
 * (cargar settings, ejecutar, registrar, notificar, decidir el reintento) vive
 * ahora en ese servicio en primer plano — ver ruling R12 del brief de la
 * Tarea 10. `disparar` tiene que ser rápido y no-`suspend`: `AlarmReceiver`
 * lo llama mientras sostiene un `goAsync()` que debe cerrarse apenas se le pide
 * a Android que arranque el servicio, no cuando la automatización termina.
 */
class EjecucionCoordinator private constructor(private val context: Context) {

    fun disparar(tipo: MarkType, esReintento: Boolean) {
        EjecucionService.iniciar(context, tipo, esReintento)
    }

    companion object {
        @Volatile private var instancia: EjecucionCoordinator? = null

        fun obtener(context: Context): EjecucionCoordinator =
            instancia ?: synchronized(this) {
                instancia ?: EjecucionCoordinator(context.applicationContext)
                    .also { instancia = it }
            }
    }
}
