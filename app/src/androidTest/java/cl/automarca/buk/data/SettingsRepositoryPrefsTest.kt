package cl.automarca.buk.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.automarca.buk.domain.Settings
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/**
 * `cargar()` está en los cuatro caminos que rearman la cadena de alarmas
 * (`BootReceiver`, `AlarmReceiver.recuperar`, `EjecucionService` y
 * `MainViewModel`), y `diasActivos` vacío-vs-ausente decide si
 * `MarkScheduler.proximaMarca` devuelve null — es decir, si la cadena sigue viva.
 * No tenía un solo test ejecutado: `SettingsCodecTest` cubre el códec de días, no
 * el ida y vuelta contra `SharedPreferences`.
 *
 * Instrumentado y no Robolectric: acá hay un `Context` real y un
 * `SharedPreferences` real, que es justo lo que se quiere ejercitar.
 */
@RunWith(AndroidJUnit4::class)
class SettingsRepositoryPrefsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before fun limpiar() = borrarPrefs()

    @After fun limpiarDespues() = borrarPrefs()

    private fun borrarPrefs() {
        context.getSharedPreferences(SettingsRepositoryPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        Unit
    }

    @Test fun sin_nada_guardado_devuelve_los_valores_por_defecto() {
        val s = SettingsRepositoryPrefs(context).cargar()
        assertEquals(Settings(), s)
        // El valor que importa: cinco días hábiles, no un conjunto vacío.
        assertEquals(5, s.diasActivos.size)
    }

    @Test fun ida_y_vuelta_conserva_cada_campo() {
        val repo = SettingsRepositoryPrefs(context)
        val original = Settings(
            habilitado = true,
            modoEnsayo = false,
            horaEntrada = LocalTime.of(8, 45),
            horaSalida = LocalTime.of(17, 5),
            diasActivos = setOf(DayOfWeek.TUESDAY, DayOfWeek.SATURDAY, DayOfWeek.SUNDAY),
            pausadoHasta = LocalDate.of(2026, 12, 25),
        )
        repo.guardar(original)

        // Instancia nueva a propósito: lo que se prueba es lo que quedó en disco,
        // no un campo en memoria.
        assertEquals(original, SettingsRepositoryPrefs(context).cargar())
    }

    @Test fun dias_vacio_persiste_vacio_y_no_vuelve_a_los_por_defecto() {
        val repo = SettingsRepositoryPrefs(context)
        repo.guardar(Settings(habilitado = true, diasActivos = emptySet()))

        val recargado = SettingsRepositoryPrefs(context).cargar()
        // Si esto volviera a los cinco días por defecto, el usuario que apaga todos
        // los días vería marcas que creyó haber desactivado. Si en cambio el caso
        // "ausente" devolviera vacío, proximaMarca daría null en una instalación
        // nueva y la cadena nacería muerta. Son dos estados distintos y lo son acá.
        assertTrue(recargado.diasActivos.isEmpty())
    }

    @Test fun pausa_nula_se_guarda_como_nula() {
        val repo = SettingsRepositoryPrefs(context)
        repo.guardar(Settings(pausadoHasta = LocalDate.of(2026, 12, 25)))
        repo.guardar(Settings(pausadoHasta = null))

        assertNull(SettingsRepositoryPrefs(context).cargar().pausadoHasta)
    }

    @Test fun una_hora_corrupta_cae_al_valor_por_defecto_sin_lanzar() {
        context.getSharedPreferences(SettingsRepositoryPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString("hora_entrada", "no-es-una-hora").commit()

        // cargar() no puede lanzar: está en los cuatro caminos que rearman la cadena.
        assertEquals(Settings().horaEntrada, SettingsRepositoryPrefs(context).cargar().horaEntrada)
    }

    @Test fun una_pausa_corrupta_queda_en_null_sin_lanzar() {
        context.getSharedPreferences(SettingsRepositoryPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putString("pausado_hasta", "ayer").commit()

        assertNull(SettingsRepositoryPrefs(context).cargar().pausadoHasta)
    }
}
