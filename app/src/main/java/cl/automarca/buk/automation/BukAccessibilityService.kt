package cl.automarca.buk.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.content.ContextCompat
import cl.automarca.buk.domain.MarkOutcome
import cl.automarca.buk.domain.MarkRequest
import cl.automarca.buk.scheduler.GestorDiferidas
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

class BukAccessibilityService : AccessibilityService() {

    /**
     * Receptor de `ACTION_USER_PRESENT` (el usuario terminó de desbloquear).
     *
     * Vive acá y no en el manifiesto porque desde Android 8 ese broadcast ya no se
     * puede declarar estáticamente: hay que registrarlo en tiempo de ejecución,
     * desde un proceso que esté vivo cuando llegue. Este servicio es el único
     * componente de la app que califica — el sistema lo tiene ligado durante toda
     * la vida útil de la app, a diferencia de una `Activity` (que el usuario
     * cierra) o de [cl.automarca.buk.scheduler.EjecucionService] (que dura
     * segundos). Que el trabajo no tenga nada que ver con accesibilidad es el
     * precio; el beneficio es que el receptor existe cuando hace falta.
     *
     * El trabajo real está en [cl.automarca.buk.scheduler.GestorDiferidas]: esto
     * solo sostiene el proceso con `goAsync()` mientras ese trabajo corre (una
     * lectura de prefs y, o bien arrancar el servicio de ejecución, o bien una
     * fila y una notificación — todo muy por debajo de lo que `goAsync` aguanta).
     */
    private val receptorDesbloqueo = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_USER_PRESENT) return
            val pendingResult = goAsync()
            try {
                runCatching { GestorDiferidas(context).alDesbloquear() }
            } finally {
                pendingResult.finish()
            }
        }
    }

    /**
     * `@Volatile` porque lo escribe el hilo principal (`onServiceConnected` /
     * `onDestroy`) y lo lee la corrutina de [cl.automarca.buk.scheduler.EjecucionService]
     * en `Dispatchers.Default`, a través de [recibeDesbloqueos].
     */
    @Volatile
    private var receptorRegistrado = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instancia = this
        registrarDesbloqueo()
    }

    /**
     * Idempotente y tolerante a fallos, las dos a propósito. `onServiceConnected`
     * puede llegar más de una vez sobre la misma instancia (el sistema reconfigura
     * el servicio), y registrar dos veces el mismo receptor haría que cada
     * desbloqueo se procesara dos veces — con una marca diferida en juego, el
     * camino más corto a despacharla dos veces. Y un throw acá, dentro de
     * `onServiceConnected`, se llevaría el servicio de accesibilidad entero: sin
     * él la app no puede marcar nada, así que perder la función de diferir es
     * infinitamente preferible a perder la automatización completa.
     */
    private fun registrarDesbloqueo() {
        if (receptorRegistrado) return
        runCatching {
            ContextCompat.registerReceiver(
                this,
                receptorDesbloqueo,
                IntentFilter(Intent.ACTION_USER_PRESENT),
                // ACTION_USER_PRESENT es un broadcast protegido del sistema: se
                // entrega igual, y NOT_EXPORTED impide que cualquier otra app
                // pueda fabricarlo y gatillar una marca.
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            receptorRegistrado = true
        }
    }

    override fun onDestroy() {
        if (receptorRegistrado) {
            runCatching { unregisterReceiver(receptorDesbloqueo) }
            receptorRegistrado = false
        }
        instancia = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    suspend fun ejecutar(req: MarkRequest, ensayo: Boolean): MarkOutcome {
        val source = TreeSource { rootInActiveWindow?.let(::aNodeRef) }
        return MarkRunner(
            launcher = ::lanzarBuk,
            source = source,
            finder = NodeFinder(source),
            tapper = Tapper(clicker = ::clickPorId, gestos = ::tap),
            verifier = Verifier(),
        ).ejecutar(req, ensayo)
    }

    private fun lanzarBuk(): Boolean {
        val intent = packageManager.getLaunchIntentForPackage(PAQUETE_BUK) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return runCatching { startActivity(intent) }.isSuccess
    }

    private suspend fun clickPorId(viewId: String): Boolean {
        val nodo = rootInActiveWindow
            ?.findAccessibilityNodeInfosByViewId(viewId)
            ?.firstOrNull()
            ?: return false
        return nodo.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private suspend fun tap(x: Int, y: Int): Boolean =
        suspendCancellableCoroutine { cont ->
            val trazo = GestureDescription.StrokeDescription(
                Path().apply { moveTo(x.toFloat(), y.toFloat()) },
                0L,
                DURACION_TAP_MS,
            )
            val gesto = GestureDescription.Builder().addStroke(trazo).build()
            val despachado = dispatchGesture(
                gesto,
                object : GestureResultCallback() {
                    override fun onCompleted(d: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(d: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null,
            )
            if (!despachado && cont.isActive) cont.resume(false)
        }

    /** Convierte el árbol vivo del framework en la instantánea inmutable de [NodeRef]. */
    private fun aNodeRef(nodo: AccessibilityNodeInfo): NodeRef {
        val rect = android.graphics.Rect().also { nodo.getBoundsInScreen(it) }
        val hijos = (0 until nodo.childCount).mapNotNull { i ->
            nodo.getChild(i)?.let(::aNodeRef)
        }
        return NodeRef(
            // Los ids de Buk son del DOM y llegan desnudos; los nativos llegan
            // como "paquete:id/nombre". Se conserva el valor tal cual.
            viewId = nodo.viewIdResourceName,
            texto = nodo.text?.toString(),
            bounds = Bounds(rect.left, rect.top, rect.right, rect.bottom),
            clickable = nodo.isClickable,
            hijos = hijos,
        )
    }

    companion object {
        const val PAQUETE_BUK = "cl.buk.asistencia.personal"
        private const val DURACION_TAP_MS = 60L

        @Volatile
        var instancia: BukAccessibilityService? = null
            private set

        /**
         * ¿Hay de verdad un receptor de `ACTION_USER_PRESENT` escuchando ahora mismo?
         *
         * Existe porque `instancia != null` NO responde esa pregunta (residual de la
         * revisión). [registrarDesbloqueo] se traga a propósito un throw de
         * `registerReceiver` —perder la función de diferir es preferible a perder el
         * servicio de accesibilidad entero— y en ese caso la instancia queda viva con
         * `receptorRegistrado == false`. Gatear el diferimiento en la instancia era,
         * en miniatura, exactamente la diferida inalcanzable que esta ronda arregló:
         * el usuario leería "se marcará apenas desbloquees" y nadie estaría
         * escuchando el desbloqueo.
         *
         * Lee el estado real del registro, no un proxy. Cuando es `false`, el camino
         * correcto es NO diferir: [cl.automarca.buk.scheduler.GuardaEjecucion] cae a
         * `Proceder`, que con la pantalla bloqueada falla rápido, visible y con su
         * reintento de 2 minutos — estrictamente mejor que una promesa muda.
         */
        val recibeDesbloqueos: Boolean
            get() = instancia?.receptorRegistrado == true
    }
}
