package cl.automarca.buk.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.automarca.buk.domain.MarcaDiferida
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.ZONA
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDateTime
import java.time.ZonedDateTime

/**
 * La diferida tiene que sobrevivir a la muerte del proceso: ColorOS mata este
 * proceso de rutina, y la ventana de espera es precisamente una hora con el
 * teléfono quieto en un bolsillo — el mejor momento posible para que el gestor de
 * batería del fabricante haga limpieza. Si esto no sobrevive, la función entera no
 * existe.
 *
 * Instrumentado y no Robolectric, igual que [SettingsRepositoryPrefsTest]: lo que
 * se quiere ejercitar es un `SharedPreferences` real contra un `Context` real.
 */
@RunWith(AndroidJUnit4::class)
class DiferidoRepositoryPrefsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun limpiar() = borrarPrefs()

    @After fun limpiarDespues() = borrarPrefs()

    private fun borrarPrefs() {
        context.getSharedPreferences(DiferidoRepositoryPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        Unit
    }

    private fun zdt(texto: String): ZonedDateTime =
        ZonedDateTime.of(LocalDateTime.parse(texto), ZONA)

    private fun diferida(
        tipo: MarkType = MarkType.ENTRADA,
        desde: String = "2026-11-19T08:00",
        expira: String = "2026-11-19T09:00",
    ) = MarcaDiferida(tipo, zdt(desde), zdt(expira))

    @Test fun sin_nada_guardado_no_hay_nada_pendiente() {
        val repo = DiferidoRepositoryPrefs(context)
        assertNull(repo.pendiente(MarkType.ENTRADA))
        assertTrue(repo.pendientes().isEmpty())
    }

    @Test fun ida_y_vuelta_conserva_el_instante_exacto() {
        val original = diferida()
        DiferidoRepositoryPrefs(context).guardar(original)

        // Instancia nueva a propósito: lo que se prueba es lo que quedó en disco.
        assertEquals(original, DiferidoRepositoryPrefs(context).pendiente(MarkType.ENTRADA))
    }

    @Test fun entrada_y_salida_no_se_pisan() {
        // Horarios cercanos y teléfono bloqueado todo el rato: las dos pueden estar
        // esperando a la vez. Con una sola ranura, la segunda borraría a la primera
        // y esa marca desaparecería en silencio.
        val repo = DiferidoRepositoryPrefs(context)
        val entrada = diferida(tipo = MarkType.ENTRADA)
        val salida = diferida(tipo = MarkType.SALIDA, desde = "2026-11-19T08:30", expira = "2026-11-19T09:30")
        repo.guardar(entrada)
        repo.guardar(salida)

        assertEquals(listOf(entrada, salida), DiferidoRepositoryPrefs(context).pendientes())
    }

    @Test fun borrar_consume_solo_el_tipo_pedido() {
        val repo = DiferidoRepositoryPrefs(context)
        repo.guardar(diferida(tipo = MarkType.ENTRADA))
        repo.guardar(diferida(tipo = MarkType.SALIDA))

        repo.borrar(MarkType.ENTRADA)

        val recargado = DiferidoRepositoryPrefs(context)
        assertNull(recargado.pendiente(MarkType.ENTRADA))
        assertEquals(MarkType.SALIDA, recargado.pendiente(MarkType.SALIDA)?.tipo)
    }

    @Test fun borrar_dos_veces_no_lanza() {
        // `GestorDiferidas.consumir` despacha la marca solo si esto tuvo éxito; si
        // un segundo borrado lanzara, un `ACTION_USER_PRESENT` repetido terminaría
        // en una rama de error en vez de en un no-op.
        val repo = DiferidoRepositoryPrefs(context)
        repo.guardar(diferida())
        repo.borrar(MarkType.ENTRADA)
        repo.borrar(MarkType.ENTRADA)
        assertNull(DiferidoRepositoryPrefs(context).pendiente(MarkType.ENTRADA))
    }

    @Test fun media_fila_guardada_se_lee_como_nada_pendiente() {
        // Escritura interrumpida o archivo de prefs corrupto: una diferida sin
        // ventana no se podría cerrar nunca, y una ventana sin marca no tiene qué
        // ejecutar. Ante media fila, no hay nada pendiente.
        context.getSharedPreferences(DiferidoRepositoryPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putLong("diferida_ENTRADA_desde", 1_000_000L).commit()

        assertNull(DiferidoRepositoryPrefs(context).pendiente(MarkType.ENTRADA))
    }
}
