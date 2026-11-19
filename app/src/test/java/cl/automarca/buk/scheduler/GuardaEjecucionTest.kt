package cl.automarca.buk.scheduler

import cl.automarca.buk.data.MarkLogEntry
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Reloj
import cl.automarca.buk.domain.Resultado
import cl.automarca.buk.domain.Settings
import cl.automarca.buk.domain.ZONA
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZonedDateTime

/**
 * Cubre las guardas de Critical 1 (revisión de la Tarea 10): la automatización
 * no debe tocar nada si fue deshabilitada o pausada entre el fallo original y
 * un reintento que llega después, ni si ya existe una marca EXITO real de ese
 * tipo hoy (por el propio reintento corriendo dos veces, por el botón manual de
 * la Tarea 11, o por cualquier otra vía que haya quedado registrada).
 */
class GuardaEjecucionTest {

    private fun en(texto: String): Reloj = Reloj { ZonedDateTime.of(LocalDateTime.parse(texto), ZONA) }

    private fun entry(
        tipo: MarkType = MarkType.ENTRADA,
        resultado: Resultado = Resultado.EXITO,
        ensayo: Boolean = false,
        cuando: String = "2026-11-18T09:00",
    ): MarkLogEntry = MarkLogEntry(
        epochMillis = ZonedDateTime.of(LocalDateTime.parse(cuando), ZONA).toInstant().toEpochMilli(),
        tipo = tipo,
        modoEnsayo = ensayo,
        resultado = resultado,
        detalle = "",
        duracionMs = 0,
    )

    // --- debeAbstenerse ---

    @Test
    fun `deshabilitado se abstiene aunque no este pausado`() {
        val s = Settings(habilitado = false)
        assertTrue(GuardaEjecucion.debeAbstenerse(s, en("2026-11-18T09:00")))
    }

    @Test
    fun `habilitado y sin pausa no se abstiene`() {
        val s = Settings(habilitado = true)
        assertFalse(GuardaEjecucion.debeAbstenerse(s, en("2026-11-18T09:00")))
    }

    @Test
    fun `la pausa cubre el dia limite inclusive`() {
        val s = Settings(habilitado = true, pausadoHasta = LocalDate.of(2026, 11, 18))
        assertTrue(GuardaEjecucion.debeAbstenerse(s, en("2026-11-18T09:00")))
    }

    @Test
    fun `el dia siguiente a la pausa ya no se abstiene`() {
        val s = Settings(habilitado = true, pausadoHasta = LocalDate.of(2026, 11, 18))
        assertFalse(GuardaEjecucion.debeAbstenerse(s, en("2026-11-19T09:00")))
    }

    // --- yaMarcadoHoy ---

    @Test
    fun `ya marcado hoy si hay un exito real del mismo tipo hoy`() {
        val entries = listOf(entry(tipo = MarkType.ENTRADA, resultado = Resultado.EXITO, ensayo = false))
        assertTrue(GuardaEjecucion.yaMarcadoHoy(entries, MarkType.ENTRADA, en("2026-11-18T09:05")))
    }

    @Test
    fun `un exito en modo ensayo no cuenta como ya marcado`() {
        val entries = listOf(entry(tipo = MarkType.ENTRADA, resultado = Resultado.EXITO, ensayo = true))
        assertFalse(GuardaEjecucion.yaMarcadoHoy(entries, MarkType.ENTRADA, en("2026-11-18T09:05")))
    }

    @Test
    fun `un exito de otro tipo no cuenta`() {
        val entries = listOf(entry(tipo = MarkType.SALIDA, resultado = Resultado.EXITO, ensayo = false))
        assertFalse(GuardaEjecucion.yaMarcadoHoy(entries, MarkType.ENTRADA, en("2026-11-18T09:05")))
    }

    @Test
    fun `un exito de ayer no cuenta hoy`() {
        val entries = listOf(entry(tipo = MarkType.ENTRADA, resultado = Resultado.EXITO, ensayo = false, cuando = "2026-11-17T09:00"))
        assertFalse(GuardaEjecucion.yaMarcadoHoy(entries, MarkType.ENTRADA, en("2026-11-18T09:05")))
    }

    @Test
    fun `un fallo del mismo tipo hoy no cuenta como ya marcado`() {
        val entries = listOf(entry(tipo = MarkType.ENTRADA, resultado = Resultado.FALLO, ensayo = false))
        assertFalse(GuardaEjecucion.yaMarcadoHoy(entries, MarkType.ENTRADA, en("2026-11-18T09:05")))
    }

    @Test
    fun `sin entradas no hay nada marcado`() {
        assertFalse(GuardaEjecucion.yaMarcadoHoy(emptyList(), MarkType.ENTRADA, en("2026-11-18T09:05")))
    }

    @Test
    fun `un indeterminado del mismo tipo hoy cuenta como ya marcado`() {
        // Elección deliberada (revisión de la Tarea 10, ronda 2): un INDETERMINADO
        // significa que el tap se despachó pero no se pudo confirmar — puede ser una
        // marca real. Bloquear un segundo intento el mismo día es el sesgo del
        // proyecto: ante la duda, no marcar.
        val entries = listOf(entry(tipo = MarkType.ENTRADA, resultado = Resultado.INDETERMINADO, ensayo = false))
        assertTrue(GuardaEjecucion.yaMarcadoHoy(entries, MarkType.ENTRADA, en("2026-11-18T09:05")))
    }

    @Test
    fun `un indeterminado de otro tipo no cuenta`() {
        val entries = listOf(entry(tipo = MarkType.SALIDA, resultado = Resultado.INDETERMINADO, ensayo = false))
        assertFalse(GuardaEjecucion.yaMarcadoHoy(entries, MarkType.ENTRADA, en("2026-11-18T09:05")))
    }

    @Test
    fun `un indeterminado de ayer no cuenta hoy`() {
        val entries = listOf(
            entry(tipo = MarkType.ENTRADA, resultado = Resultado.INDETERMINADO, ensayo = false, cuando = "2026-11-17T09:00"),
        )
        assertFalse(GuardaEjecucion.yaMarcadoHoy(entries, MarkType.ENTRADA, en("2026-11-18T09:05")))
    }

    // --- evaluar ---
    //
    // `evaluar` es la función que EjecucionService llama de verdad (no una copia
    // paralela) — ver GuardaEjecucion.kt. Estas pruebas son, en espíritu, la
    // regresión directa del CRITICAL nuevo de la ronda 2: ambos casos de
    // Abstenerse deben ser interpretables por el servicio de forma que el
    // `finally` que reprograma siempre corra; eso se verifica por inspección de
    // EjecucionService.kt (un solo try/finally, sin ningún `return`), ya que un
    // Service de Android no es testeable en JVM sin Robolectric/dispositivo.

    @Test
    fun `evaluar permite proceder cuando no hay ningun impedimento`() {
        val s = Settings(habilitado = true)
        val resultado = GuardaEjecucion.evaluar(s, MarkType.ENTRADA, emptyList(), en("2026-11-18T09:00"), pantallaBloqueada = false, recibeDesbloqueos = true)
        assertEquals(GuardaEjecucion.ResultadoEvaluacion.Proceder, resultado)
    }

    @Test
    fun `evaluar se abstiene si esta deshabilitado`() {
        val s = Settings(habilitado = false)
        val resultado = GuardaEjecucion.evaluar(s, MarkType.ENTRADA, emptyList(), en("2026-11-18T09:00"), pantallaBloqueada = false, recibeDesbloqueos = true)
        assertTrue(resultado is GuardaEjecucion.ResultadoEvaluacion.Abstenerse)
        assertEquals(Resultado.FALLO, (resultado as GuardaEjecucion.ResultadoEvaluacion.Abstenerse).resultado)
    }

    @Test
    fun `evaluar se abstiene si esta pausado hoy`() {
        val s = Settings(habilitado = true, pausadoHasta = LocalDate.of(2026, 11, 18))
        val resultado = GuardaEjecucion.evaluar(s, MarkType.ENTRADA, emptyList(), en("2026-11-18T09:00"), pantallaBloqueada = false, recibeDesbloqueos = true)
        assertTrue(resultado is GuardaEjecucion.ResultadoEvaluacion.Abstenerse)
        assertEquals(Resultado.FALLO, (resultado as GuardaEjecucion.ResultadoEvaluacion.Abstenerse).resultado)
    }

    @Test
    fun `evaluar se abstiene si ya hay una marca hoy y lo marca como exito`() {
        val s = Settings(habilitado = true)
        val entries = listOf(entry(tipo = MarkType.ENTRADA, resultado = Resultado.EXITO, ensayo = false))
        val resultado = GuardaEjecucion.evaluar(s, MarkType.ENTRADA, entries, en("2026-11-18T09:05"), pantallaBloqueada = false, recibeDesbloqueos = true)
        assertTrue(resultado is GuardaEjecucion.ResultadoEvaluacion.Abstenerse)
        assertEquals(Resultado.EXITO, (resultado as GuardaEjecucion.ResultadoEvaluacion.Abstenerse).resultado)
    }

    @Test
    fun `evaluar prioriza deshabilitado sobre ya marcado`() {
        val s = Settings(habilitado = false)
        val entries = listOf(entry(tipo = MarkType.ENTRADA, resultado = Resultado.EXITO, ensayo = false))
        val resultado = GuardaEjecucion.evaluar(s, MarkType.ENTRADA, entries, en("2026-11-18T09:05"), pantallaBloqueada = false, recibeDesbloqueos = true)
            as GuardaEjecucion.ResultadoEvaluacion.Abstenerse
        assertEquals(Resultado.FALLO, resultado.resultado)
    }

    // --- pantalla bloqueada (marca diferida) ---
    //
    // Evidencia de hardware del 2026-11-18: con el teléfono bloqueado la
    // automatización falló 3 de 3 veces, siempre con PANTALLA_NO_CARGA y siempre
    // después de gastar ~16 s; desbloqueado funcionó 2 de 2. No es un fallo: es
    // trabajo imposible. Se decide ANTES de tocar nada, acá, en la misma función
    // que ya decide todo lo demás — para que el orden de precedencia sea visible
    // en un solo `when` y no quede repartido en el servicio.

    @Test
    fun `evaluar difiere cuando la pantalla esta bloqueada`() {
        val s = Settings(habilitado = true)
        val resultado = GuardaEjecucion.evaluar(s, MarkType.ENTRADA, emptyList(), en("2026-11-18T08:00"), pantallaBloqueada = true, recibeDesbloqueos = true)
        assertEquals(GuardaEjecucion.ResultadoEvaluacion.Diferir, resultado)
    }

    @Test
    fun `ya marcado hoy tiene precedencia sobre la pantalla bloqueada`() {
        // Si el usuario ya marcó por otra vía, la diferida no debe ni crearse: una
        // marca jamás se despacha dos veces.
        val s = Settings(habilitado = true)
        val entries = listOf(entry(tipo = MarkType.ENTRADA, resultado = Resultado.EXITO, ensayo = false))
        val resultado = GuardaEjecucion.evaluar(s, MarkType.ENTRADA, entries, en("2026-11-18T09:05"), pantallaBloqueada = true, recibeDesbloqueos = true)
        assertTrue(resultado is GuardaEjecucion.ResultadoEvaluacion.Abstenerse)
        assertEquals(Resultado.EXITO, (resultado as GuardaEjecucion.ResultadoEvaluacion.Abstenerse).resultado)
    }

    @Test
    fun `deshabilitado tiene precedencia sobre la pantalla bloqueada`() {
        val s = Settings(habilitado = false)
        val resultado = GuardaEjecucion.evaluar(s, MarkType.ENTRADA, emptyList(), en("2026-11-18T08:00"), pantallaBloqueada = true, recibeDesbloqueos = true)
        assertTrue(resultado is GuardaEjecucion.ResultadoEvaluacion.Abstenerse)
    }

    @Test
    fun `pausado tiene precedencia sobre la pantalla bloqueada`() {
        val s = Settings(habilitado = true, pausadoHasta = LocalDate.of(2026, 11, 18))
        val resultado = GuardaEjecucion.evaluar(s, MarkType.ENTRADA, emptyList(), en("2026-11-18T08:00"), pantallaBloqueada = true, recibeDesbloqueos = true)
        assertTrue(resultado is GuardaEjecucion.ResultadoEvaluacion.Abstenerse)
    }

    @Test
    fun `sin servicio de accesibilidad NO se difiere, se procede y falla como siempre`() {
        // Important 1 de la revisión: si el servicio de accesibilidad no está
        // conectado no existe el receptor de ACTION_USER_PRESENT, así que la
        // diferida sería inalcanzable — una promesa ("se marcará apenas
        // desbloquees") que nadie puede cumplir, en el canal de importancia baja, y
        // la verdad recién una hora después. Antes de esta función ese caso era un
        // SERVICIO_NO_ACTIVO inmediato con su reintento de 2 minutos:
        // estrictamente mejor. Se vuelve a ese camino.
        val s = Settings(habilitado = true)
        val resultado = GuardaEjecucion.evaluar(
            s, MarkType.ENTRADA, emptyList(), en("2026-11-18T08:00"),
            pantallaBloqueada = true, recibeDesbloqueos = false,
        )
        assertEquals(GuardaEjecucion.ResultadoEvaluacion.Proceder, resultado)
    }

    @Test
    fun `sin servicio de accesibilidad y con pantalla desbloqueada tampoco cambia nada`() {
        val s = Settings(habilitado = true)
        val resultado = GuardaEjecucion.evaluar(
            s, MarkType.ENTRADA, emptyList(), en("2026-11-18T08:00"),
            pantallaBloqueada = false, recibeDesbloqueos = false,
        )
        assertEquals(GuardaEjecucion.ResultadoEvaluacion.Proceder, resultado)
    }

    @Test
    fun `ya marcado hoy sigue ganando aunque no haya servicio de accesibilidad`() {
        val s = Settings(habilitado = true)
        val entries = listOf(entry(tipo = MarkType.ENTRADA, resultado = Resultado.EXITO, ensayo = false))
        val resultado = GuardaEjecucion.evaluar(
            s, MarkType.ENTRADA, entries, en("2026-11-18T09:05"),
            pantallaBloqueada = true, recibeDesbloqueos = false,
        )
        assertTrue(resultado is GuardaEjecucion.ResultadoEvaluacion.Abstenerse)
    }

    @Test
    fun `con la pantalla desbloqueada se procede como siempre`() {
        val s = Settings(habilitado = true)
        val resultado = GuardaEjecucion.evaluar(s, MarkType.ENTRADA, emptyList(), en("2026-11-18T08:00"), pantallaBloqueada = false, recibeDesbloqueos = true)
        assertEquals(GuardaEjecucion.ResultadoEvaluacion.Proceder, resultado)
    }
}
