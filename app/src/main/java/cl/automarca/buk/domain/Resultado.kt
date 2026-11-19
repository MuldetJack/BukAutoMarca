package cl.automarca.buk.domain

/**
 * Etapas de la máquina de estados. La [etiqueta] existe porque el nombre de la
 * constante se filtraba tal cual a texto que lee el usuario (B2 de la revisión
 * final): `MarkOutcome.Fallo.detalle` componía "(estado LAUNCH)" / "(estado
 * AWAIT_SCREEN)" y eso terminaba en una notificación en español y en el historial.
 * El nombre sigue siendo el token interno; la etiqueta es lo único que se muestra.
 */
enum class Estado(val etiqueta: String) {
    LAUNCH("apertura de Buk"),
    AWAIT_SCREEN("carga de la pantalla"),
    LOCATE("búsqueda del botón"),
    TAP("toque"),
    VERIFY("verificación"),
    DONE("cierre"),
}

enum class Causa(val mensaje: String) {
    SERVICIO_NO_ACTIVO("El servicio de accesibilidad no está activo"),
    BUK_NO_ABRE("No se pudo abrir la app de Buk"),
    PANTALLA_NO_CARGA("La pantalla de Buk no terminó de cargar"),
    BOTON_NO_ENCONTRADO("No se encontró el botón en pantalla"),
    TAP_FALLIDO("El toque no se pudo despachar"),
}

enum class Resultado { EXITO, INDETERMINADO, FALLO }

sealed interface MarkOutcome {
    val resultado: Resultado
    val detalle: String

    data class Exito(val via: String) : MarkOutcome {
        override val resultado = Resultado.EXITO
        override val detalle = "Marca confirmada ($via)"
    }

    data class Ensayo(val x: Int, val y: Int) : MarkOutcome {
        override val resultado = Resultado.EXITO
        override val detalle = "Ensayo: botón detectado en ($x, $y), sin tocar"
    }

    data class Indeterminado(override val detalle: String) : MarkOutcome {
        override val resultado = Resultado.INDETERMINADO
    }

    data class Fallo(val estado: Estado, val causa: Causa) : MarkOutcome {
        override val resultado = Resultado.FALLO
        override val detalle = "${causa.mensaje} (etapa: ${estado.etiqueta})"
    }
}
