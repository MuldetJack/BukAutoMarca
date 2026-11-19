package cl.automarca.buk.ui

import android.app.AlarmManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import androidx.core.content.ContextCompat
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
                alarmaExacta = alarmManager.canScheduleExactAlarms(),
                notificaciones = ContextCompat.checkSelfPermission(
                    context,
                    android.Manifest.permission.POST_NOTIFICATIONS,
                ) == PackageManager.PERMISSION_GRANTED,
                overlay = AndroidSettings.canDrawOverlays(context),
                bateriaSinOptimizar = power.isIgnoringBatteryOptimizations(context.packageName),
            )
        }
    }
}
