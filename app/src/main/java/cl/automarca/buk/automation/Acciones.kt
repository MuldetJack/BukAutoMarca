package cl.automarca.buk.automation

fun interface GestureDispatcher {
    suspend fun tap(x: Int, y: Int): Boolean
}

fun interface NodeClicker {
    /** `ACTION_CLICK` sobre el nodo vivo con ese id. Devuelve false si no aplica. */
    suspend fun clickPorId(viewId: String): Boolean
}

fun interface AppLauncher {
    fun lanzar(): Boolean
}

fun interface HomeNavigator {
    /** Deja el launcher al frente. `false` si el sistema rechazó la acción. */
    fun irAlHome(): Boolean
}
