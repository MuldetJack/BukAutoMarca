package cl.automarca.buk.scheduler

import cl.automarca.buk.domain.Reloj
import cl.automarca.buk.domain.ZONA
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZonedDateTime
import java.util.TimeZone

/**
 * El borde del día que separa "historial anterior" (borrable) de "hoy"
 * (intocable).
 *
 * No es una preferencia de presentación: [GuardaEjecucion.yaMarcadoHoy] lee las
 * filas de hoy para impedir que una marca se despache dos veces. Un borde mal
 * calculado —una hora de más por el horario de verano, o tres horas de menos por
 * leer la zona del JVM en vez de la del proyecto— borra filas de hoy y deja ciega
 * a esa guarda: la primera propiedad de seguridad del proyecto, rota por un
 * `atStartOfDay()` sin zona.
 *
 * Por eso es una función pura sobre un [Reloj] inyectado, como el resto de la capa
 * de calendario, y por eso estas pruebas corren con una zona por defecto del JVM
 * deliberadamente ABSURDA: si el cálculo mirara la del sistema en vez de [ZONA],
 * todas fallarían.
 */
class PoliticaHistorialTest {

    private var zonaOriginal: TimeZone? = null

    /**
     * UTC+14, la más lejana que existe: en Kiritimati ya es "mañana" mientras en
     * Santiago todavía es media tarde. Cualquier `LocalDate.now()` o
     * `atStartOfDay()` sin zona explícita se delata acá.
     */
    @Before fun zonaAbsurda() {
        zonaOriginal = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"))
    }

    @After fun restaurarZona() {
        zonaOriginal?.let { TimeZone.setDefault(it) }
    }

    private fun en(texto: String): Reloj =
        Reloj { ZonedDateTime.of(LocalDateTime.parse(texto), ZONA) }

    private fun comoLocal(millis: Long): ZonedDateTime =
        ZonedDateTime.ofInstant(Instant.ofEpochMilli(millis), ZONA)

    @Test
    fun `el borde es la medianoche de hoy en la zona del proyecto`() {
        val borde = PoliticaHistorial.inicioDeHoyMillis(en("2026-11-19T14:32"))

        val local = comoLocal(borde)
        assertEquals("2026-11-19", local.toLocalDate().toString())
        assertEquals(LocalTime.MIDNIGHT, local.toLocalTime())
    }

    @Test
    fun `una fila de hoy nunca queda del lado borrable, ni la de las 00 00`() {
        // Lo que esto protege: yaMarcadoHoy. Una fila de hoy del lado borrable es un
        // permiso para marcar dos veces el mismo día.
        val borde = PoliticaHistorial.inicioDeHoyMillis(en("2026-11-19T14:32"))

        val medianoche = ZonedDateTime.of(LocalDateTime.parse("2026-11-19T00:00"), ZONA)
        val recien = ZonedDateTime.of(LocalDateTime.parse("2026-11-19T08:00"), ZONA)
        assertFalse(medianoche.toInstant().toEpochMilli() < borde)
        assertFalse(recien.toInstant().toEpochMilli() < borde)
    }

    @Test
    fun `la ultima fila de ayer si queda del lado borrable`() {
        val borde = PoliticaHistorial.inicioDeHoyMillis(en("2026-11-19T14:32"))

        val ayer = ZonedDateTime.of(LocalDateTime.parse("2026-11-18T23:59:59"), ZONA)
        assertTrue(ayer.toInstant().toEpochMilli() < borde)
    }

    @Test
    fun `en el dia del cambio de hora el borde es el primer instante que existe de verdad`() {
        // Chile adelanta el reloj el primer domingo de septiembre: el 2026-09-06 las
        // 00:00 NO EXISTEN —el reloj salta de las 23:59 del 5 a la 01:00 del 6— y el
        // offset pasa de -04:00 a -03:00. Calcular el borde "a mano" (restar el resto
        // de dividir por 86_400_000, o sumar 24 h al de ayer) da las 00:00 UTC-04:00,
        // una hora ANTES del día real: todo lo marcado en esa hora fantasma se
        // contaría como de ayer. `atStartOfDay(ZONA)` resuelve el hueco hacia
        // adelante, que es lo correcto y lo único verdadero.
        val borde = PoliticaHistorial.inicioDeHoyMillis(en("2026-09-06T14:00"))

        val local = comoLocal(borde)
        assertEquals("2026-09-06", local.toLocalDate().toString())
        assertEquals(LocalTime.of(1, 0), local.toLocalTime())
        assertEquals(
            java.time.ZoneOffset.ofHours(-3),
            local.offset,
        )

        // Y la consecuencia que importa: la última marca del 5 queda del lado
        // borrable, y la primera del 6 no.
        val finDeAyer = ZonedDateTime.of(LocalDateTime.parse("2026-09-05T23:59"), ZONA)
        val inicioDeHoy = ZonedDateTime.of(LocalDateTime.parse("2026-09-06T08:00"), ZONA)
        assertTrue(finDeAyer.toInstant().toEpochMilli() < borde)
        assertFalse(inicioDeHoy.toInstant().toEpochMilli() < borde)
    }

    @Test
    fun `en el dia en que el reloj se atrasa el borde sigue siendo la medianoche local`() {
        // El otro sentido del cambio (primer domingo de abril): el 2026-04-05 las
        // 00:00 ocurren una sola vez, pero las 23:00 del 4 ocurren dos. El borde no
        // puede caer dentro de esa hora repetida ni correrse una hora.
        val borde = PoliticaHistorial.inicioDeHoyMillis(en("2026-04-05T14:00"))

        val local = comoLocal(borde)
        assertEquals("2026-04-05", local.toLocalDate().toString())
        assertEquals(LocalTime.MIDNIGHT, local.toLocalTime())
    }

    @Test
    fun `justo antes de medianoche el borde sigue siendo el de hoy`() {
        val borde = PoliticaHistorial.inicioDeHoyMillis(en("2026-11-19T23:59:59"))
        assertEquals("2026-11-19", comoLocal(borde).toLocalDate().toString())
    }
}
