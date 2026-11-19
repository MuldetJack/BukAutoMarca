package cl.automarca.buk.data

import android.content.Context
import cl.automarca.buk.domain.MarcaDiferida
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.ZONA
import java.time.Instant
import java.time.ZonedDateTime

/**
 * Las marcas que quedaron esperando un desbloqueo.
 *
 * Tiene que sobrevivir a la muerte del proceso: ColorOS mata este proceso de
 * rutina, y una espera que vive solo en memoria se evapora justo en el escenario
 * que esta función existe para cubrir (el teléfono en el bolsillo durante una
 * hora, sin que nadie lo toque — el mejor momento posible para que el gestor de
 * batería del fabricante haga limpieza). Por eso `SharedPreferences` y no un
 * campo estático, y por eso el estado se lee de disco en cada consulta en vez de
 * cachearse.
 *
 * Una diferida por [MarkType], no una global: entrada y salida pueden estar
 * esperando a la vez (horarios cercanos, teléfono bloqueado todo el rato) y una
 * sola ranura haría que la segunda pisara a la primera — una marca omitida en
 * silencio, justo lo que el proyecto no se permite.
 */
interface DiferidoRepository {
    /** La diferida pendiente de [tipo], o `null` si no hay ninguna. */
    fun pendiente(tipo: MarkType): MarcaDiferida?

    /** Todas las diferidas pendientes, en orden de [MarkType]. */
    fun pendientes(): List<MarcaDiferida>

    /**
     * Persiste [diferida]. Devuelve `false` si la escritura NO llegó a disco: el
     * llamador no puede prometerle al usuario una espera que no va a sobrevivir a
     * la muerte del proceso.
     */
    fun guardar(diferida: MarcaDiferida): Boolean

    /**
     * Consume la diferida de [tipo]. Idempotente. Devuelve `false` si el borrado
     * NO llegó a disco — y entonces el llamador NO debe despachar la marca: sin la
     * garantía de que el estado quedó borrado, despachar es arriesgar un segundo
     * despacho de la misma marca.
     */
    fun borrar(tipo: MarkType): Boolean
}

class DiferidoRepositoryPrefs(context: Context) : DiferidoRepository {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun pendiente(tipo: MarkType): MarcaDiferida? {
        val desde = prefs.getLong(clave(tipo, DESDE), AUSENTE)
        val expira = prefs.getLong(clave(tipo, EXPIRA), AUSENTE)
        // Ambas o ninguna: media fila guardada (una escritura interrumpida, un
        // archivo de prefs corrupto) se trata como "no hay nada pendiente". Una
        // diferida sin ventana no se podría cerrar nunca, y una ventana sin marca no
        // tiene qué ejecutar.
        if (desde == AUSENTE || expira == AUSENTE) return null
        return MarcaDiferida(tipo, aZoned(desde), aZoned(expira))
    }

    override fun pendientes(): List<MarcaDiferida> = MarkType.entries.mapNotNull(::pendiente)

    /**
     * `commit()` y no `apply()`, a diferencia de [SettingsRepositoryPrefs]: esto se
     * escribe justo antes de que el proceso pueda morir (es el mismo instante en que
     * se decide no hacer nada durante una hora), y `apply()` solo promete la
     * escritura "en algún momento" — y, peor, no devuelve nada que el llamador pueda
     * mirar. Es una escritura puntual y chica; el costo de bloquear acá es menor que
     * el de perderla.
     */
    override fun guardar(diferida: MarcaDiferida): Boolean =
        prefs.edit()
            .putLong(clave(diferida.tipo, DESDE), diferida.diferidaEn.toInstant().toEpochMilli())
            .putLong(clave(diferida.tipo, EXPIRA), diferida.expiraEn.toInstant().toEpochMilli())
            .commit()

    /**
     * También `commit()`, y por una razón más fuerte: borrar es "consumir", y el
     * llamador despacha la marca solo si esto tuvo éxito (ver
     * `GestorDiferidas.consumir`). Con `apply()`, o descartando este `Boolean`, un
     * "éxito" acá no diría nada sobre si el disco llegó a enterarse, y un proceso
     * muerto en el medio dejaría la diferida viva para un segundo despacho: una
     * marca duplicada.
     */
    override fun borrar(tipo: MarkType): Boolean =
        prefs.edit()
            .remove(clave(tipo, DESDE))
            .remove(clave(tipo, EXPIRA))
            .commit()

    private fun aZoned(epochMillis: Long): ZonedDateTime =
        ZonedDateTime.ofInstant(Instant.ofEpochMilli(epochMillis), ZONA)

    private fun clave(tipo: MarkType, sufijo: String): String = "diferida_${tipo.name}_$sufijo"

    companion object {
        // internal, no private: igual que en SettingsRepositoryPrefs, la prueba
        // instrumentada necesita el nombre real del archivo para no pasar en
        // silencio contra uno que ya no existe.
        internal const val PREFS_NAME = "buk_auto_marca_diferidas"

        private const val DESDE = "desde"
        private const val EXPIRA = "expira"
        private const val AUSENTE = -1L
    }
}
