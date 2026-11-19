package cl.automarca.buk.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EstadoPermisosTest {

    private val todos = EstadoPermisos(
        accesibilidad = true,
        alarmaExacta = true,
        notificaciones = true,
        overlay = true,
        bateriaSinOptimizar = true,
    )

    @Test
    fun `con los cinco concedidos esta listo`() {
        assertTrue(todos.todosConcedidos)
        assertTrue(todos.faltantes.isEmpty())
    }

    @Test
    fun `lista los faltantes con nombre legible`() {
        val estado = todos.copy(accesibilidad = false, overlay = false)
        assertFalse(estado.todosConcedidos)
        assertEquals(
            listOf("Servicio de accesibilidad", "Mostrar sobre otras apps"),
            estado.faltantes,
        )
    }
}
