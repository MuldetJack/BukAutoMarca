package cl.automarca.buk.scheduler

import cl.automarca.buk.domain.MarkType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regresión directa de Critical 1 (revisión de la Tarea 10): el espacio de
 * request codes del reintento tiene que ser distinto del regular (para no
 * colisionar) pero [AlarmManagerGateway.cancelarTodo] tiene que cancelar
 * ambos — ver ese archivo.
 *
 * [AlarmRequestCodes.espacios] es la lista que `cancelarTodo()` recorre
 * literalmente (no una aproximación paralela — ver la ronda 2 de esa revisión,
 * que marcó la versión anterior de este archivo como casi tautológica porque
 * solo probaba la aritmética y nunca lo que `cancelarTodo()` realmente barre).
 * Que `alarmManager.cancel(...)` se invoque de verdad para cada entrada sigue
 * sin ser verificable en una prueba JVM sin Robolectric ni dispositivo (no
 * disponibles en este entorno); lo que esto prueba es que la LISTA que
 * `cancelarTodo()` consume — por estructura, no por copia — incluye los tres
 * espacios para ambos tipos.
 *
 * El tercer espacio ([AlarmRequestCodes.Espacio.EXPIRACION], marca diferida) se
 * sumó convirtiendo el `Boolean esReintento` en un enum: con dos espacios un
 * booleano alcanzaba, con tres ya no, y una lista paralela de pares era
 * exactamente lo que esa revisión prohibió. Las bases se eligieron para que los
 * request codes REGULAR y REINTENTO sigan valiendo lo mismo que antes: una
 * actualización de la app no debe dejar huérfana una alarma ya armada.
 */
class AlarmRequestCodesTest {

    @Test
    fun `el codigo de reintento es distinto del regular para cada tipo`() {
        MarkType.entries.forEach { tipo ->
            assertNotEquals(AlarmRequestCodes.regular(tipo), AlarmRequestCodes.reintento(tipo))
        }
    }

    @Test
    fun `los codigos regulares no chocan entre tipos`() {
        val regulares = MarkType.entries.map(AlarmRequestCodes::regular)
        assertEquals(regulares.distinct().size, regulares.size)
    }

    @Test
    fun `ningun codigo choca con otro, en ningun espacio ni tipo`() {
        val todos = AlarmRequestCodes.espacios().map { (tipo, espacio) ->
            AlarmRequestCodes.codigo(tipo, espacio)
        }
        assertEquals(todos.distinct().size, todos.size)
    }

    @Test
    fun `espacios incluye los tres espacios de cada tipo`() {
        val espacios = AlarmRequestCodes.espacios()
        MarkType.entries.forEach { tipo ->
            AlarmRequestCodes.Espacio.entries.forEach { espacio ->
                assertTrue("falta el espacio $espacio de $tipo", espacios.contains(tipo to espacio))
            }
        }
    }

    @Test
    fun `espacios cubre exactamente los seis pares esperados`() {
        // Literal y no derivado del mismo enum que se prueba (ronda 1 de la
        // revisión: la versión anterior calculaba el tamaño esperado como
        // `tipos * espacios`, así que habría pasado igual si se agregara o se
        // perdiera un espacio). Esto es lo que cancelarTodo() debe barrer, escrito
        // a mano: si alguien agrega un espacio, este test obliga a mirarlo.
        assertEquals(
            listOf(
                MarkType.ENTRADA to AlarmRequestCodes.Espacio.REGULAR,
                MarkType.ENTRADA to AlarmRequestCodes.Espacio.REINTENTO,
                MarkType.ENTRADA to AlarmRequestCodes.Espacio.EXPIRACION,
                MarkType.SALIDA to AlarmRequestCodes.Espacio.REGULAR,
                MarkType.SALIDA to AlarmRequestCodes.Espacio.REINTENTO,
                MarkType.SALIDA to AlarmRequestCodes.Espacio.EXPIRACION,
            ),
            AlarmRequestCodes.espacios(),
        )
    }

    @Test
    fun `los tres espacios tienen valores literales fijos`() {
        // Contrato con las alarmas ya armadas en el teléfono del usuario: si estos
        // números cambiaran, cancelarTodo() dejaría de poder cancelar lo armado por
        // la versión anterior y quedaría una alarma zombi capaz de marcar dos veces.
        // Por eso los tres van fijados con literales, no con la misma aritmética
        // que implementa `codigo()`.
        MarkType.entries.forEach { tipo ->
            assertEquals(tipo.ordinal, AlarmRequestCodes.regular(tipo))
            assertEquals(100 + tipo.ordinal, AlarmRequestCodes.reintento(tipo))
            assertEquals(200 + tipo.ordinal, AlarmRequestCodes.expiracion(tipo))
        }
    }

    @Test
    fun `el espacio de expiracion no pisa al regular ni al reintento`() {
        MarkType.entries.forEach { tipo ->
            val expiracion = AlarmRequestCodes.expiracion(tipo)
            assertNotEquals(AlarmRequestCodes.regular(tipo), expiracion)
            assertNotEquals(AlarmRequestCodes.reintento(tipo), expiracion)
        }
    }
}
