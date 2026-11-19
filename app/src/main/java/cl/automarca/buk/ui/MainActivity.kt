package cl.automarca.buk.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.lifecycle.viewmodel.compose.viewModel

class MainActivity : ComponentActivity() {

    private val pedirNotificaciones =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pedirNotificaciones.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        setContent {
            MaterialTheme {
                Surface {
                    val vm: MainViewModel = viewModel()
                    MainScreen(
                        vm,
                        onPedirNotificaciones = {
                            pedirNotificaciones.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        },
                    )
                }
            }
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
