package cl.automarca.buk.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cl.automarca.buk.data.AppDatabase
import cl.automarca.buk.data.MarkLogEntry
import cl.automarca.buk.data.SettingsRepositoryPrefs
import cl.automarca.buk.domain.MarkRequest
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.RelojSistema
import cl.automarca.buk.domain.Settings
import cl.automarca.buk.domain.ZONA
import cl.automarca.buk.domain.sinPausaVencida
import cl.automarca.buk.scheduler.AlarmManagerGateway
import cl.automarca.buk.scheduler.EjecucionCoordinator
import cl.automarca.buk.scheduler.GestorDiferidas
import cl.automarca.buk.scheduler.MarkScheduler
import cl.automarca.buk.scheduler.PoliticaHistorial
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SettingsRepositoryPrefs(app)

    // Una sola instancia (B4 de la revisión final). Antes proximaMarca() construía un
    // AlarmManagerGateway nuevo — y con él un getSystemService — en cada recomposición,
    // desde dentro de un item de LazyColumn.
    private val scheduler = MarkScheduler(RelojSistema, AlarmManagerGateway(app))
    private val gestorDiferidas = GestorDiferidas(app)

    private val _settings = MutableStateFlow(repo.cargar())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _permisos = MutableStateFlow(EstadoPermisos.leer(app))
    val permisos: StateFlow<EstadoPermisos> = _permisos.asStateFlow()

    /**
     * Respaldada por estado, no recalculada en el cuerpo del composable (B4). Sigue
     * siendo una proyección de [Settings] y no una consulta a `AlarmManager` — este no
     * expone lo que tiene armado — así que se recalcula también en
     * [refrescarPermisos], que corre en cada ON_RESUME: abrir la app la pone al día.
     * Lo que impedía que mostrara una cadena muerta es A1 (init rearma), no esto.
     */
    private val _proximaMarca = MutableStateFlow<MarkRequest?>(null)
    val proximaMarca: StateFlow<MarkRequest?> = _proximaMarca.asStateFlow()

    val historial: StateFlow<List<MarkLogEntry>> =
        AppDatabase.obtener(app).marcas().ultimas()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Abrir la app rearma la cadena (A1 de la revisión final). Es el único camino de
     * recuperación que queda tras un force-stop: Android borra las alarmas de la app
     * cuando el usuario —o el gestor de batería del fabricante, que en ColorOS actúa
     * solo— la detiene a la fuerza, y en ese caso no emite ningún broadcast. Los
     * otros rearmadores no sirven ahí: `BootReceiver` necesita un reinicio o una
     * actualización, `EjecucionService` necesita que una alarma dispare primero
     * (circular) y `actualizar()` necesita que el usuario cambie una opción. Sin
     * esto, la app mostraba una "Próxima marca" que nada iba a disparar, para
     * siempre y sin avisar.
     *
     * Es idempotente: `programarSiguiente` es `cancelarTodo()` + armar la siguiente,
     * así que repetirlo en cada arranque no duplica nada. De paso limpia una pausa ya
     * vencida (B3). Va dentro de `runCatching` porque esto corre en la construcción
     * del ViewModel: un throw acá se lleva la pantalla entera.
     */
    init {
        runCatching { actualizar(_settings.value.sinPausaVencida(LocalDate.now(ZONA))) }
    }

    fun refrescarPermisos() {
        _permisos.value = EstadoPermisos.leer(getApplication())
        // La próxima marca depende de la hora actual: recalcularla al volver a la app.
        _proximaMarca.value = runCatching { scheduler.proximaMarca(_settings.value) }.getOrNull()
    }

    fun actualizar(nuevos: Settings) {
        _settings.value = nuevos
        repo.guardar(nuevos)
        scheduler.programarSiguiente(nuevos)
        // `programarSiguiente` es `cancelarTodo()` + armar la siguiente, y
        // `cancelarTodo()` barre también el espacio de expiración de las marcas
        // diferidas. Sin rearmar acá, abrir la app (init) o tocar cualquier opción
        // durante una ventana de espera le quitaría su alarma de cierre y la marca
        // quedaría esperando en silencio. Mismo patrón que en `EjecucionService` y
        // `BootReceiver`: rearmar SIEMPRE después de `programarSiguiente`.
        runCatching { gestorDiferidas.rearmarExpiraciones() }
        _proximaMarca.value = scheduler.proximaMarca(nuevos)
    }

    /**
     * Pausa hasta el final de [fecha] inclusive, o reanuda si es null.
     * Es el mecanismo del spec §13 para feriados, sin integrar un calendario.
     */
    fun pausarHasta(fecha: LocalDate?) {
        actualizar(_settings.value.copy(pausadoHasta = fecha))
    }

    /**
     * Borra el historial de días ANTERIORES. Las filas de hoy se conservan siempre.
     *
     * No es una concesión a la prolijidad: [cl.automarca.buk.scheduler.GuardaEjecucion.yaMarcadoHoy]
     * lee las filas de hoy para decidir si ya hubo un intento de marca, y es lo
     * único que impide un segundo despacho cuando algo vuelve a disparar la misma
     * marca (un reintento, el desbloqueo de una diferida, el botón manual). Un
     * "borrar todo" dejaría ciega a esa guarda — sería un botón para marcar dos
     * veces el mismo día. El borde lo calcula
     * [cl.automarca.buk.scheduler.PoliticaHistorial], puro y probado aparte.
     *
     * [alTerminar] recibe `false` si la escritura falló: el usuario tocó un botón y
     * merece saber si no pasó nada, en vez de mirar una lista que no cambió.
     */
    fun limpiarHistorialAnterior(alTerminar: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val ok = runCatching {
                AppDatabase.obtener(getApplication()).marcas()
                    .borrarAnterioresA(PoliticaHistorial.inicioDeHoyMillis(RelojSistema))
            }.isSuccess
            alTerminar(ok)
        }
    }

    fun ejecutarAhora(tipo: MarkType) {
        viewModelScope.launch {
            EjecucionCoordinator.obtener(getApplication()).disparar(tipo, esReintento = true)
        }
    }
}
