package cl.automarca.buk.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek

class SettingsCodecTest {

    @Test
    fun `ida y vuelta conserva el conjunto`() {
        val dias = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
        assertEquals(dias, SettingsCodec.deserializarDias(SettingsCodec.serializarDias(dias)))
    }

    @Test
    fun `conjunto vacio ida y vuelta`() {
        assertEquals(emptySet<DayOfWeek>(), SettingsCodec.deserializarDias(SettingsCodec.serializarDias(emptySet())))
    }

    @Test
    fun `entrada corrupta se ignora sin lanzar`() {
        assertEquals(setOf(DayOfWeek.MONDAY), SettingsCodec.deserializarDias("1,basura,99"))
    }
}
