package cl.automarca.buk.domain

import java.time.ZonedDateTime

enum class MarkType(val viewId: String, val textoVisible: String) {
    ENTRADA("entrada", "Entrada"),
    SALIDA("salida", "Salida"),
}

data class MarkRequest(
    val tipo: MarkType,
    val programadaPara: ZonedDateTime,
)
