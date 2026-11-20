package cl.automarca.buk.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings as AndroidSettings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import cl.automarca.buk.R
import cl.automarca.buk.data.MarkLogEntry
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Resultado
import cl.automarca.buk.ui.theme.AzulBuk
import cl.automarca.buk.ui.theme.Blanco
import cl.automarca.buk.ui.theme.BukTheme
import cl.automarca.buk.domain.ZONA
import cl.automarca.buk.scheduler.MarkScheduler
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

/**
 * Validado en la Tarea 9 en hardware real: los atajos de adb para conceder estos
 * permisos (`settings put secure enabled_accessibility_services`, el fallback de
 * `appops ... ACCESS_RESTRICTED_SETTINGS`) fallan con `SecurityException` en el
 * build release-keys del equipo objetivo. Este checklist es por lo tanto el único
 * camino de configuración: tiene que detectar cada permiso con precisión y llevar
 * al usuario a la pantalla de Ajustes correcta, no solo nombrarlo.
 */
@Composable
fun MainScreen(vm: MainViewModel, onPedirNotificaciones: () -> Unit = {}) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val permisos by vm.permisos.collectAsStateWithLifecycle()
    val historial by vm.historial.collectAsStateWithLifecycle()
    val proxima by vm.proximaMarca.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var confirmarReal by remember { mutableStateOf(false) }
    var confirmarLimpieza by remember { mutableStateOf(false) }

    // El usuario concede los permisos en Ajustes y vuelve a la app: hay que
    // releer el estado real al reanudar, no solo cuando toca "Revisar de nuevo".
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) vm.refrescarPermisos()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = { BarraSuperior() },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(innerPadding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                TarjetaPermisos(permisos, onRevisar = vm::refrescarPermisos, onPedirNotificaciones = onPedirNotificaciones)
            }

            item {
                Card(Modifier.padding(4.dp), colors = coloresTarjeta()) {
                    Column(Modifier.padding(12.dp)) {
                        Fila("Automatización activa", settings.habilitado) {
                            vm.actualizar(settings.copy(habilitado = it))
                        }
                        // B5: todo lo que el usuario llega a saber de una marca llega por
                        // Notifier, que no hace nada —en silencio— si POST_NOTIFICATIONS
                        // está denegado; y sin accesibilidad o sin alarmas exactas la
                        // automatización no puede siquiera intentarlo. Se avisa en el
                        // switch mismo, sin bloquearlo: bloquearlo escondería el problema
                        // detrás de un control muerto.
                        if (settings.habilitado && !permisos.todosConcedidos) {
                            Text(
                                "Atención: faltan permisos (${permisos.faltantes.joinToString(", ")}). " +
                                    if (!permisos.notificaciones) {
                                        "Sin el permiso de notificaciones no recibirás ningún aviso, " +
                                            "ni siquiera cuando una marca falle."
                                    } else {
                                        "La automatización puede no ejecutarse."
                                    },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        // C2 (spec §5.8): un toque perdido en este switch es la única
                        // acción que convierte una app inofensiva en una que escribe
                        // registros reales de asistencia, que alimentan nómina. Se
                        // confirma SOLO en la transición ensayo -> real; volver a ensayo
                        // no pide nada, porque no tiene consecuencias.
                        Fila("Modo ensayo (No marca)", settings.modoEnsayo) { activado ->
                            if (activado) vm.actualizar(settings.copy(modoEnsayo = true))
                            else confirmarReal = true
                        }
                        if (confirmarReal) {
                            AlertDialog(
                                onDismissRequest = { confirmarReal = false },
                                title = { Text("¿Marcar de verdad?") },
                                text = {
                                    Text(
                                        "En modo real la app tocará el botón de Buk y la marca quedará " +
                                            "registrada de verdad: alimenta nómina y no se puede deshacer " +
                                            "desde acá. En modo ensayo se ejecuta todo el flujo salvo el " +
                                            "toque final.",
                                    )
                                },
                                confirmButton = {
                                    TextButton(onClick = {
                                        confirmarReal = false
                                        vm.actualizar(settings.copy(modoEnsayo = false))
                                    }) { Text("Sí, marcar de verdad") }
                                },
                                dismissButton = {
                                    TextButton(onClick = { confirmarReal = false }) {
                                        Text("Cancelar, seguir en ensayo")
                                    }
                                },
                            )
                        }

                        // C1 (spec §5.8): horas y días eran Text de solo lectura y no había
                        // UI alguna para los días, con todo clavado en los valores por
                        // defecto — mientras la descripción del servicio de accesibilidad
                        // promete "a los horarios que configures". Todo pasa por
                        // vm.actualizar, que rearma la cadena en cada cambio.
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                elegirHora(context, settings.horaEntrada) {
                                    vm.actualizar(settings.copy(horaEntrada = it))
                                }
                            }) { Text("Entrada: ${hhmm(settings.horaEntrada)}") }
                            Button(onClick = {
                                elegirHora(context, settings.horaSalida) {
                                    vm.actualizar(settings.copy(horaSalida = it))
                                }
                            }) { Text("Salida: ${hhmm(settings.horaSalida)}") }
                        }

                        Text("Días activos", style = MaterialTheme.typography.bodyMedium)
                        SelectorDias(settings.diasActivos) { dias ->
                            vm.actualizar(settings.copy(diasActivos = dias))
                        }
                        if (settings.diasActivos.isEmpty()) {
                            Text(
                                "Sin días activos no se programará ninguna marca.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        val siguiente = proxima
                        Text(
                            if (siguiente == null) "Sin marcas programadas"
                            else "Próxima: ${siguiente.tipo.textoVisible} el " +
                                "${siguiente.programadaPara.toLocalDate()} a las " +
                                "${siguiente.programadaPara.toLocalTime()}",
                        )

                        // B3: la pausa se muestra solo mientras está realmente vigente.
                        // MarkScheduler y GuardaEjecucion ya dejan de honrar una fecha
                        // pasada, pero el valor rancio seguía en disco y la pantalla seguía
                        // diciendo "Pausado hasta el … inclusive" días después de que las
                        // marcas se habían reanudado solas. El ViewModel lo limpia al
                        // arrancar; esto cubre el caso de la pantalla abierta cruzando la
                        // medianoche.
                        val pausa = settings.pausadoHasta?.takeIf { !it.isBefore(LocalDate.now(ZONA)) }
                        if (pausa != null) Text("Pausado hasta el $pausa inclusive")
                        // C3 (spec §13): antes solo existía "Pausar hoy", así que unas
                        // vacaciones o un fin de semana largo no se podían expresar aunque
                        // pausadoHasta aceptara cualquier fecha. El horizonte de búsqueda de
                        // MarkScheduler se extiende con la pausa (ver MarkScheduler.horizonte),
                        // así que una pausa larga ya no deja la cadena sin próxima marca.
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (pausa == null) {
                                Button(onClick = { vm.pausarHasta(LocalDate.now(ZONA)) }) {
                                    Text("Pausar hoy")
                                }
                            }
                            Button(onClick = {
                                elegirFecha(context, pausa ?: LocalDate.now(ZONA)) { vm.pausarHasta(it) }
                            }) { Text(if (pausa == null) "Pausar hasta…" else "Cambiar fecha") }
                            if (pausa != null) {
                                Button(onClick = { vm.pausarHasta(null) }) { Text("Reanudar") }
                            }
                        }
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Naranjo (secondary) y no teal: en el diseño el naranjo es el color
                    // de la acción destacada —el botón flotante del carrito— y estas dos
                    // son las únicas acciones de la pantalla que disparan una marca.
                    Button(onClick = { vm.ejecutarAhora(MarkType.ENTRADA) }, colors = coloresAccion()) {
                        Text("Entrada ahora")
                    }
                    Button(onClick = { vm.ejecutarAhora(MarkType.SALIDA) }, colors = coloresAccion()) {
                        Text("Salida ahora")
                    }
                }
            }

            item {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Historial", style = MaterialTheme.typography.titleMedium)
                    // "anterior" en la etiqueta misma, no solo en el diálogo: el botón
                    // tiene que ser incapaz de sorprender. Lo que NO borra —las filas de
                    // hoy— es lo que GuardaEjecucion.yaMarcadoHoy lee para impedir una
                    // segunda marca el mismo día; ver MainViewModel.limpiarHistorialAnterior.
                    if (historial.isNotEmpty()) {
                        TextButton(onClick = { confirmarLimpieza = true }) {
                            Text("Limpiar historial anterior")
                        }
                    }
                }
                // Dentro del MISMO item que el botón que lo abre, igual que el diálogo de
                // "marcar de verdad": un item de LazyColumn solo existe mientras está
                // compuesto, así que un diálogo en un item aparte podría desmontarse si su
                // item saliera de la ventana de composición. Atado al botón no puede pasar.
                if (confirmarLimpieza) {
                    AlertDialog(
                        onDismissRequest = { confirmarLimpieza = false },
                        title = { Text("¿Borrar el historial anterior?") },
                        text = {
                            Text(
                                "Se borrarán las marcas de días anteriores. Las de hoy se " +
                                    "conservan a propósito: la app las lee para no marcar dos " +
                                    "veces el mismo día. Esto no se puede deshacer.",
                            )
                        },
                        confirmButton = {
                            TextButton(onClick = {
                                confirmarLimpieza = false
                                vm.limpiarHistorialAnterior { ok ->
                                    if (!ok) {
                                        Toast.makeText(
                                            context,
                                            "No se pudo borrar el historial anterior.",
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    }
                                }
                            }) { Text("Sí, borrar lo anterior") }
                        },
                        dismissButton = {
                            TextButton(onClick = { confirmarLimpieza = false }) { Text("Cancelar") }
                        },
                    )
                }
            }

            items(historial) { entrada ->
                FilaHistorial(entrada)
                HorizontalDivider()
            }
        }
    }
}

/**
 * Barra superior con la marca "·buk·" centrada sobre el azul del logo.
 *
 * El recurso es `logo_buk`, un vector: los cinco contornos de glifo (los dos
 * puntos, la b, la u y la k) rescatados de `code_generated_image.xml` y
 * repintados a blanco. Al ser vector no hay densidades que mantener ni pérdida
 * al escalar, que importa acá porque la marca tiene trazos finos y los puntos de
 * los costados son chicos.
 *
 * Por qué no el ícono de la app: ese logo es un cuadrado denso de tres líneas
 * ("·buk·" + "Asistencia" + "Auto"), pensado para un lanzador. A la altura que
 * cabe en una barra (64 dp) el texto quedaba ilegible. La marca sola se lee
 * perfecto a 28 dp.
 *
 * `CenterAlignedTopAppBar` y no `TopAppBar`: la variante normal alinea a la
 * izquierda.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BarraSuperior() {
    CenterAlignedTopAppBar(
        title = {
            Image(
                painter = painterResource(R.drawable.code_generated_image),
                // El nombre de la app, no "logo": un lector de pantalla tiene que
                // decir dónde está parado el usuario, no describir el dibujo.
                contentDescription = stringResource(R.string.app_name),
                modifier = Modifier.height(68.dp),
            )
        },
        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
            // El azul de la marca, no un rol del ColorScheme: esta franja es
            // identidad, y el teal del diseño sigue mandando en el resto.
            containerColor = AzulBuk,
            titleContentColor = Blanco,
        ),
    )
}

/**
 * Un ítem por permiso faltante, cada uno con el botón que abre la pantalla de
 * Ajustes correcta — no basta con nombrarlos, porque no hay atajo de adb que
 * los conceda en el equipo objetivo (ver nota en [MainScreen]).
 */
@Composable
private fun TarjetaPermisos(
    permisos: EstadoPermisos,
    onRevisar: () -> Unit,
    onPedirNotificaciones: () -> Unit,
) {
    val context = LocalContext.current
    Card(Modifier.padding(4.dp), colors = coloresTarjeta()) {
        Column(Modifier.padding(12.dp)) {
            Text("Permisos", style = MaterialTheme.typography.titleMedium)
            if (permisos.todosConcedidos) {
                Text("Todo listo.")
            } else {
                Text("Hay que concederlos a mano en Ajustes:")

                if (!permisos.accesibilidad) {
                    FilaPermisoFaltante("Servicio de accesibilidad") {
                        abrirAjustesPermiso(context, Intent(AndroidSettings.ACTION_ACCESSIBILITY_SETTINGS))
                    }
                }
                if (!permisos.alarmaExacta) {
                    FilaPermisoFaltante("Alarmas exactas") {
                        abrirAjustesPermiso(context, intentAlarmasExactas(context))
                    }
                }
                if (!permisos.notificaciones) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("Notificaciones", Modifier.weight(1f))
                        // "Pedir" solo tiene sentido donde POST_NOTIFICATIONS es un
                        // permiso de runtime (API 33+). Bajo esa versión el diálogo no
                        // existe y el botón no haría nada: queda solo "Ajustes", que sí
                        // lleva al único lugar donde se pueden reactivar.
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            Button(onClick = onPedirNotificaciones) { Text("Pedir") }
                        }
                        Button(
                            onClick = {
                                abrirAjustesPermiso(
                                    context,
                                    Intent(AndroidSettings.ACTION_APP_NOTIFICATION_SETTINGS)
                                        .putExtra(AndroidSettings.EXTRA_APP_PACKAGE, context.packageName),
                                )
                            },
                            modifier = Modifier.padding(start = 4.dp),
                        ) { Text("Ajustes") }
                    }
                }
                if (!permisos.overlay) {
                    FilaPermisoFaltante("Mostrar sobre otras apps") {
                        abrirAjustesPermiso(
                            context,
                            Intent(
                                AndroidSettings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                Uri.parse("package:${context.packageName}"),
                            ),
                        )
                    }
                }
                if (!permisos.bateriaSinOptimizar) {
                    FilaPermisoFaltante("Batería sin optimizar") {
                        abrirAjustesPermiso(
                            context,
                            Intent(
                                AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${context.packageName}"),
                            ),
                        )
                    }
                }
            }
            Button(onClick = onRevisar, modifier = Modifier.padding(top = 8.dp)) { Text("Revisar de nuevo") }
        }
    }
}

/**
 * Algunas de estas pantallas de Ajustes son del AOSP; en un ROM de fabricante
 * (el equipo objetivo es un OnePlus/ColorOS) pueden no existir o tener otro
 * nombre de actividad. Sin esta guarda, un `startActivity` sin resolver tira
 * `ActivityNotFoundException` y se cae la única pantalla de configuración que
 * funciona en este equipo (ver nota en [MainScreen]).
 *
 * Se captura `Exception`, no solo `ActivityNotFoundException` (A5 de la revisión
 * final): en builds de fabricante bloqueados, `ACTION_MANAGE_OVERLAY_PERMISSION` y
 * las pantallas de alarma exacta pueden existir y aun así lanzar
 * `SecurityException` porque el sistema se niega a abrirlas desde acá. Es la misma
 * caída de la ronda anterior con otro nombre, y el costo de atraparla de más es un
 * Toast; el de atraparla de menos es perder el único camino de setup del equipo.
 */
/**
 * `ACTION_REQUEST_SCHEDULE_EXACT_ALARM` es de API 31. La rama de abajo es
 * inalcanzable en la práctica —en API 29-30 `EstadoPermisos.alarmaExacta` siempre es
 * `true`, así que esta fila no se renderiza— pero existe para que la constante no se
 * referencie jamás en un dispositivo que no la tiene: la invariante queda acá, al
 * lado del uso, y no dependiendo de que nadie cambie `Permisos.kt`. En API 29-30 cae a
 * la pantalla de detalles de la app, que existe en todas las versiones.
 */
private fun intentAlarmasExactas(context: Context): Intent =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Intent(
            AndroidSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
            Uri.parse("package:${context.packageName}"),
        )
    } else {
        Intent(
            AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}"),
        )
    }

private fun abrirAjustesPermiso(context: Context, intent: Intent) {
    try {
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(
            context,
            "No se pudo abrir esta pantalla de Ajustes en este equipo. Concede el permiso manualmente desde Ajustes.",
            Toast.LENGTH_LONG,
        ).show()
    }
}

@Composable
private fun FilaPermisoFaltante(etiqueta: String, onAbrirAjustes: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(etiqueta, Modifier.weight(1f))
        Button(onClick = onAbrirAjustes) { Text("Abrir ajustes") }
    }
}

@Composable
private fun Fila(etiqueta: String, valor: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(etiqueta, Modifier.padding(end = 8.dp))
        Switch(checked = valor, onCheckedChange = onChange)
    }
}

@Composable
private fun FilaHistorial(e: MarkLogEntry) {
    val cuando = DateTimeFormatter.ofPattern("dd/MM HH:mm")
        .withZone(cl.automarca.buk.domain.ZONA)
        .format(Instant.ofEpochMilli(e.epochMillis))
    Column(Modifier.padding(vertical = 4.dp)) {
        // B1: etiqueta en español derivada de la fila, no `${e.resultado}` crudo —
        // ver etiquetaHistorial(). El detalle queda igual de visible que la cabecera,
        // porque es lo que de verdad dice qué pasó.
        Text("$cuando · ${e.tipo.textoVisible} · ${etiquetaHistorial(e)}")
        Text(e.detalle, style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * Selector de días activos (C1, spec §5.8). Siete chips, uno por día de la semana,
 * en el orden de [DayOfWeek] (lunes primero). Cambiar cualquiera pasa por
 * `vm.actualizar`, que persiste y rearma la cadena.
 */
@Composable
private fun SelectorDias(seleccionados: Set<DayOfWeek>, onCambio: (Set<DayOfWeek>) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        DayOfWeek.values().forEach { dia ->
            val activo = dia in seleccionados
            FilterChip(
                selected = activo,
                onClick = {
                    onCambio(if (activo) seleccionados - dia else seleccionados + dia)
                },
                label = { Text(ETIQUETAS_DIA[dia.value - 1]) },
            )
        }
    }
}

/** L M X J V S D — iniciales en español, lunes primero (igual que [DayOfWeek]). */
private val ETIQUETAS_DIA = listOf("L", "M", "X", "J", "V", "S", "D")

private fun hhmm(hora: LocalTime): String = hora.format(DateTimeFormatter.ofPattern("HH:mm"))

/**
 * Siempre 24 h, pase lo que pase con el ajuste del sistema. Es el quinto argumento
 * de [TimePickerDialog] —posicional, porque es un constructor de Java y Kotlin no
 * admite argumentos con nombre ahí— así que vive como constante con nombre para
 * que se lea desde la llamada y se pueda encontrar con un grep.
 *
 * No es cosmético: con el selector en AM/PM, dos personas distintas leyeron mal la
 * misma pantalla la misma noche (2026-11-18) y dejaron una marca doce horas
 * corrida. El resto de la UI —el botón mismo, "Próxima:", el historial— ya muestra
 * `08:00` / `18:00`, así que el selector era la única superficie que hablaba otro
 * idioma, y justo la que escribe el valor.
 */
private const val SELECTOR_24H = true

/**
 * Diálogos del sistema, no los de Material 3: son los que el usuario ya conoce en
 * este equipo y no agregan superficie de API experimental. Guardados igual que
 * [abrirAjustesPermiso] — un ROM de fabricante puede negarse a abrirlos y esta es
 * la única pantalla de configuración que existe.
 *
 * Único punto donde se abre un selector de hora en toda la pantalla (lo usan tanto
 * Entrada como Salida): [SELECTOR_24H] aplica a los dos por construcción.
 */
private fun elegirHora(context: Context, actual: LocalTime, onElegida: (LocalTime) -> Unit) {
    try {
        TimePickerDialog(
            context,
            { _, hora, minuto -> onElegida(LocalTime.of(hora, minuto)) },
            actual.hour,
            actual.minute,
            SELECTOR_24H,
        ).show()
    } catch (_: Exception) {
        Toast.makeText(context, "No se pudo abrir el selector de hora.", Toast.LENGTH_LONG).show()
    }
}

/**
 * Selector de fecha para la pausa (C3). No deja elegir una fecha ya pasada ni una
 * que [MarkScheduler.horizonte] no pueda alcanzar: más allá de
 * [MarkScheduler.MAX_DIAS_PAUSA] días, `proximaMarca` devuelve null,
 * `programarSiguiente` cancela todo sin armar nada, y la cadena de alarmas muere
 * (ruling R13 de la revisión final).
 */
private fun elegirFecha(context: Context, actual: LocalDate, onElegida: (LocalDate) -> Unit) {
    try {
        val hoy = LocalDate.now(ZONA)
        DatePickerDialog(
            context,
            { _, anio, mesCero, dia -> onElegida(LocalDate.of(anio, mesCero + 1, dia)) },
            actual.year,
            actual.monthValue - 1,
            actual.dayOfMonth,
        ).apply {
            datePicker.minDate = hoy.atStartOfDay(ZONA).toInstant().toEpochMilli()
            datePicker.maxDate = hoy.plusDays(MarkScheduler.MAX_DIAS_PAUSA)
                .atStartOfDay(ZONA).toInstant().toEpochMilli()
        }.show()
    } catch (_: Exception) {
        Toast.makeText(context, "No se pudo abrir el selector de fecha.", Toast.LENGTH_LONG).show()
    }
}

/**
 * Botón de acción destacada: naranjo sobre blanco. En el diseño este color está
 * reservado para una sola cosa por pantalla, así que acá lo usan únicamente
 * "Entrada ahora" y "Salida ahora"; el resto de los botones se queda con el teal
 * de `primary`, que es la identidad.
 */
@Composable
private fun coloresAccion() = ButtonDefaults.buttonColors(
    containerColor = MaterialTheme.colorScheme.secondary,
    contentColor = MaterialTheme.colorScheme.onSecondary,
)

/**
 * Tarjeta blanca sobre el fondo gris claro. El `Card` por defecto de Material 3 usa
 * `surfaceContainerLow`, que sobre este fondo queda casi del mismo tono y borra la
 * separación entre tarjeta y pantalla — justo el contraste que el diseño sí tiene.
 */
@Composable
private fun coloresTarjeta() = CardDefaults.cardColors(
    containerColor = MaterialTheme.colorScheme.surface,
    contentColor = MaterialTheme.colorScheme.onSurface,
)

// ---------------------------------------------------------------------------
// Previews
//
// MainScreen recibe el MainViewModel, que abre Room y lee SharedPreferences: no
// se puede instanciar en el panel de Android Studio. Por eso los previews son de
// los composables sin estado de este archivo, alimentados con datos de muestra.
// Todos envuelven en BukTheme, que es el punto: sirven para ver el sistema visual
// sin compilar, instalar y navegar hasta la pantalla.
// ---------------------------------------------------------------------------

private val PERMISOS_FALTANTES = EstadoPermisos(
    accesibilidad = false,
    alarmaExacta = true,
    notificaciones = true,
    overlay = false,
    bateriaSinOptimizar = false,
)

@Preview(name = "Permisos faltantes", showBackground = true, backgroundColor = 0xFFF6F6F6)
@Composable
private fun PreviewTarjetaPermisosFaltantes() {
    BukTheme {
        TarjetaPermisos(PERMISOS_FALTANTES, onRevisar = {}, onPedirNotificaciones = {})
    }
}

@Preview(name = "Permisos completos", showBackground = true, backgroundColor = 0xFFF6F6F6)
@Composable
private fun PreviewTarjetaPermisosOk() {
    BukTheme {
        TarjetaPermisos(
            EstadoPermisos(
                accesibilidad = true,
                alarmaExacta = true,
                notificaciones = true,
                overlay = true,
                bateriaSinOptimizar = true,
            ),
            onRevisar = {},
            onPedirNotificaciones = {},
        )
    }
}

/**
 * Los cuatro desenlaces que el historial sabe mostrar, juntos. Es el preview que
 * más sirve: `etiquetaHistorial` deriva el texto de la fila y el enum crudo
 * miente (una abstención y una diferida también son `FALLO`), así que ver las
 * cuatro en fila es la forma rápida de comprobar que cada una dice lo suyo.
 */
@Preview(name = "Historial: los cuatro casos", showBackground = true)
@Composable
private fun PreviewFilasHistorial() {
    val base = 1_763_560_000_000L
    BukTheme {
        Column(Modifier.padding(12.dp)) {
            FilaHistorial(
                MarkLogEntry(
                    epochMillis = base, tipo = MarkType.ENTRADA, modoEnsayo = false,
                    resultado = Resultado.EXITO, detalle = "Marca confirmada (vía: botón cambió a Salida)",
                    duracionMs = 8_420,
                ),
            )
            FilaHistorial(
                MarkLogEntry(
                    epochMillis = base, tipo = MarkType.SALIDA, modoEnsayo = true,
                    resultado = Resultado.EXITO, detalle = "Ensayo: botón detectado en (540, 1003), sin tocar",
                    duracionMs = 6_110,
                ),
            )
            FilaHistorial(
                MarkLogEntry(
                    epochMillis = base, tipo = MarkType.ENTRADA, modoEnsayo = false,
                    resultado = Resultado.INDETERMINADO,
                    detalle = "Se tocó el botón pero no se pudo confirmar. Verifica manualmente en Buk.",
                    duracionMs = 19_300,
                ),
            )
            FilaHistorial(
                MarkLogEntry(
                    epochMillis = base, tipo = MarkType.SALIDA, modoEnsayo = false,
                    resultado = Resultado.FALLO, detalle = "PANTALLA_NO_CARGA tras 15 s",
                    duracionMs = 15_880,
                ),
            )
        }
    }
}

@Preview(name = "Selector de días", showBackground = true)
@Composable
private fun PreviewSelectorDias() {
    BukTheme {
        Column(Modifier.padding(12.dp)) {
            SelectorDias(
                seleccionados = setOf(
                    DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                    DayOfWeek.THURSDAY, DayOfWeek.FRIDAY,
                ),
                onCambio = {},
            )
        }
    }
}

/**
 * Los dos botones de acción en el naranjo del diseño, al lado de uno normal en
 * teal. Existe para ver la jerarquía de un vistazo: si el naranjo deja de
 * destacar sobre el teal, el sistema de color se rompió.
 */
@Preview(name = "Botones: acción vs normal", showBackground = true)
@Composable
private fun PreviewBotones() {
    BukTheme {
        Column(Modifier.padding(12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {}, colors = coloresAccion()) { Text("Entrada ahora") }
                Button(onClick = {}, colors = coloresAccion()) { Text("Salida ahora") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {}) { Text("Pausar hoy") }
                Button(onClick = {}) { Text("Pausar hasta...") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = {}) { Text("Cancelar") }
                Button(onClick = {}, enabled = false) { Text("Deshabilitado") }
            }
        }
    }
}

@Preview(name = "Barra superior", showBackground = true, backgroundColor = 0xFF27409C)
@Composable
private fun PreviewBarraSuperior() {
    BukTheme { BarraSuperior() }
}
