package cl.automarca.buk.automation

import kotlinx.coroutines.delay

/**
 * Espera a que la pantalla de Buk deje de moverse ANTES de tocarla.
 *
 * Buk es una app Cordova: su WebView publica el DOM entero en el árbol de
 * accesibilidad —`wrapper`, `entrada`, `salida`, ya con sus bounds definitivos—
 * mientras `loader-progress-div` todavía tapa la pantalla y el JS no terminó de
 * montarse. Medido en hardware el 2026-11-19, con Buk viniendo de segundo plano
 * (estado `cached`) y disparo desde [MarkRunner]:
 *
 * ```
 * t=  45 ms  startActivity(Buk) ok=true
 * t= 485 ms  raíz = cl.automarca.buk          ← la ventana activa sigue siendo la nuestra
 * t=1063 ms  raíz = cl.buk.asistencia.personal, entrada/salida presentes, loader-progress-div presente
 * t=1098 ms  raíz = cl.buk.asistencia.personal, entrada/salida presentes, sin loader
 * ```
 *
 * Esa franja es exactamente la diferencia entre el disparo manual y el
 * automático. Manual, Buk ya está abierta y quieta: el nodo existe y el tap
 * aterriza. Automático, Buk viene de segundo plano y [NodeFinder] devolvía el
 * botón en cuanto aparecía en el árbol — a ~940 ms del `startActivity` en la
 * corrida real del 2026-11-19 18:00. El gesto se despachaba bien
 * (`dispatchGesture` → `onCompleted`), no aterrizaba en nada, y 3 s después el
 * árbol se veía igual: el INDETERMINADO de esa noche, con la marca sin registrar
 * del lado de Buk.
 *
 * El criterio es doble a propósito. El loader es la señal explícita y la que se
 * observó; la huella repetida es la red que cubre lo que el loader no nombra
 * (la animación de entrada de la actividad, un re-layout del WebView, un
 * `statusbar` que todavía se está poblando). Hacen falta DOS muestras idénticas
 * seguidas, así que al volver `true` hay al menos [intervaloMs] de pantalla
 * quieta y sin loader.
 */
class Estabilizador(
    private val source: TreeSource,
    private val intervaloMs: Long = 250,
) {
    /**
     * `true` si la pantalla se aquietó dentro de [timeoutMs]; `false` si se agotó
     * el plazo. Quien llama decide qué hacer con el `false`: [MarkRunner] sigue
     * igual —no marcar nunca es peor que marcar sobre una pantalla inquieta, y
     * para eso están [Verifier] y el reintento— pero el dato queda disponible.
     */
    suspend fun esperarQuieto(timeoutMs: Long): Boolean {
        var transcurrido = 0L
        var anterior: String? = null
        while (true) {
            val arbol = source.snapshot()
            val huella = arbol?.takeIf { !cargando(it) }?.huella()
            if (huella != null && huella == anterior) return true
            anterior = huella
            if (transcurrido >= timeoutMs) return false
            delay(intervaloMs)
            transcurrido += intervaloMs
        }
    }

    /**
     * Por prefijo y no por ids exactos. Buk usa al menos dos —`loader-progress-div`
     * y `loading`— y el prefijo arrancó siendo `loader`, que no cubre al segundo:
     * `"loading".startsWith("loader")` es `false`, por la `i`. Ese detalle costó
     * una corrida entera el 2026-11-19. `load` cubre a los dos y a sus hermanos;
     * el costo de esperar de más a un id que no era un loader es una marca un
     * segundo más tarde, y el de no esperarlo es la marca que no ocurre.
     */
    private fun cargando(arbol: NodeRef): Boolean =
        arbol.recorrer().any { it.viewId?.startsWith(PREFIJO_CARGA) == true }

    private companion object {
        const val PREFIJO_CARGA = "load"
    }
}
