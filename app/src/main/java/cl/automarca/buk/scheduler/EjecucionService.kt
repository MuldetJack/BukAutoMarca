package cl.automarca.buk.scheduler

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import cl.automarca.buk.automation.BukAccessibilityService
import cl.automarca.buk.data.AppDatabase
import cl.automarca.buk.data.MarkLogEntry
import cl.automarca.buk.data.SettingsRepositoryPrefs
import cl.automarca.buk.domain.Causa
import cl.automarca.buk.domain.Estado
import cl.automarca.buk.domain.MarkOutcome
import cl.automarca.buk.domain.MarkRequest
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.RelojSistema
import cl.automarca.buk.domain.Resultado
import cl.automarca.buk.domain.Settings
import cl.automarca.buk.notify.Notifier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Servicio en primer plano que hace el trabajo real de marcar (R12, Tarea 10).
 *
 * `AlarmReceiver` no puede ejecutar la automatización directamente: su proceso
 * puede congelarse o morir apenas retorna `onReceive()`, y esto dura 30 s o más
 * (AWAIT_SCREEN 15 s + LOCATE hasta 10 s, con un respaldo por texto que puede
 * sumar otros 10 s + espera de verificación 3 s). Este servicio existe para
 * eso: una vez que `startForeground()` corre, el proceso queda protegido
 * durante toda la ejecución.
 *
 * Tipo `shortService` (Android 14+, API 34): la tarea completa está muy por
 * debajo del límite de ~3 minutos de ese tipo, y — a diferencia de `dataSync`,
 * `mediaPlayback` o `specialUse` — no exige declarar un permiso adicional por
 * tipo ni justificar el caso de uso: está pensado exactamente para trabajo
 * corto que no encaja en ninguna categoría con nombre. El arranque en segundo
 * plano desde `AlarmReceiver` está permitido porque lo dispara una alarma
 * exacta (`setExactAndAllowWhileIdle`), una de las exenciones documentadas a la
 * restricción de inicio de FGS en segundo plano; el disparo manual desde la UI
 * (Tarea 11) ya corre con la app en primer plano, así que tampoco choca con esa
 * restricción.
 *
 * **Concurrencia (Critical 3 de la revisión, ronda 1):** dos
 * `startForegroundService` casi simultáneos producen dos llamadas a
 * `onStartCommand`, cada una con su propia corrutina. [mutex] serializa el
 * cuerpo real de cada ejecución. [ejecucionesActivas] cuenta cuántas corrutinas
 * siguen vivas (corriendo o esperando el mutex); el incremento (en
 * `onStartCommand`, hilo principal) y el decremento-más-chequeo (al terminar
 * cada corrutina) comparten el mismo `synchronized(lockEjecuciones)` para que
 * "decidir que no queda nadie" y "parar" sean una sola sección crítica.
 *
 * **`stopSelf(ultimoStartId)`, no `stopSelf()` (ronda 2):** la ronda 1 usaba
 * `stopSelf()` sin argumento, que para el servicio incondicionalmente aunque
 * un `onStartCommand` nuevo hubiera llegado en el hueco entre el chequeo del
 * contador y la llamada real — la revisión señaló que eso seguía siendo,
 * acotada, la misma falla de Critical 3. [ultimoStartId] (también bajo
 * [lockEjecuciones]) guarda el `startId` más reciente visto; al llegar a cero se
 * llama `stopSelf(ultimoStartId)`, así que si un `onStartCommand` más nuevo ya
 * corrió, Android mismo rechaza la parada (es la semántica documentada de
 * `stopSelf(int)`).
 */
class EjecucionService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val settings by lazy { SettingsRepositoryPrefs(this) }
    private val gestorDiferidas by lazy { GestorDiferidas(this) }
    private val notifier by lazy { Notifier(this) }
    private val mutex = Mutex()
    private val lockEjecuciones = Any()
    private var ejecucionesActivas = 0
    private var ultimoStartId = 0

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        crearCanalServicio()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val tipo = intent?.getStringExtra(EXTRA_TIPO)
            ?.let { runCatching { MarkType.valueOf(it) }.getOrNull() }
        val esReintento = intent?.getBooleanExtra(EXTRA_ES_REINTENTO, false) ?: false

        try {
            // Debe correr apenas arranca el servicio: es lo que lo protege mientras dure.
            startForeground(NOTIF_ID_SERVICIO, notificacionServicio())
        } catch (_: Exception) {
            // Critical 2 de la revisión (ronda 2): ESTE es el sitio real donde puede
            // lanzar ForegroundServiceStartNotAllowedException — no
            // Context.startForegroundService() (eso ya retornó, en EjecucionCoordinator).
            // Si no se captura acá, el radio de daño es total: nada se registra, nada se
            // notifica, y la cadena de alarmas se corta. Se recupera lo que se pueda.
            if (tipo != null) manejarFalloDeArranque(tipo)
            detenerSiNoQuedaNada(startId)
            return START_NOT_STICKY
        }

        if (tipo == null) {
            detenerSiNoQuedaNada(startId)
            return START_NOT_STICKY
        }

        synchronized(lockEjecuciones) {
            ejecucionesActivas++
            ultimoStartId = startId
        }
        scope.launch(manejadorDe(tipo)) {
            try {
                mutex.withLock { ejecutarYRegistrar(tipo, esReintento) }
            } finally {
                synchronized(lockEjecuciones) {
                    ejecucionesActivas--
                    if (ejecucionesActivas == 0) stopSelf(ultimoStartId)
                }
            }
        }
        return START_NOT_STICKY
    }

    /**
     * Para el servicio SOLO si no queda ninguna ejecución activa. Critical 3, nueva
     * instancia (ronda 3 de la revisión): los dos caminos tempranos de arriba (el FGS
     * no pudo arrancar; el intent no traía un `tipo` válido) nunca llegan a
     * incrementar [ejecucionesActivas] para su propio `startId` — así que un
     * `stopSelf(startId)` incondicional ahí podía parar el servicio mientras OTRA
     * ejecución, de un `startId` anterior, seguía corriendo de verdad (mid-tap). Se
     * actualiza [ultimoStartId] siempre (es, cronológicamente, el más reciente que
     * Android entregó), pero solo se llama a `stopSelf` si el contador está en cero —
     * si no, la ejecución que sigue viva se encargará de parar cuando termine, con el
     * `ultimoStartId` ya actualizado acá.
     */
    private fun detenerSiNoQuedaNada(startId: Int) {
        synchronized(lockEjecuciones) {
            ultimoStartId = startId
            if (ejecucionesActivas == 0) stopSelf(ultimoStartId)
        }
    }

    /**
     * Red de seguridad de último nivel (A2 de la revisión final). El `catch` dentro
     * de [ejecutarYRegistrar] cubre el cuerpo de la ejecución; esto cubre lo que
     * queda fuera de él — un throw en el propio `catch`, en el `finally` que
     * reprograma, o en el `programarReintento` posterior. Sin un handler,
     * `scope.launch` entrega esas excepciones al handler por defecto del hilo, que
     * mata el proceso: nada registrado, nada notificado. No puede reparar nada, pero
     * sí impedir que el fallo sea silencioso.
     */
    private fun manejadorDe(tipo: MarkType) = CoroutineExceptionHandler { _, _ ->
        runCatching {
            notifier.notificarAbstencion(
                tipo,
                "Error inesperado al marcar; no se pudo confirmar el resultado. " +
                    "Verifica manualmente en Buk.",
            )
        }
    }

    /**
     * `startForeground()` falló: no hay protección de proceso en este punto (el
     * `goAsync()` de `AlarmReceiver` ya se cerró, y la promoción a primer plano —
     * la otra protección — es justo la que acaba de fallar). Por eso esto corre
     * síncrono en el hilo principal dentro de `onStartCommand`, no en una
     * corrutina en `Dispatchers.Default`: mientras `onStartCommand` sigue en
     * curso es, paradójicamente, la ventana más protegida que queda. No se
     * intenta la automatización — no hay servicio en primer plano para
     * sostenerla — pero sí se deja constancia, se avisa, y se reprograma la
     * siguiente marca.
     */
    private fun manejarFalloDeArranque(tipo: MarkType) = runBlocking {
        // Nullable a propósito (fix de la revisión, ronda 3): la ronda 2 caía a
        // Settings() cuando cargar() fallaba, pero Settings() por defecto tiene
        // habilitado=false — exactamente el valor que, pasado a programarSiguiente()
        // más abajo, cancelaría TODO lo vigente vía cancelarTodo() sin poder calcular
        // un reemplazo seguro. El fallback que rompe la cadena es peor que no tener
        // fallback: si no se pudo cargar la config, se omite la reprogramación en vez
        // de reprogramar con un valor que la desarma.
        val config = runCatching { settings.cargar() }.getOrNull()
        val mensaje = "No se pudo iniciar el servicio en primer plano; no se intentó marcar. " +
            "Verifica manualmente en Buk."
        runCatching {
            AppDatabase.obtener(applicationContext).marcas().insertar(
                MarkLogEntry(
                    epochMillis = System.currentTimeMillis(),
                    tipo = tipo,
                    modoEnsayo = config?.modoEnsayo ?: false,
                    resultado = Resultado.FALLO,
                    detalle = mensaje,
                    duracionMs = 0,
                ),
            )
        }
        runCatching { notifier.notificarAbstencion(tipo, mensaje) }
        config?.let {
            runCatching {
                MarkScheduler(RelojSistema, AlarmManagerGateway(applicationContext)).programarSiguiente(it)
            }
        }
        // Mismo motivo que en AlarmReceiver.recuperar: programarSiguiente barre el
        // espacio de expiración, y una marca diferida que pierde su alarma de cierre
        // es una marca que nadie va a anunciar.
        runCatching { gestorDiferidas.rearmarExpiraciones() }
    }

    /**
     * Presupuesto de `shortService` agotado: hay que detenerse ya mismo o el
     * sistema levanta `ForegroundServiceDidNotStopInTimeException`. El trabajo
     * real nunca se acerca a los ~3 minutos del tipo, pero esto es la red de
     * seguridad. Se sobrecargan AMBAS firmas (ronda 2 de la revisión): la de un
     * solo argumento es la que entrega Android 14 (API 34, donde se introdujo
     * `shortService`); la de dos es la de Android 15+ (API 35). `minSdk` es 33,
     * así que un dispositivo Android 14 real solo entrega la de un argumento —
     * dejar esa sin sobrecargar habría dejado el timeout sin manejar ahí mismo.
     */
    @Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
    override fun onTimeout(startId: Int) {
        stopSelf(startId)
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        stopSelf(startId)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    /**
     * Única puerta de entrada a la automatización real. Sin `return` en todo el
     * cuerpo a propósito (revisión de la Tarea 10, ronda 2: la ronda 1 tenía dos
     * `return` tempranos que se saltaban el `finally` de abajo, dejando la cadena
     * de alarmas cortada para siempre). [GuardaEjecucion.evaluar] decide; esta
     * función solo interpreta esa decisión, y el único `try`/`finally` envuelve
     * AMBAS ramas por igual.
     */
    private suspend fun ejecutarYRegistrar(tipo: MarkType, esReintento: Boolean) {
        // Nullable y cargada DENTRO del try (fix de la revisión, ronda 3): si
        // settings.cargar() viviera fuera del try (como en la ronda 2), un throw ahí
        // -- prácticamente inalcanzable hoy, pero es la misma familia de falla que ya
        // mordió dos veces -- se saltaría el finally de abajo y cortaría la cadena de
        // alarmas. Si queda en null, el finally se abstiene de llamar a
        // programarSiguiente en vez de llamarlo con un Settings() por defecto: ese
        // valor por defecto tiene habilitado=false, así que programarSiguiente
        // cancelaría TODO sin poder calcular un reemplazo seguro — sería peor que no
        // llamarlo (mismo razonamiento que en manejarFalloDeArranque).
        var config: Settings? = null
        var debeReintentar = false

        try {
            config = settings.cargar()
            val decision = GuardaEjecucion.evaluar(
                config,
                tipo,
                AppDatabase.obtener(applicationContext).marcas().ultimasAhora(),
                RelojSistema,
                pantallaBloqueada = pantallaBloqueada(),
                // Important 1 y su residual: una diferida sin un receptor de
                // ACTION_USER_PRESENT escuchando es una promesa que nadie puede
                // cumplir. Se pregunta por el REGISTRO del receptor, no por la
                // instancia del servicio: registrarDesbloqueo() se traga su propio
                // throw, así que `instancia != null` puede ser cierto con el receptor
                // sin registrar. Se lee acá, en el mismo instante en que se decide.
                recibeDesbloqueos = BukAccessibilityService.recibeDesbloqueos,
            )
            when (decision) {
                is GuardaEjecucion.ResultadoEvaluacion.Abstenerse -> {
                    registrarAbstencion(tipo, config.modoEnsayo, decision.resultado, decision.detalle)
                    notifier.notificarAbstencion(tipo, decision.detalle)
                }

                GuardaEjecucion.ResultadoEvaluacion.Diferir -> {
                    // GestorDiferidas.diferir hace el trabajo (conservar la ventana si
                    // ya había una esperando, persistirla, y decidir qué se puede
                    // prometer); acá solo queda interpretar su respuesta. Está allá y
                    // no acá para que la mitad "escribir" del contrato de disco tenga
                    // prueba: este archivo es código Android que ninguna prueba JVM
                    // ejecuta.
                    //
                    // Las dos ramas NO son el mismo aviso con otro texto. `SinEspera`
                    // significa que no se tocó nada Y que no hay espera: es un fallo
                    // liso, va por el canal de fallo, y el historial tiene que decir
                    // "No se pudo marcar" y no prometer una espera que no existe. Se
                    // registra `FALLO` en ambas (no INDETERMINADO: no se tocó nada, así
                    // que yaMarcadoHoy no debe contarlo y la ejecución al desbloquear
                    // no puede quedar bloqueada por su propia fila).
                    val aviso = gestorDiferidas.diferir(tipo)
                    registrarAbstencion(tipo, config.modoEnsayo, Resultado.FALLO, aviso.detalle)
                    when (aviso) {
                        is PoliticaDiferida.Aviso.EnEspera ->
                            notifier.notificarDiferida(tipo, aviso.detalle)

                        is PoliticaDiferida.Aviso.SinEspera ->
                            notifier.notificarFallo(tipo, aviso.detalle)
                    }
                }

                GuardaEjecucion.ResultadoEvaluacion.Proceder -> {
                    val inicio = System.currentTimeMillis()
                    val peticion = MarkRequest(tipo, RelojSistema.ahora())

                    val outcome = BukAccessibilityService.instancia
                        ?.ejecutar(peticion, config.modoEnsayo)
                        ?: MarkOutcome.Fallo(Estado.LAUNCH, Causa.SERVICIO_NO_ACTIVO)

                    registrar(tipo, config.modoEnsayo, outcome, System.currentTimeMillis() - inicio)
                    notifier.notificar(tipo, outcome)

                    debeReintentar = PoliticaReintento.debeReintentar(outcome, esReintento)
                }
            }
        } catch (t: Throwable) {
            // A2 de la revisión final: el cuarto estado, "lanzó". El try/finally de
            // abajo reprogramaba pero no capturaba nada, así que un throw de
            // BukAccessibilityService.ejecutar() (servicio revocado o muerto a mitad de
            // ejecución: rootInActiveWindow lanza) o del insert de Room se saltaba
            // registrar() y notificar() por completo — posiblemente DESPUÉS de que el
            // tap ya aterrizó. Una marca quizá real, invisible para el usuario y para
            // GuardaEjecucion.yaMarcadoHoy, sin reintento y con el proceso caído.
            //
            // INDETERMINADO y no FALLO: es literalmente el estado "se pudo haber
            // marcado y no se pudo confirmar". Además es la etiqueta que yaMarcadoHoy
            // cuenta, así que bloquea un duplicado el mismo día — el sesgo del
            // proyecto. Y PoliticaReintento nunca reintenta un INDETERMINADO, que es
            // exactamente lo que corresponde cuando el tap pudo haber ocurrido.
            val outcome = MarkOutcome.Indeterminado(
                "Error inesperado durante la marca (${t.javaClass.simpleName}); " +
                    "no se pudo confirmar si quedó registrada. Verifica manualmente en Buk.",
            )
            runCatching { registrar(tipo, config?.modoEnsayo ?: false, outcome, 0) }
            runCatching { notifier.notificar(tipo, outcome) }
            // La cancelación se registra igual (puede haber ocurrido justo después del
            // tap, que es el caso que más importa) pero se vuelve a lanzar: tragársela
            // rompería la concurrencia estructurada. El `finally` de abajo corre igual.
            if (t is CancellationException) throw t
        } finally {
            // Se reprograma siempre, haya pasado lo que haya pasado — abstención,
            // ejecución real, o un throw inesperado en cualquiera de las dos: sin esto,
            // la cadena de alarmas (cada ejecución arma la siguiente) se corta para
            // siempre, y el sistema deja de marcar hasta un reinicio o un cambio de
            // settings (que hoy no existe — Task 11 todavía no se implementa). Si
            // config quedó en null (settings.cargar() lanzó), no hay config válida con
            // la que reprogramar con seguridad: se omite la llamada en vez de arriesgar
            // un Settings() deshabilitado que cancelaría todo lo vigente.
            // runCatching, igual que el par idéntico de manejarFalloDeArranque
            // (residual de la revisión): programarSiguiente es cancelarTodo() PRIMERO
            // —que barre también el espacio de EXPIRACION— y recién después arma. Si
            // el armado lanza (AlarmManager puede, p. ej. con el permiso de alarma
            // exacta revocado entremedio), sin este runCatching se saltarían tanto el
            // rearme de expiraciones de abajo como el reintento del final: el mismo
            // modo de falla que una ronda anterior cerró, entrando por otra puerta.
            // Con el runCatching lo peor que queda es una alarma siguiente sin armar
            // —que el próximo arranque de la app, el próximo boot o el próximo cambio
            // de opciones repara— en vez de una ventana de espera sin cierre y un
            // reintento perdido.
            config?.let {
                runCatching {
                    MarkScheduler(RelojSistema, AlarmManagerGateway(applicationContext))
                        .programarSiguiente(it)
                }
            }
            // DENTRO del finally y justo después de programarSiguiente (Important 2
            // de la revisión): ese programarSiguiente llama a cancelarTodo(), que
            // barre también el espacio de expiración, así que las ventanas vigentes
            // quedan sin su alarma de cierre hasta que esto corra. En la ronda 1
            // esto vivía DESPUÉS del try/finally, y el `catch` de arriba relanza
            // CancellationException — así que un onTimeout()/onDestroy() →
            // scope.cancel() ejecutaba el finally (y su cancelarTodo) y nunca el
            // rearme: una ventana pendiente perdía su cierre en silencio. Estar en el
            // finally lo protege de eso y del `return` temprano; lo que NO lo protege
            // es que la línea de arriba lance, y por eso esa línea va envuelta.
            //
            // Se rearman todas las pendientes y no solo la que esta ejecución pudo
            // haber creado: la marca de entrada puede estar esperando cuando dispara
            // la de salida, y el cancelarTodo de esa salida le habría barrido su
            // alarma de cierre.
            runCatching { gestorDiferidas.rearmarExpiraciones() }
        }

        // El reintento se arma DESPUÉS del finally de arriba, no dentro de él: ese
        // finally llama a programarSiguiente(), que cancela TODO (incluido el espacio
        // de reintento — ver AlarmManagerGateway.cancelarTodo) antes de reprogramar.
        // Armarlo antes se auto-cancelaría en el mismo instante.
        if (debeReintentar) {
            AlarmManagerGateway(applicationContext)
                .programarReintento(tipo, PoliticaReintento.ESPERA_REINTENTO_MS)
        }
    }

    private suspend fun registrar(
        tipo: MarkType,
        ensayo: Boolean,
        outcome: MarkOutcome,
        duracionMs: Long,
    ) {
        // NonCancellable (revisión, ronda 2): si el timeout de shortService dispara
        // onTimeout()/stopSelf() justo después de que el tap ya aterrizó
        // (dispatchGesture completado) pero antes de que esto termine de escribir, un
        // scope.cancel() normal cortaría el insert a mitad de camino — una marca real
        // sin fila en el historial. Mejor esfuerzo: dejar que ESTA escritura puntual
        // termine aunque el resto de la corrutina ya esté cancelada.
        withContext(NonCancellable) {
            AppDatabase.obtener(applicationContext).marcas().insertar(
                MarkLogEntry(
                    epochMillis = System.currentTimeMillis(),
                    tipo = tipo,
                    modoEnsayo = ensayo,
                    resultado = outcome.resultado,
                    detalle = outcome.detalle,
                    duracionMs = duracionMs,
                ),
            )
        }
    }

    /**
     * Fila de "no se tocó nada": una abstención de [GuardaEjecucion] o una marca
     * diferida. Toma [resultado] y [detalle] sueltos y no el
     * [GuardaEjecucion.ResultadoEvaluacion.Abstenerse] completo porque la diferida
     * no es una abstención —se registra como `FALLO` para no contar en
     * [GuardaEjecucion.yaMarcadoHoy], que es justo lo contrario de lo que hace la
     * abstención por "ya marcado hoy"— pero comparte exactamente esta escritura.
     */
    private suspend fun registrarAbstencion(
        tipo: MarkType,
        ensayo: Boolean,
        resultado: Resultado,
        detalle: String,
    ) {
        withContext(NonCancellable) {
            AppDatabase.obtener(applicationContext).marcas().insertar(
                MarkLogEntry(
                    epochMillis = System.currentTimeMillis(),
                    tipo = tipo,
                    modoEnsayo = ensayo,
                    resultado = resultado,
                    detalle = detalle,
                    duracionMs = 0,
                ),
            )
        }
    }

    /**
     * ¿Está la pantalla bloqueada ahora mismo?
     *
     * Se consulta ANTES de tocar nada, no después de fallar: con el teléfono
     * bloqueado la automatización falló 3 de 3 veces en hardware (2026-11-18),
     * siempre gastando ~16 s en un `esperarPorId` que no podía terminar porque el
     * árbol de accesibilidad del WebView de Buk no se puebla tras el keyguard.
     *
     * Ante un fallo de la consulta devuelve `false` — es decir, intenta marcar.
     * Ese es el comportamiento anterior a esta función, con su fallo real y su
     * reintento de 2 minutos: si no se puede saber si la pantalla está bloqueada,
     * la respuesta correcta es no cambiar nada, no inventar una espera.
     */
    private fun pantallaBloqueada(): Boolean = runCatching {
        (getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager).isKeyguardLocked
    }.getOrDefault(false)

    private fun crearCanalServicio() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(
                CANAL_SERVICIO,
                "Marcando asistencia",
                NotificationManager.IMPORTANCE_MIN,
            ),
        )
    }

    private fun notificacionServicio(): Notification =
        NotificationCompat.Builder(this, CANAL_SERVICIO)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("Marcando asistencia…")
            .setContentText("Buk Auto Marca está marcando en la app de Buk.")
            .setOngoing(true)
            .build()

    companion object {
        const val EXTRA_TIPO = "tipo"
        const val EXTRA_ES_REINTENTO = "es_reintento"
        private const val NOTIF_ID_SERVICIO = 9001
        private const val CANAL_SERVICIO = "servicio_ejecucion"

        fun iniciar(context: Context, tipo: MarkType, esReintento: Boolean) {
            val intent = Intent(context, EjecucionService::class.java).apply {
                putExtra(EXTRA_TIPO, tipo.name)
                putExtra(EXTRA_ES_REINTENTO, esReintento)
            }
            ContextCompat.startForegroundService(context, intent)
        }
    }
}
