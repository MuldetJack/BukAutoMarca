package cl.automarca.buk.ui

import cl.automarca.buk.data.MarkLogEntry
import cl.automarca.buk.domain.Resultado
import cl.automarca.buk.scheduler.GuardaEjecucion
import cl.automarca.buk.scheduler.PoliticaDiferida

/**
 * Etiqueta en español de una fila del historial (B1 de la revisión final).
 *
 * El historial imprimía `${e.resultado}` tal cual, y [Resultado] tiene tres
 * constantes para cinco desenlaces reales: `GuardaEjecucion` reutiliza `FALLO` para
 * una abstención deliberada (deshabilitado / pausado) y `EXITO` para "ya se marcó
 * hoy" y para el modo ensayo. El resultado visible era una fila que decía
 * "Entrada · EXITO" sobre un detalle que decía "No se intentó".
 *
 * El arreglo va acá y no en [Resultado]: ese enum lo consumen `PoliticaReintento` y
 * `GuardaEjecucion.yaMarcadoHoy`, y agregarle constantes cambiaría la política de
 * reintento y la guarda de duplicados — las dos piezas que sostienen las
 * propiedades de seguridad. La capa de UI es la que miente, y es donde se corrige.
 *
 * Función pura y no-`@Composable` a propósito: así se prueba en la JVM.
 */
internal fun etiquetaHistorial(e: MarkLogEntry): String {
    val base = when {
        // Una diferida se registra como FALLO (así no cuenta para
        // GuardaEjecucion.yaMarcadoHoy y la ejecución al desbloquear no queda
        // bloqueada por su propia fila), pero no es un fallo ni una abstención: es
        // una marca en espera. Va primero porque es la lectura más específica.
        e.detalle.startsWith(PoliticaDiferida.PREFIJO_DIFERIDA) -> "Diferida hasta desbloquear"

        // Una abstención no es ni un éxito ni un fallo: es un "no se tocó nada", y es
        // lo primero que el ojo tiene que leer en esa fila.
        e.detalle.startsWith(GuardaEjecucion.PREFIJO_ABSTENCION) -> "No se intentó"
        e.resultado == Resultado.INDETERMINADO -> "Sin confirmar"
        e.resultado == Resultado.FALLO -> "No se pudo marcar"
        e.modoEnsayo -> "Ensayo (no se marcó)"
        else -> "Marcada"
    }
    return if (e.modoEnsayo && !base.startsWith("Ensayo")) "$base (ensayo)" else base
}
