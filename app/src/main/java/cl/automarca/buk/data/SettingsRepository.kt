package cl.automarca.buk.data

import android.content.Context
import cl.automarca.buk.domain.Settings
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

interface SettingsRepository {
    fun cargar(): Settings
    fun guardar(settings: Settings)
}

object SettingsCodec {
    fun serializarDias(dias: Set<DayOfWeek>): String =
        dias.map { it.value }.sorted().joinToString(",")

    fun deserializarDias(texto: String): Set<DayOfWeek> =
        texto.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..7 }
            .map { DayOfWeek.of(it) }
            .toSet()
}

class SettingsRepositoryPrefs(context: Context) : SettingsRepository {

    private val prefs = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun cargar(): Settings {
        val porDefecto = Settings()
        return Settings(
            habilitado = prefs.getBoolean(HABILITADO, porDefecto.habilitado),
            modoEnsayo = prefs.getBoolean(ENSAYO, porDefecto.modoEnsayo),
            horaEntrada = leerHora(ENTRADA, porDefecto.horaEntrada),
            horaSalida = leerHora(SALIDA, porDefecto.horaSalida),
            diasActivos = prefs.getString(DIAS, null)
                ?.let(SettingsCodec::deserializarDias)
                ?: porDefecto.diasActivos,
            pausadoHasta = prefs.getString(PAUSA, null)
                ?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        )
    }

    override fun guardar(settings: Settings) {
        prefs.edit().apply {
            putBoolean(HABILITADO, settings.habilitado)
            putBoolean(ENSAYO, settings.modoEnsayo)
            putString(ENTRADA, settings.horaEntrada.toString())
            putString(SALIDA, settings.horaSalida.toString())
            putString(DIAS, SettingsCodec.serializarDias(settings.diasActivos))
            putString(PAUSA, settings.pausadoHasta?.toString())
        }.apply()
    }

    private fun leerHora(clave: String, porDefecto: LocalTime): LocalTime =
        prefs.getString(clave, null)
            ?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
            ?: porDefecto

    companion object {
        // internal, no private: SettingsRepositoryPrefsTest (androidTest) necesita
        // el nombre real del archivo de SharedPreferences para las pruebas de
        // corrupción. Antes lo tenía repetido como literal; si alguien renombraba
        // este archivo, esas pruebas seguirían pasando en silencio contra un
        // archivo que ya no es el real. El resto de las claves se queda privado:
        // no son parte de ningún contrato que valga la pena exponer.
        internal const val PREFS_NAME = "buk_auto_marca"

        private const val HABILITADO = "habilitado"
        const val ENSAYO = "modo_ensayo"
        const val ENTRADA = "hora_entrada"
        const val SALIDA = "hora_salida"
        const val DIAS = "dias_activos"
        const val PAUSA = "pausado_hasta"
    }
}
