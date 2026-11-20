package cl.automarca.buk.ui

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.lifecycle.viewmodel.compose.viewModel
import cl.automarca.buk.ui.theme.BukTheme

class MainActivity : ComponentActivity() {

    private val pedirNotificaciones =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pedirNotificacionesSiCorresponde()
        setContent {
            BukTheme {
                // color = background del esquema: el diseño apila tarjetas blancas
                // sobre un gris muy claro, y un Surface sin color las dejaría
                // blanco-sobre-blanco, sin separación visible entre tarjeta y fondo.
                Surface(color = MaterialTheme.colorScheme.background) {
                    val vm: MainViewModel = viewModel()
                    MainScreen(
                        vm,
                        onPedirNotificaciones = ::pedirNotificacionesSiCorresponde,
                    )
                }
            }
        }
    }

    /**
     * `POST_NOTIFICATIONS` es un permiso de runtime recién desde API 33. En API 29-32
     * no existe: pedirlo no abre ningún diálogo y el callback vuelve denegado, así que
     * lanzarlo es ruido. En esas versiones las notificaciones vienen habilitadas por
     * defecto y solo se apagan desde Ajustes — por eso `EstadoPermisos` las consulta
     * con `NotificationManagerCompat.areNotificationsEnabled()`, que es la pregunta
     * correcta en todas las versiones, y `MainScreen` oculta el botón "Pedir" bajo
     * API 33 dejando solo el que abre Ajustes.
     */
    private fun pedirNotificacionesSiCorresponde() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pedirNotificaciones.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onResume() {
        super.onResume()
        // El estado de permisos puede cambiar mientras el usuario está en Ajustes.
        // El refresco real ocurre en MainScreen vía un observer de ON_RESUME sobre
        // el ciclo de vida de la composición (ver MainScreen.kt), que es quien
        // controla la ventana de vida del ViewModel.
    }
}
