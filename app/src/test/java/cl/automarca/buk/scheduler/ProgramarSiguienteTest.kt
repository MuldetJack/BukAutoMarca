package cl.automarca.buk.scheduler

import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Reloj
import cl.automarca.buk.domain.Settings
import cl.automarca.buk.domain.ZONA
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZonedDateTime

class ProgramarSiguienteTest {

    @Test
    fun `programarSiguiente cancela lo anterior y programa una sola marca`() {
        val gateway = AlarmGatewayFake()
        gateway.programadas += cl.automarca.buk.domain.MarkRequest(
            MarkType.SALIDA,
            ZonedDateTime.of(LocalDateTime.parse("2026-11-10T18:00"), ZONA),
        )
        val reloj = Reloj { ZonedDateTime.of(LocalDateTime.parse("2026-11-16T08:00"), ZONA) }

        MarkScheduler(reloj, gateway).programarSiguiente(Settings(habilitado = true))

        assertEquals(1, gateway.programadas.size)
        assertEquals(MarkType.ENTRADA, gateway.programadas.single().tipo)
    }

    @Test
    fun `programarSiguiente deshabilitado deja todo cancelado`() {
        val gateway = AlarmGatewayFake()
        val reloj = Reloj { ZonedDateTime.of(LocalDateTime.parse("2026-11-16T08:00"), ZONA) }

        MarkScheduler(reloj, gateway).programarSiguiente(Settings(habilitado = false))

        assertTrue(gateway.programadas.isEmpty())
    }
}
