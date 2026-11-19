package cl.automarca.buk.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Resultado

@Entity(tableName = "marcas")
data class MarkLogEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochMillis: Long,
    val tipo: MarkType,
    val modoEnsayo: Boolean,
    val resultado: Resultado,
    val detalle: String,
    val duracionMs: Long,
)
