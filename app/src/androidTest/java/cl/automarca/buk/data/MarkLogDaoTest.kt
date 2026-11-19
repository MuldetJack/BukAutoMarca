package cl.automarca.buk.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Resultado
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MarkLogDaoTest {

    private lateinit var db: AppDatabase

    @Before fun abrir() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).build()
    }

    @After fun cerrar() = db.close()

    @Test fun devuelve_las_marcas_mas_recientes_primero() = runBlocking {
        val dao = db.marcas()
        dao.insertar(entrada(epochMillis = 1_000))
        dao.insertar(entrada(epochMillis = 3_000))
        dao.insertar(entrada(epochMillis = 2_000))

        val orden = dao.ultimasAhora().map { it.epochMillis }
        assertEquals(listOf(3_000L, 2_000L, 1_000L), orden)
    }

    @Test fun borra_solo_lo_estrictamente_anterior_al_borde() = runBlocking {
        // El borde lo calcula PoliticaHistorial (probado aparte, con el cambio de
        // hora incluido). Lo que se prueba acá es el SQL: que sea `<` y no `<=`, y
        // que no se lleve nada de lo que viene después. La fila justo en el borde es
        // la de las 00:00 de hoy, y esa es exactamente la que GuardaEjecucion.
        // yaMarcadoHoy necesita para no dejar marcar dos veces.
        val dao = db.marcas()
        dao.insertar(entrada(epochMillis = 998))
        dao.insertar(entrada(epochMillis = 999))
        dao.insertar(entrada(epochMillis = 1_000))
        dao.insertar(entrada(epochMillis = 1_001))

        val borradas = dao.borrarAnterioresA(1_000)

        assertEquals(2, borradas)
        assertEquals(
            listOf(1_001L, 1_000L),
            dao.ultimasAhora().map { it.epochMillis },
        )
    }

    @Test fun borrar_sin_nada_anterior_no_borra_nada() = runBlocking {
        val dao = db.marcas()
        dao.insertar(entrada(epochMillis = 5_000))

        assertEquals(0, dao.borrarAnterioresA(1_000))
        assertEquals(1, dao.ultimasAhora().size)
    }

    private fun entrada(epochMillis: Long) = MarkLogEntry(
        epochMillis = epochMillis,
        tipo = MarkType.ENTRADA,
        modoEnsayo = true,
        resultado = Resultado.EXITO,
        detalle = "prueba",
        duracionMs = 10,
    )
}
