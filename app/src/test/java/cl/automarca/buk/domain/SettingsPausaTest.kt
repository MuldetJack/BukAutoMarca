package cl.automarca.buk.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

/** B3 de la revisión final: una pausa vencida seguía guardada y la UI la mostraba. */
class SettingsPausaTest {

    private val hoy = LocalDate.of(2026, 11, 18)

    @Test
    fun `una pausa de ayer se borra`() {
        val s = Settings(pausadoHasta = hoy.minusDays(1))
        assertNull(s.sinPausaVencida(hoy).pausadoHasta)
    }

    @Test
    fun `una pausa que termina hoy sigue vigente`() {
        val s = Settings(pausadoHasta = hoy)
        assertEquals(hoy, s.sinPausaVencida(hoy).pausadoHasta)
    }

    @Test
    fun `una pausa futura no se toca`() {
        val manana = hoy.plusDays(1)
        assertEquals(manana, Settings(pausadoHasta = manana).sinPausaVencida(hoy).pausadoHasta)
    }

    @Test
    fun `sin pausa no cambia nada`() {
        val s = Settings(habilitado = true)
        assertEquals(s, s.sinPausaVencida(hoy))
    }
}
