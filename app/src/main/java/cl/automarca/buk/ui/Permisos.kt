package cl.automarca.buk.ui

import android.app.AlarmManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.core.app.NotificationManagerCompat
import cl.automarca.buk.automation.BukAccessibilityService

data class EstadoPermisos(
    val accesibilidad: Boolean,
    val alarmaExacta: Boolean,
    val notificaciones: Boolean,
    val overlay: Boolean,
    val bateriaSinOptimizar: Boolean,
) {
    val todosConcedidos: Boolean
        get() = accesibilidad && alarmaExacta && notificaciones && overlay && bateriaSinOptimizar

    val faltantes: List<String>
        get() = buildList {
            if (!accesibilidad) add("Servicio de accesibilidad")
            if (!alarmaExacta) add("Alarmas exactas")
            if (!notificaciones) add("Notificaciones")
            if (!overlay) add("Mostrar sobre otras apps")
            if (!bateriaSinOptimizar) add("Batería sin optimizar")
        }

    companion object {
        fun leer(context: Context): EstadoPermisos {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val power = context.getSystemService(Context.POWER_SERVICE) as PowerManager
            return EstadoPermisos(
                accesibilidad = BukAccessibilityService.instancia != null,
                alarmaExacta = puedeProgramarAlarmasExactas(alarmManager),
                notificaciones = NotificationManagerCompat.from(context).areNotificationsEnabled(),
                overlay = AndroidSettings.canDrawOverlays(context),
                bateriaSinOptimizar = power.isIgnoringBatteryOptimizations(context.packageName),
            )
        }

        /**
         * `canScheduleExactAlarms()` existe desde API 31. En API 29-30 no solo no existe
         * el método —llamarlo lanza `NoSuchMethodError` apenas se abre la pantalla
         * principal— sino que tampoco existe el permiso: `setExactAndAllowWhileIdle`
         * está disponible para cualquier app, así que en esas versiones la condición
         * se cumple por construcción y devolver `true` es el valor correcto, no un
         * fallback optimista.
         *
         * Consecuencia para la UI: en API 29-30 la fila "Alarmas exactas" de la tarjeta
         * de permisos nunca se renderiza, que es justamente lo que mantiene fuera de
         * alcance la constante `ACTION_REQUEST_SCHEDULE_EXACT_ALARM` (API 31) en
         * `MainScreen`.
         */
        private fun puedeProgramarAlarmasExactas(alarmManager: AlarmManager): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                alarmManager.canScheduleExactAlarms()
            } else {
                true
            }
    }
}
