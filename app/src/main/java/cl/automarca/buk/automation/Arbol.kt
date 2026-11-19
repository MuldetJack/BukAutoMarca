package cl.automarca.buk.automation

/** Rectángulo propio: `android.graphics.Rect` no existe en tests JVM. */
data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val centroX: Int get() = (left + right) / 2
    val centroY: Int get() = (top + bottom) / 2
    val colapsado: Boolean get() = left == 0 && top == 0 && right == 0 && bottom == 0
}

/** Instantánea inmutable de un nodo de accesibilidad. */
data class NodeRef(
    val viewId: String?,
    val texto: String?,
    val bounds: Bounds,
    val clickable: Boolean,
    val hijos: List<NodeRef> = emptyList(),
) {
    fun recorrer(): Sequence<NodeRef> = sequence {
        yield(this@NodeRef)
        hijos.forEach { yieldAll(it.recorrer()) }
    }
}

fun interface TreeSource {
    /** Árbol de la ventana activa, o null si no hay ninguna disponible. */
    fun snapshot(): NodeRef?
}
