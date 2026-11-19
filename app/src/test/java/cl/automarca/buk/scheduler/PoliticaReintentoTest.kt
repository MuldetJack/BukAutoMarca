package cl.automarca.buk.scheduler

import cl.automarca.buk.domain.Causa
import cl.automarca.buk.domain.Estado
import cl.automarca.buk.domain.MarkOutcome
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PoliticaReintentoTest {

    private val fallo = MarkOutcome.Fallo(Estado.LOCATE, Causa.BOTON_NO_ENCONTRADO)

    @Test
    fun `un fallo en el primer intento se reintenta`() {
        assertTrue(PoliticaReintento.debeReintentar(fallo, esReintento = false))
    }

    @Test
    fun `un fallo en el reintento ya no se reintenta`() {
        assertFalse(PoliticaReintento.debeReintentar(fallo, esReintento = true))
    }

    @Test
    fun `indeterminado nunca se reintenta`() {
        val indet = MarkOutcome.Indeterminado("sin confirmar")
        assertFalse(PoliticaReintento.debeReintentar(indet, esReintento = false))
        assertFalse(PoliticaReintento.debeReintentar(indet, esReintento = true))
    }

    @Test
    fun `exito nunca se reintenta`() {
        assertFalse(PoliticaReintento.debeReintentar(MarkOutcome.Exito("gesto"), esReintento = false))
    }

    @Test
    fun `ensayo nunca se reintenta`() {
        assertFalse(PoliticaReintento.debeReintentar(MarkOutcome.Ensayo(540, 1003), esReintento = false))
    }
}
