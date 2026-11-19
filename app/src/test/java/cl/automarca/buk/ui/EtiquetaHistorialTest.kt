package cl.automarca.buk.ui

import cl.automarca.buk.data.MarkLogEntry
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Resultado
import cl.automarca.buk.scheduler.GuardaEjecucion
import cl.automarca.buk.scheduler.PoliticaDiferida
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * B1 de la revisión final: el historial imprimía `${e.resultado}` crudo, de modo
 * que una abstención deliberada —que `GuardaEjecucion` registra como `EXITO` o
 * `FALLO` porque ese enum lo consumen el reintento y la guarda de duplicados—
 * aparecía como "Entrada · EXITO" sobre un detalle que decía "No se intentó".
 */
class EtiquetaHistorialTest {

    private fun fila(
        resultado: Resultado,
        detalle: String,
        modoEnsayo: Boolean = false,
    ) = MarkLogEntry(
        epochMillis = 0,
        tipo = MarkType.ENTRADA,
        modoEnsayo = modoEnsayo,
        resultado = resultado,
        detalle = detalle,
        duracionMs = 0,
    )

    @Test
    fun `ya marcado hoy se registra como EXITO pero se lee como no intentado`() {
        val e = fila(Resultado.EXITO, "${GuardaEjecucion.PREFIJO_ABSTENCION} ya hay un intento hoy.")
        assertEquals("No se intentó", etiquetaHistorial(e))
    }

    @Test
    fun `deshabilitado se registra como FALLO pero se lee como no intentado`() {
        val e = fila(Resultado.FALLO, "${GuardaEjecucion.PREFIJO_ABSTENCION} está deshabilitada.")
        assertEquals("No se intentó", etiquetaHistorial(e))
    }

    @Test
    fun `un fallo real se distingue de una abstencion`() {
        val e = fila(Resultado.FALLO, "No se pudo abrir la app de Buk (etapa: apertura de Buk)")
        assertEquals("No se pudo marcar", etiquetaHistorial(e))
    }

    @Test
    fun `indeterminado se lee como sin confirmar`() {
        val e = fila(Resultado.INDETERMINADO, "Se despachó el tap pero no se pudo confirmar.")
        assertEquals("Sin confirmar", etiquetaHistorial(e))
    }

    @Test
    fun `exito real se lee como marcada`() {
        assertEquals("Marcada", etiquetaHistorial(fila(Resultado.EXITO, "Marca confirmada (ACTION_CLICK)")))
    }

    @Test
    fun `el ensayo nunca se lee como marcada`() {
        val e = fila(Resultado.EXITO, "Ensayo: botón detectado en (540, 1000), sin tocar", modoEnsayo = true)
        assertEquals("Ensayo (no se marcó)", etiquetaHistorial(e))
    }

    @Test
    fun `una marca diferida se lee como diferida hasta desbloquear`() {
        // Una diferida se registra como FALLO —a propósito: así no cuenta para
        // GuardaEjecucion.yaMarcadoHoy y la ejecución al desbloquear no queda
        // bloqueada por su propia fila— pero no es ni un fallo ni una abstención
        // común: es una marca en espera, y el historial tiene que decir eso.
        val e = fila(Resultado.FALLO, "${PoliticaDiferida.PREFIJO_DIFERIDA} la pantalla estaba bloqueada.")
        assertEquals("Diferida hasta desbloquear", etiquetaHistorial(e))
    }

    @Test
    fun `una diferida en modo ensayo conserva la marca de ensayo`() {
        val e = fila(
            Resultado.FALLO,
            "${PoliticaDiferida.PREFIJO_DIFERIDA} la pantalla estaba bloqueada.",
            modoEnsayo = true,
        )
        assertEquals("Diferida hasta desbloquear (ensayo)", etiquetaHistorial(e))
    }

    @Test
    fun `la fila final de una diferida vencida se lee como no se pudo marcar`() {
        val e = fila(
            Resultado.FALLO,
            "No se marcó la Entrada de las 08:00: el teléfono siguió bloqueado hasta las 09:00.",
        )
        assertEquals("No se pudo marcar", etiquetaHistorial(e))
    }

    @Test
    fun `una abstencion en modo ensayo conserva la marca de ensayo`() {
        val e = fila(
            Resultado.FALLO,
            "${GuardaEjecucion.PREFIJO_ABSTENCION} está pausada.",
            modoEnsayo = true,
        )
        assertEquals("No se intentó (ensayo)", etiquetaHistorial(e))
    }
}
