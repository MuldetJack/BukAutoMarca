package cl.automarca.buk.scheduler

import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Reloj
import cl.automarca.buk.domain.Settings
import cl.automarca.buk.domain.ZONA
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.ZonedDateTime

class MarkSchedulerTest {

    private fun en(texto: String): Reloj =
        Reloj { ZonedDateTime.of(LocalDateTime.parse(texto), ZONA) }

    private fun scheduler(ahora: String) =
        MarkScheduler(en(ahora), AlarmGatewayFake())

    private val activo = Settings(habilitado = true)

    // 2026-11-16 es lunes; 2026-11-20 viernes; 2026-11-21 sábado; 2026-11-23 lunes.

    @Test
    fun `lunes temprano devuelve la entrada de hoy`() {
        val r = scheduler("2026-11-16T08:00").proximaMarca(activo)!!
        assertEquals(MarkType.ENTRADA, r.tipo)
        assertEquals(
            ZonedDateTime.of(LocalDate.of(2026, 11, 16), LocalTime.of(9, 0), ZONA),
            r.programadaPara,
        )
    }

    @Test
    fun `lunes despues de la entrada devuelve la salida de hoy`() {
        val r = scheduler("2026-11-16T09:30").proximaMarca(activo)!!
        assertEquals(MarkType.SALIDA, r.tipo)
        assertEquals(
            ZonedDateTime.of(LocalDate.of(2026, 11, 16), LocalTime.of(18, 0), ZONA),
            r.programadaPara,
        )
    }

    @Test
    fun `viernes en la noche salta el fin de semana`() {
        val r = scheduler("2026-11-20T18:30").proximaMarca(activo)!!
        assertEquals(MarkType.ENTRADA, r.tipo)
        assertEquals(LocalDate.of(2026, 11, 23), r.programadaPara.toLocalDate())
    }

    @Test
    fun `sabado devuelve la entrada del lunes`() {
        val r = scheduler("2026-11-21T12:00").proximaMarca(activo)!!
        assertEquals(MarkType.ENTRADA, r.tipo)
        assertEquals(LocalDate.of(2026, 11, 23), r.programadaPara.toLocalDate())
    }

    @Test
    fun `pausa salta los dias cubiertos inclusive`() {
        val s = activo.copy(pausadoHasta = LocalDate.of(2026, 11, 16))
        val r = scheduler("2026-11-16T08:00").proximaMarca(s)!!
        assertEquals(LocalDate.of(2026, 11, 17), r.programadaPara.toLocalDate())
    }

    @Test
    fun `deshabilitado no devuelve marca`() {
        assertNull(scheduler("2026-11-16T08:00").proximaMarca(Settings(habilitado = false)))
    }

    // Chile cambia a horario de verano el 2026-09-06: el viernes 4 está en -04:00
    // y el lunes 7 en -03:00. La marca debe conservar las 09:00 LOCALES.
    @Test
    fun `cruzar el cambio de hora conserva la hora local`() {
        val r = scheduler("2026-09-04T18:30").proximaMarca(activo)!!
        assertEquals(LocalDate.of(2026, 9, 7), r.programadaPara.toLocalDate())
        assertEquals(LocalTime.of(9, 0), r.programadaPara.toLocalTime())
        assertEquals(ZoneOffset.ofHours(-3), r.programadaPara.offset)
    }

    /**
     * C3 de la revisión final: el horizonte fijo de 14 días hacía que una pausa más
     * larga —ahora expresable desde la UI— devolviera null, y con null
     * `programarSiguiente` cancela todo sin armar nada: la cadena se quedaba sin
     * ninguna alarma que la reviviera.
     */
    @Test
    fun `una pausa de tres semanas no deja la cadena sin proxima marca`() {
        val pausado = activo.copy(pausadoHasta = LocalDate.of(2026, 12, 7))
        val r = scheduler("2026-11-16T08:00").proximaMarca(pausado)!!
        assertEquals(MarkType.ENTRADA, r.tipo)
        assertEquals(LocalDate.of(2026, 12, 8), r.programadaPara.toLocalDate())
    }

    @Test
    fun `una pausa absurda no devuelve una marca a destiempo`() {
        val pausado = activo.copy(pausadoHasta = LocalDate.of(2200, 1, 1))
        assertNull(scheduler("2026-11-16T08:00").proximaMarca(pausado))
    }
}

class AlarmGatewayFake : AlarmGateway {
    val programadas = mutableListOf<cl.automarca.buk.domain.MarkRequest>()
    override fun programar(req: cl.automarca.buk.domain.MarkRequest) { programadas += req }
    override fun cancelarTodo() { programadas.clear() }
}
