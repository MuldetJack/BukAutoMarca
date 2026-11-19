package cl.automarca.buk.scheduler

import cl.automarca.buk.domain.MarcaDiferida
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Reloj
import cl.automarca.buk.domain.ZONA
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZonedDateTime

/**
 * Núcleo puro de la marca diferida (evidencia de hardware del 2026-11-18: con el
 * teléfono bloqueado, `esperarPorId("wrapper")` agota sus 15 s 3 de 3 veces porque
 * el árbol de accesibilidad del WebView de Buk no se puebla tras el keyguard;
 * desbloqueado funcionó 2 de 2).
 *
 * Todo lo decidible —¿sigue viva la diferida?, ¿ya venció?, ¿qué ventana le
 * corresponde?— vive acá como función pura sobre un [Reloj] inyectado, igual que
 * [GuardaEjecucion] y [MarkScheduler]. Lo Android-dependiente (leer el keyguard,
 * registrar el receptor de `ACTION_USER_PRESENT`) no se finge en estas pruebas:
 * se valida en hardware.
 */
class PoliticaDiferidaTest {

    private fun en(texto: String): Reloj = Reloj { zdt(texto) }

    private fun zdt(texto: String): ZonedDateTime =
        ZonedDateTime.of(LocalDateTime.parse(texto), ZONA)

    private fun diferida(
        tipo: MarkType = MarkType.ENTRADA,
        desde: String = "2026-11-19T08:00",
        expira: String = "2026-11-19T09:00",
    ) = MarcaDiferida(tipo, zdt(desde), zdt(expira))

    // --- diferir ---

    @Test
    fun `diferir abre una ventana de una hora desde ahora`() {
        val d = PoliticaDiferida.diferir(null, MarkType.ENTRADA, en("2026-11-19T08:00"))
        assertEquals(MarkType.ENTRADA, d.tipo)
        assertEquals(zdt("2026-11-19T08:00"), d.diferidaEn)
        assertEquals(zdt("2026-11-19T09:00"), d.expiraEn)
    }

    @Test
    fun `diferir conserva la ventana original si ya habia una diferida del mismo tipo`() {
        // Caso real: el usuario desbloquea, se dispara la ejecución, y la pantalla
        // vuelve a bloquearse antes de que el servicio llegue a leer el árbol. Si
        // cada re-diferimiento abriera una ventana nueva, la espera se podría
        // extender indefinidamente y la marca de las 08:00 seguiría "viva" a las
        // 20:00. La ventana la fija el primer diferimiento y nadie la mueve.
        val original = diferida()
        val d = PoliticaDiferida.diferir(original, MarkType.ENTRADA, en("2026-11-19T08:40"))
        assertEquals(original, d)
    }

    @Test
    fun `diferir ignora una diferida pendiente de otro tipo`() {
        val otra = diferida(tipo = MarkType.SALIDA)
        val d = PoliticaDiferida.diferir(otra, MarkType.ENTRADA, en("2026-11-19T18:00"))
        assertEquals(MarkType.ENTRADA, d.tipo)
        assertEquals(zdt("2026-11-19T19:00"), d.expiraEn)
    }

    // --- evaluar ---

    @Test
    fun `sin diferida pendiente no hay nada que hacer`() {
        assertEquals(
            PoliticaDiferida.Decision.SinDiferida,
            PoliticaDiferida.evaluar(null, en("2026-11-19T08:30")),
        )
    }

    @Test
    fun `desbloquear dentro de la ventana deja la diferida vigente`() {
        val d = diferida()
        val decision = PoliticaDiferida.evaluar(d, en("2026-11-19T08:30"))
        assertEquals(PoliticaDiferida.Decision.Vigente(d), decision)
    }

    @Test
    fun `una diferida recien creada esta vigente en su propio instante`() {
        val d = diferida()
        assertTrue(
            PoliticaDiferida.evaluar(d, en("2026-11-19T08:00"))
                is PoliticaDiferida.Decision.Vigente,
        )
    }

    @Test
    fun `desbloquear despues de la ventana la deja vencida`() {
        val d = diferida()
        assertEquals(
            PoliticaDiferida.Decision.Vencida(d),
            PoliticaDiferida.evaluar(d, en("2026-11-19T20:00")),
        )
    }

    @Test
    fun `el instante exacto de expiracion ya cuenta como vencida`() {
        // La alarma de expiración se arma justo en expiraEn: si el borde fuera
        // "vigente", esa alarma no encontraría nada que cerrar y la ventana se
        // quedaría abierta sin anunciar su propio cierre.
        val d = diferida()
        assertEquals(
            PoliticaDiferida.Decision.Vencida(d),
            PoliticaDiferida.evaluar(d, en("2026-11-19T09:00")),
        )
    }

    // --- textos ---

    @Test
    fun `el detalle de una diferida lleva el prefijo que la UI reconoce`() {
        val detalle = PoliticaDiferida.detalleDiferida(diferida())
        assertTrue(detalle, detalle.startsWith(PoliticaDiferida.PREFIJO_DIFERIDA))
        assertTrue(detalle, detalle.contains("08:00"))
        assertTrue(detalle, detalle.contains("09:00"))
    }

    @Test
    fun `el detalle de una vencida NO lleva el prefijo de diferida`() {
        // Una ventana que venció sin desbloqueo no es "diferida": es una marca que
        // no ocurrió. Si llevara el prefijo, el historial la rotularía "Diferida
        // hasta desbloquear" para siempre, que es justo la mentira que esta fila
        // final existe para evitar.
        val detalle = PoliticaDiferida.detalleVencida(diferida())
        assertFalse(detalle, detalle.startsWith(PoliticaDiferida.PREFIJO_DIFERIDA))
        assertTrue(detalle, detalle.contains("Entrada"))
    }

    @Test
    fun `el detalle de una vencida no presenta la hora de espera como el horario de la marca`() {
        // Residual de la ronda anterior: el texto decía "No se marcó la Entrada de las
        // 08:00", y 08:00 es cuando EMPEZÓ la espera (ver PoliticaDiferida.diferir: el
        // ancla es el instante en que se vio la pantalla bloqueada), no el horario
        // configurado de la marca. En el caso real del reintento —una entrada de las
        // 08:00 diferida a las 08:47— la frase anterior le atribuía a la marca un
        // horario que el usuario nunca configuró. El renombre del campo arregló el
        // dato; esto arregla la oración.
        val detalle = PoliticaDiferida.detalleVencida(diferida(desde = "2026-11-19T08:47"))
        assertTrue(detalle, detalle.contains("que quedó en espera desde las 08:47"))
        assertFalse(detalle, detalle.contains("Entrada de las"))
    }

    @Test
    fun `el detalle de no haber podido diferir no lleva ningun prefijo de abstencion`() {
        val detalle = PoliticaDiferida.DETALLE_NO_SE_PUDO_DIFERIR
        assertFalse(detalle, detalle.startsWith(PoliticaDiferida.PREFIJO_DIFERIDA))
        assertFalse(detalle, detalle.startsWith(GuardaEjecucion.PREFIJO_ABSTENCION))
    }
}
