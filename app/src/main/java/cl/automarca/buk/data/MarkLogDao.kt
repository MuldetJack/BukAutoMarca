package cl.automarca.buk.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MarkLogDao {
    @Insert
    suspend fun insertar(entry: MarkLogEntry): Long

    @Query("SELECT * FROM marcas ORDER BY epochMillis DESC LIMIT :limite")
    fun ultimas(limite: Int = 50): Flow<List<MarkLogEntry>>

    @Query("SELECT * FROM marcas ORDER BY epochMillis DESC LIMIT :limite")
    suspend fun ultimasAhora(limite: Int = 50): List<MarkLogEntry>

    /**
     * Borra todo lo estrictamente anterior a [bordeEpochMillis]. Devuelve cuántas
     * filas se fueron.
     *
     * `<` y no `<=`, y el borde lo calcula [cl.automarca.buk.scheduler.PoliticaHistorial.inicioDeHoyMillis]:
     * las filas de HOY no se borran nunca. No es cortesía — [cl.automarca.buk.scheduler.GuardaEjecucion.yaMarcadoHoy]
     * lee esas filas para saber si ya hubo un intento hoy, y es lo único que impide
     * que una marca se despache dos veces. Un `DELETE FROM marcas` liso sería, en
     * la práctica, un botón para marcar dos veces el mismo día.
     */
    @Query("DELETE FROM marcas WHERE epochMillis < :bordeEpochMillis")
    suspend fun borrarAnterioresA(bordeEpochMillis: Long): Int
}
