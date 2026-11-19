package cl.automarca.buk.automation

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class TapperTest {

    private val boton = NodeRef("entrada", "Entrada", Bounds(216, 822, 864, 1185), clickable = false)

    @Test
    fun `usa ACTION_CLICK cuando el nodo lo acepta`() = runTest {
        var gestos = 0
        val tapper = Tapper(
            clicker = { true },
            gestos = { _, _ -> gestos++; true },
        )
        assertEquals(TapResult.ClickNativo, tapper.tocar(boton))
        assertEquals(0, gestos)
    }

    @Test
    fun `cae a gesto en el centro cuando ACTION_CLICK falla`() = runTest {
        val tapper = Tapper(clicker = { false }, gestos = { _, _ -> true })
        assertEquals(TapResult.Gesto(540, 1003), tapper.tocar(boton))
    }

    @Test
    fun `reporta fallo si el gesto no se despacha`() = runTest {
        val tapper = Tapper(clicker = { false }, gestos = { _, _ -> false })
        val r = tapper.tocar(boton)
        assertEquals(TapResult.Fallo("El gesto no fue despachado por el sistema"), r)
    }

    @Test
    fun `reporta fallo si el nodo no tiene id ni bounds utilizables`() = runTest {
        val tapper = Tapper(clicker = { false }, gestos = { _, _ -> true })
        val vacio = NodeRef(null, null, Bounds(0, 0, 0, 0), clickable = false)
        assertEquals(TapResult.Fallo("El nodo no tiene bounds utilizables"), tapper.tocar(vacio))
    }
}
