# Buk Auto Marca — Diseño

**Fecha:** 2026-11-18
**Estado:** aprobado para planificación
**Autor:** Tonny Huamantuma (con Claude)

---

## 1. Contexto y objetivo

Marcar entrada y salida en la app **Buk Asistencia Colaborador** requiere, cada día hábil,
abrir la app manualmente y presionar un botón. El objetivo es una app Android propia, en
Kotlin, que ejecute esa marca de forma programada en el teléfono, sin PC conectado y sin root.

La app de Buk es de un tercero: no tenemos su código ni podemos modificarla. La única vía de
automatización disponible es un `AccessibilityService` que opere sobre su interfaz.

### Nota operacional

Las marcas registradas alimentan nómina. Esta herramienta automatiza el acto de marcar, **no**
la presencia: la app de Buk reporta geolocalización (ver §3), de modo que una marca automática
sale con la ubicación real del teléfono en ese instante. Su uso previsto es evitar el olvido de
marcar estando efectivamente en jornada.

---

## 2. Alcance

**Dentro:**

- Marca automática de entrada y salida, en días configurables (por defecto lunes a viernes).
- Horarios configurables desde la propia app.
- Modo ensayo: ejecuta todo el flujo salvo el tap final.
- Disparo manual ("ejecutar ahora") para validación.
- Verificación post-tap y notificación de cada ejecución, exitosa o no.
- Historial local consultable.

**Fuera:** §13.

---

## 3. Restricciones del entorno (hallazgos verificados en hardware)

Verificado el 2026-11-18 sobre el dispositivo objetivo mediante `adb` + `uiautomator dump`.

**Dispositivo:** OnePlus CPH2409 (`OP535DL1`), Android 14.
**App objetivo:** `cl.buk.asistencia.personal` v1.12.0 (`versionCode` 11200), entrada por
`cl.buk.asistencia.personal/.MainActivity`, `targetSdk` 36.

Volcado del árbol de accesibilidad en la pantalla de marcaje:

```
[View]     id='wrapper'
  [TextView] id='pending-marks-container'   bounds=[0,0][0,0]
    [TextView] txt='Entrada'  id='entrada'  clickable=false  bounds=[216,822][864,1185]
    [TextView] txt='Salida'   id='salida'   clickable=false  bounds=[216,1227][864,1590]
  [View]     id='statusbar'
    [TextView] id='statusbar-logo-icon'
    [TextView] id='gps-icon'
    [TextView] id='wifi-icon'
```

Consecuencias de diseño, en orden de importancia:

1. **Buk es una app híbrida (WebView).** Los `resource-id` observados (`entrada`, `wrapper`,
   `pending-marks-container`) son `id` del DOM HTML, no recursos Android. Se distinguen de los
   nativos por la ausencia de prefijo de paquete: compárese con
   `cl.buk.asistencia.personal:id/action_bar_root`.
   → `findAccessibilityNodeInfosByViewId()` debe invocarse con el id **desnudo** (`"entrada"`),
   no con `"cl.buk.asistencia.personal:id/entrada"`. Este detalle no es obvio y es la causa
   más probable de un fallo silencioso en la implementación.

2. **Ningún nodo reporta `clickable=true`**, los botones incluidos. Son elementos HTML con
   listeners JS, sin semántica de botón expuesta a accesibilidad.
   → Se espera que `performAction(ACTION_CLICK)` **falle**. La vía operativa es
   `dispatchGesture()` sobre el centro de los `bounds` leídos en tiempo de ejecución.

3. **No hay pantalla de login al abrir.** La sesión persiste; la app arranca directamente en la
   pantalla de marcaje. El flujo es: lanzar → tap. No se requiere manejar credenciales.

4. **La app reporta GPS** (`gps-icon` en su barra de estado).

5. **`pending-marks-container` está colapsado** (`bounds=[0,0][0,0]`) cuando no hay marcas
   pendientes. Esto se usa como señal de verificación — ver §7.

### Restricciones de plataforma (Android 14 / OxygenOS)

- **Restricted settings:** Android 13+ impide conceder accesibilidad a apps instaladas fuera de
  Play Store sin destrabarlo explícitamente.
- **Background activity starts:** desde Android 10 una app en background no puede lanzar una
  Activity salvo exención. Se resuelve con `SYSTEM_ALERT_WINDOW`.
- **Alarmas exactas:** requieren permiso declarado desde Android 12.
- **OxygenOS** aplica gestión agresiva de batería y auto-inicio; requiere exclusión manual.

---

## 4. Arquitectura

Proyecto Android standalone en `mobile/automatic/buk-auto-marca`.

- `applicationId`: `cl.automarca.buk`
- `minSdk` 33, `targetSdk` 35, Kotlin + Jetpack Compose
- Sin relación con POS Health Tester (otro dominio, otro dispositivo, otro ciclo de vida)

```
cl.automarca.buk
├── scheduler/    MarkScheduler · AlarmReceiver · BootReceiver
├── automation/   BukAccessibilityService · MarkRunner · AppLauncher
│                 NodeFinder · Tapper · Verifier
├── data/         Settings (DataStore) · MarkLog (Room)
├── ui/           MainScreen (Compose) · PermissionChecklist
└── notify/       Notifier
```

Separación de responsabilidades: `scheduler/` no conoce accesibilidad; `automation/` no conoce
alarmas. El punto de encuentro es `MarkRequest`, un dato plano.

---

## 5. Componentes

### 5.1 `scheduler/MarkScheduler`

Calcula y programa la próxima marca. Al ejecutarse una, reprograma la siguiente.

```kotlin
enum class MarkType { ENTRADA, SALIDA }

data class MarkRequest(
    val tipo: MarkType,
    val programadaPara: ZonedDateTime,
)

fun interface Clock { fun ahora(): ZonedDateTime }

class MarkScheduler(
    private val clock: Clock,
    private val alarmManager: AlarmManager,
) {
    fun proximaMarca(settings: Settings): MarkRequest?
    fun programarSiguiente(settings: Settings)
    fun cancelarTodo()
}
```

`proximaMarca` es una función pura sobre `(ahora, settings)` — toda la lógica de calendario vive
aquí y es el núcleo testeable del sistema (§10).

Reglas: se consideran las horas de entrada y salida en cada día activo; se descarta cualquier
instante ya pasado; se saltan los días no activos y el rango de pausa manual. Zona horaria
`America/Santiago` mediante `ZonedDateTime` — **no** aritmética sobre epoch, porque Chile aplica
horario de verano y una marca a las 09:00 debe seguir siendo las 09:00 locales tras la transición.

Las alarmas usan `setExactAndAllowWhileIdle`. `BootReceiver` reprograma tras reinicio.

### 5.2 `automation/BukAccessibilityService`

El servicio de accesibilidad. Mantiene una referencia estática a su instancia viva para que
`AlarmReceiver` pueda solicitarle una ejecución; si la instancia es nula, el servicio no está
habilitado y la marca falla de inmediato con esa causa explícita.

```kotlin
class BukAccessibilityService : AccessibilityService() {
    companion object { @Volatile var instancia: BukAccessibilityService? = null }
    suspend fun ejecutar(req: MarkRequest, ensayo: Boolean): MarkOutcome
}
```

Configurado con `canPerformGestures="true"` y `android:accessibilityFlags` incluyendo
`flagRetrieveInteractiveWindows`.

### 5.3 `automation/NodeFinder`

```kotlin
class NodeFinder(private val service: AccessibilityService) {
    suspend fun porId(viewId: String, timeout: Duration): AccessibilityNodeInfo?
    suspend fun porTexto(texto: String, timeout: Duration): AccessibilityNodeInfo?
}
```

Sondea el árbol activo hasta encontrar el nodo o agotar el timeout. Búsqueda primaria por id
desnudo (§3.1); fallback por texto visible (`"Entrada"` / `"Salida"`) si Buk renombra sus ids.

### 5.4 `automation/Tapper`

```kotlin
sealed interface TapResult {
    data object ClickNativo : TapResult
    data class GestoDespachado(val x: Int, val y: Int) : TapResult
    data class Fallo(val razon: String) : TapResult
}

class Tapper(private val service: AccessibilityService) {
    suspend fun tocar(nodo: AccessibilityNodeInfo): TapResult
}
```

Intenta `ACTION_CLICK`; si retorna `false`, lee `getBoundsInScreen()` y despacha un
`GestureDescription` de tap sobre el centro. Los bounds se leen en el momento del tap, nunca se
hardcodean: eso mantiene la automatización válida ante cambios de resolución o layout.

### 5.5 `automation/AppLauncher`

Lanza `cl.buk.asistencia.personal/.MainActivity` con `FLAG_ACTIVITY_NEW_TASK`. Depende de
`SYSTEM_ALERT_WINDOW` para no ser bloqueado en background (§3).

### 5.6 `data/Settings` (DataStore)

```kotlin
data class Settings(
    val habilitado: Boolean = false,
    val modoEnsayo: Boolean = true,
    val horaEntrada: LocalTime = LocalTime.of(9, 0),
    val horaSalida: LocalTime = LocalTime.of(18, 0),
    val diasActivos: Set<DayOfWeek> =
        setOf(MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY),
    val pausadoHasta: LocalDate? = null,
)
```

`modoEnsayo` arranca en `true` deliberadamente: una instalación nueva no genera marcas reales
hasta que se desactive de forma consciente.

### 5.7 `data/MarkLog` (Room)

```kotlin
@Entity
data class MarkLogEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Instant,
    val tipo: MarkType,
    val modoEnsayo: Boolean,
    val resultado: Resultado,      // EXITO · INDETERMINADO · FALLO
    val detalle: String,           // causa, o vía de tap usada
    val duracionMs: Long,
)
```

### 5.8 `ui/MainScreen`

Pantalla única en Compose:

- **Checklist de permisos:** detecta en vivo cuáles de los cinco permisos (§9) faltan y enlaza a
  la pantalla de Ajustes correspondiente. Es la parte de UI con más valor real.
- Configuración de horarios y días activos.
- Switch ensayo / real, con confirmación al pasar a real.
- Botones "ejecutar ahora (entrada)" y "ejecutar ahora (salida)".
- Historial de `MarkLogEntry`.

### 5.9 `notify/Notifier`

Una notificación por ejecución, con canales distintos para éxito, indeterminado y fallo. El texto
nombra la causa concreta, no un mensaje genérico.

---

## 6. Máquina de estados

```
LAUNCH ──→ AWAIT_SCREEN ──→ LOCATE ──→ TAP ──→ VERIFY ──→ DONE
```

| Estado | Acción | Timeout | Fallo |
|---|---|---|---|
| `LAUNCH` | Lanza MainActivity de Buk | 5 s | `BUK_NO_ABRE` |
| `AWAIT_SCREEN` | Espera nodo `wrapper` | 15 s | `PANTALLA_NO_CARGA` |
| `LOCATE` | Busca `entrada` / `salida` por id, luego por texto visible | 10 s **por búsqueda** (20 s en el peor caso) | `BOTON_NO_ENCONTRADO` |
| `TAP` | `ACTION_CLICK` → `dispatchGesture`; omitido si ensayo | 3 s | `TAP_FALLIDO` |
| `VERIFY` | Espera 3 s a que asiente y relee el árbol (§7) | 3 s de espera | → `INDETERMINADO` |
| `DONE` | Registra, notifica, vuelve al home | — | — |

> **Corrección (2026-11-18, durante la implementación):** esta tabla daba 10 s a `LOCATE` sin
> contemplar que §5.3 manda un respaldo por texto visible, que es una segunda búsqueda secuencial
> — el peor caso real son 20 s. Y daba 5 s de timeout a `VERIFY`, cuando lo que el flujo necesita
> es una espera de 3 s a que la pantalla asiente antes de releer. Se documenta el comportamiento
> real en vez de recortar el presupuesto: partir los 10 s en dos reduciría la probabilidad de que
> la búsqueda por id acierte antes de caer al respaldo. Ver ruling R11.

---

## 7. Verificación post-tap

Tres resultados posibles, y la distinción entre ellos es deliberada:

- **EXITO** — criterio primario: `pending-marks-container` deja de estar colapsado
  (`bounds` distintos de `[0,0][0,0]`), indicando una marca encolada. Criterio secundario, si el
  primario no aplica: cambio estructural del árbol respecto al estado previo al tap (aparición de
  diálogo, desaparición del botón, cambio de texto).
- **FALLO** — un estado previo a `TAP` agotó su timeout. La marca con certeza no ocurrió.
- **INDETERMINADO** — el tap se despachó pero la verificación no pudo confirmar el cambio.

El criterio primario es una **hipótesis derivada del volcado**, no un hecho verificado: se
confirma durante la primera ejecución supervisada (§12). Si resulta falsa, el criterio secundario
queda como único mecanismo y así se documenta.

---

## 8. Errores y reintentos

- `FALLO` → un único reintento a los 2 minutos. Si vuelve a fallar, notifica y se detiene.
- `INDETERMINADO` → **nunca reintenta.** Notifica pidiendo verificación manual.
- `EXITO` → nunca reintenta.

El sesgo es explícito: ante la duda, no marcar. Una marca duplicada es un problema administrativo
visible; una marca faltante es un problema conocido y corregible por el usuario el mismo día,
porque siempre se notifica.

---

## 9. Permisos y setup

| Permiso | Vía |
|---|---|
| `BIND_ACCESSIBILITY_SERVICE` | Manual en Ajustes + destrabar *restricted settings* |
| `USE_EXACT_ALARM` | Manifiesto |
| `POST_NOTIFICATIONS` | Diálogo en runtime |
| `SYSTEM_ALERT_WINDOW` | Manual — requerido para lanzar Buk desde background |
| Exclusión de batería + auto-inicio | Manual (OxygenOS) |

Atajo por `adb` para el setup inicial del dispositivo de desarrollo:

```bash
PKG=cl.automarca.buk
SVC=$PKG/$PKG.automation.BukAccessibilityService
adb shell appops set $PKG ACCESS_RESTRICTED_SETTINGS allow
adb shell settings put secure enabled_accessibility_services $SVC
adb shell settings put secure accessibility_enabled 1
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb shell dumpsys deviceidle whitelist +$PKG
```

La app no depende de estos atajos: el checklist de §5.8 guía el mismo setup desde la interfaz.

---

## 10. Estrategia de testing

**Tests unitarios reales** sobre `MarkScheduler.proximaMarca`, con `Clock` inyectado:

- viernes 18:30 → próxima marca es entrada del lunes
- sábado a cualquier hora → entrada del lunes
- lunes 08:00 → entrada de hoy 09:00
- lunes 09:30 → salida de hoy 18:00
- `pausadoHasta` cubriendo mañana → se salta ese día
- transición de horario de verano chileno → la marca conserva la hora local

**Validación en hardware**, no automatizable: el modo ensayo contra la app real de Buk verifica
lanzamiento, detección de nodo y cálculo de coordenadas sin generar marcas.

No se escribirán tests instrumentados de la capa de accesibilidad: dependen de una app de terceros
cuyo estado no controlamos, y pretender cubrirla sería teatro de cobertura.

---

## 11. Riesgos conocidos

| Riesgo | Mitigación |
|---|---|
| Buk cambia los `id` de su DOM | Fallback por texto visible; verificación post-tap convierte el fallo silencioso en notificación |
| OxygenOS mata el proceso | Exclusión de batería y auto-inicio; `BootReceiver` reprograma |
| Android revoca el servicio de accesibilidad | El checklist lo detecta; `AlarmReceiver` falla ruidosamente si `instancia == null` |
| La app de Buk pide reautenticación | Se detecta como `BOTON_NO_ENCONTRADO` y se notifica |
| Marca en feriado | Pausa manual (§13) |

---

## 12. Incógnita abierta: confirmación post-tap

**Qué no sabemos:** si tras presionar `entrada` aparece un diálogo de confirmación, un selector,
o la marca se registra de inmediato.

**Por qué sigue abierta:** averiguarlo exige un tap real, que genera una marca real de asistencia.
No es una decisión técnica.

**Cómo se resuelve:** una primera ejecución supervisada, con el teléfono a la vista, en un momento
en que una marca sea legítima. De ahí salen dos datos: si hace falta un paso adicional en la
máquina de estados, y si el criterio primario de verificación (§7) es correcto.

**Impacto si hay diálogo:** se agrega un estado `CONFIRM` entre `TAP` y `VERIFY`, con la misma
estructura de búsqueda y tap. El diseño ya lo acomoda sin cambios estructurales.

---

## 13. Fuera de alcance

- **Calendario de feriados chilenos.** Se resuelve con el switch de pausa manual. Integrar un
  calendario externo agrega una dependencia de red y un modo de fallo nuevo para un puñado de días
  al año.
- Múltiples perfiles o usuarios.
- Respaldo en la nube del historial.
- Soporte genérico para automatizar otras apps.
- Falsificación o simulación de ubicación. Expresamente excluido.

---

## 14. Criterios de aceptación

1. Con los cinco permisos concedidos, una alarma programada abre Buk, presiona el botón correcto y
   notifica el resultado, sin intervención.
2. En modo ensayo, el flujo completo se ejecuta y reporta los bounds detectados **sin** generar
   una marca.
3. Tras reiniciar el teléfono, las alarmas quedan reprogramadas.
4. Un fallo en cualquier estado produce una notificación que nombra la causa exacta.
5. Un resultado indeterminado nunca dispara un reintento.
6. `MarkScheduler.proximaMarca` pasa los seis casos de §10.
7. El checklist de permisos refleja el estado real del sistema.
