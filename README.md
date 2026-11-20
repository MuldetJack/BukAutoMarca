# Buk Auto Marca

App Android standalone que marca entrada y salida en **Buk Asistencia Colaborador**
(`cl.buk.asistencia.personal`) de forma automática, a los horarios que el usuario
configure, sin PC conectado y sin root.

Rama de origen: `feat/buk-auto-marca`, HEAD `2c7bd42`. `applicationId` `cl.automarca.buk`,
`minSdk` 29, `targetSdk` 35, `versionName` `0.1.0` (ver advertencia al final).

> **Nota sobre qué automatiza esto.** Buk reporta geolocalización en cada marca: una
> marca automática sale con la ubicación real del teléfono en ese instante. Esta
> herramienta automatiza el *acto* de tocar el botón, no la presencia — su uso previsto
> es evitar el olvido de marcar estando efectivamente en jornada. Las marcas alimentan
> nómina, y la app marca a la hora en que se despacha el toque: no puede retroactivar
> ni corregir una marca ya hecha.

---

## 0. Setup

Esta sección te lleva de `git clone` a un APK instalado. **El procedimiento completo
de permisos —que es la parte que de verdad decide si la app funciona o no— está en
[`docs/SETUP.md`](docs/SETUP.md)**; acá va solo lo mínimo para compilar y el índice de
lo que falta hacer después.

### 0.1 Requisitos

| Qué | Versión | Nota |
|---|---|---|
| Android SDK Platform | **35** (`compileSdk`/`targetSdk`) | Instalable desde el SDK Manager de Android Studio |
| JDK para compilar la app | **17** | Fijado vía `kotlin { jvmToolchain(17) }`; Gradle lo descarga si falta |
| JDK para el daemon de Gradle | **25** | Declarado en `gradle/gradle-daemon-jvm.properties`; se auto-aprovisiona |
| Gradle | **9.6.0** | Vía wrapper (`./gradlew`) — no instales Gradle a mano |
| AGP | **9.4.1** | Ver nota sobre `android.disallowKotlinSourceSets` abajo |
| Kotlin | **2.2.10** | Con KSP `2.2.10-2.0.2` para Room |
| Teléfono | **Android 10+** (`minSdk` 29) | Con **Buk Asistencia Colaborador** (`cl.buk.asistencia.personal`) instalada **y con sesión iniciada**. Ver aviso de validación abajo |

La app no maneja credenciales de Buk. Si Buk pide login al abrir, la automatización no
sabe qué hacer con eso y falla con `BOTON_NO_ENCONTRADO`.

> **Android 10: la plataforma está verificada en hardware; la automatización no.**
> `minSdk` bajó de 33 a 30 y luego a 29. El código no usa ninguna API ausente en esas
> versiones (lint limpio de `NewApi`/`InlinedApi`), y el 2026-11-20 se instaló y corrió
> un ensayo en un **Nexgo N82 con Android 10 (API 29, armeabi-v7a)**. Lo que ese ensayo
> dejó establecido:
>
> - La app instala, arranca y renderiza sin crash.
> - **`android:foregroundServiceType="shortService"` no rompe en API 29** aunque sea un
>   valor de API 34. `startForeground(id, notif)` pide `FOREGROUND_SERVICE_TYPE_MANIFEST`,
>   que el sistema resuelve al tipo del manifiesto y valida contra sí mismo, así que el
>   bit desconocido no llega a lanzar. La prueba no es el log sino el historial de la
>   propia app: quedó un `FALLO … (etapa: apertura de Buk)`, y ese registro solo lo
>   escribe `ejecutarYRegistrar`, que corre **después** de que `startForeground()` tuvo
>   éxito. Si hubiera lanzado, el `catch` de `onStartCommand` habría escrito el mensaje
>   de `manejarFalloDeArranque`, que es otro.
> - El servicio de accesibilidad opera: `GLOBAL_ACTION_HOME ok=true`.
> - La fila "Alarmas exactas" de la tarjeta de permisos no se renderiza, que es lo que
>   `EstadoPermisos` promete bajo API 31.
>
> Lo que ese ensayo **no** probó —porque el N82 no tenía Buk instalada, y por eso el
> intento murió en `getLaunchIntentForPackage`— es la parte que de verdad decide si esto
> funciona: leer el árbol de accesibilidad del WebView de Buk. Esa capa sigue validada en
> un único equipo, OnePlus CPH2409 con **Android 14**; otra versión de WebView puede
> poblar el árbol con otros tiempos, y los timeouts de `AWAIT_SCREEN` (15 s) y `LOCATE`
> (10 s) se calibraron en API 34. Antes de confiar en un Android 10/11/12, instala Buk
> con sesión iniciada y corre el modo ensayo (§0.5) en ese equipo.
>
> **Android 11 y 12 no se probaron en hardware en absoluto** — solo compilan.
>
> Las diferencias de permisos sí están cubiertas y son, en su mayoría, a favor: la
> restricción de arrancar un foreground service desde background llegó en API 31, y el
> permiso de alarma exacta también — en Android 10 y 11 ambas cosas son gratis.

### 0.2 Ruta del SDK — `local.properties`

`local.properties` está en `.gitignore` porque contiene una ruta absoluta de tu
máquina. **No viene en el clone: hay que crearlo.** Dos opciones, equivalentes:

```bash
# Opción A — crear el archivo (lo que hace Android Studio al abrir el proyecto)
echo "sdk.dir=$HOME/Library/Android/sdk" > local.properties   # macOS
echo "sdk.dir=$HOME/Android/Sdk"         > local.properties   # Linux

# Opción B — exportar la variable de entorno, sin archivo
export ANDROID_HOME="$HOME/Library/Android/sdk"
```

Si abres el proyecto en Android Studio, se genera solo y puedes saltarte este paso.

### 0.3 Compilar, instalar y probar

```bash
./gradlew assembleDebug          # compila el APK de debug
./gradlew installDebug           # instala en el dispositivo conectado por adb
```

Para la primera instalación necesitas cable USB con depuración USB activa en el
teléfono.

El APK queda en `app/build/outputs/apk/<buildType>/` con el nombre
**`buk-auto-marca-<buildType>-<versionName>.apk`**
(`buk-auto-marca-debug-0.1.1.apk`, `buk-auto-marca-release-0.1.1.apk`) — no el
`app-<buildType>.apk` por defecto de AGP. El renombrado está en el bloque
`androidComponents { onVariants { … } }` de `app/build.gradle.kts` y se aplica en
cada build, sin pasos manuales. La versión del nombre sale de la constante
`nombreVersion` de ese mismo archivo, que es la misma que alimenta
`defaultConfig.versionName`: no hay dos sitios que puedan quedar desalineados.

```bash
./gradlew test                   # 134 tests unitarios (JVM, sin dispositivo)
./gradlew connectedAndroidTest   # 15 tests instrumentados (requiere dispositivo)
```

Ver §8 para qué cubre cada suite y, sobre todo, qué **no** cubre.

> **Sobre `versionName`.** Hoy va en `0.1.1` y solo se mueve entre releases. El
> nombre del APK lo incluye, así que un archivo suelto se identifica solo. Lo que
> eso **no** resuelve es cuál de varios builds de la *misma* versión quedó
> instalado: durante unas pruebas, `adb shell dumpsys package cl.automarca.buk |
> grep versionName` dirá `0.1.1` para todos. Para distinguirlos sigue haciendo
> falta el hash de commit o el SHA-256 del APK.

> **Sobre AGP 9 y KSP.** `gradle.properties` fija
> `android.disallowKotlinSourceSets=false`. AGP 9 trae compilación Kotlin incorporada y
> por defecto prohíbe que plugins como KSP (que Room necesita) agreguen source sets por
> el DSL antiguo. La bandera restaura el comportamiento previo hasta que KSP soporte
> "built-in Kotlin" de forma nativa. Si la quitas, el build rompe en el procesamiento
> de Room.

### 0.4 Permisos — el paso que no se puede saltar

Compilar e instalar no deja la app operativa. Hacen falta **cinco** concesiones
manuales, y ninguna se puede dar por `adb` en un build `user`/release-keys
(`WRITE_SECURE_SETTINGS` y `MANAGE_APP_OPS_MODES` no están disponibles para el shell de
adb — verificado en el equipo de referencia):

1. **Servicio de accesibilidad** — el que más gente se salta; sin esto no pasa nada
2. **Alarmas exactas** (`USE_EXACT_ALARM`)
3. **Notificaciones** (`POST_NOTIFICATIONS`)
4. **Mostrar sobre otras apps** (`SYSTEM_ALERT_WINDOW`) — dependencia dura: sin esto
   la marca programada no puede abrir Buk desde background
5. **Batería sin optimizar / autoinicio** — específico de ColorOS/OxygenOS

La pantalla principal de la app trae una tarjeta de permisos que detecta en vivo
cuáles faltan y abre la pantalla de Ajustes de cada uno. Cuando diga **"Todo listo."**,
estás. El paso a paso con capturas de cada menú está en
[`docs/SETUP.md` §2](docs/SETUP.md).

### 0.5 Antes de marcar de verdad

La app arranca con `modoEnsayo = true` **a propósito**: una instalación nueva no puede
generar marcas reales hasta que alguien lo desactive a mano. Las marcas alimentan
nómina.

Corre el ensayo primero (`"Entrada ahora"` en la pantalla principal): debe abrir Buk,
localizar el botón y **detenerse antes de tocarlo**, dejando una fila de historial como
`Ensayo: botón detectado en (540, 1003), sin tocar`.

Pruébalo también **con el teléfono bloqueado**. En el equipo de referencia eso falla
siempre (`PANTALLA_NO_CARGA`, ~16 s) porque el árbol de accesibilidad del WebView de
Buk no se puebla detrás del keyguard — ver §4 sobre la marca diferida, que **no está
validada en hardware**.

Probado end-to-end en un **OnePlus CPH2409, Android 14 (ColorOS)**. Donde algo es
específico de ese fabricante, `docs/SETUP.md` lo dice explícitamente.

---

## 1. Por qué existe y cómo funciona, en una página

Buk es de un tercero: no hay API ni código propio que tocar. La única vía de
automatización es un `AccessibilityService` que lee y opera sobre la interfaz de Buk
como si fuera un usuario.

Buk es además una app **híbrida (WebView)**: lo que el árbol de accesibilidad expone no
son vistas nativas de Android sino el DOM HTML de la página que Buk carga. Los
`id` que la app usa para encontrar los botones (`entrada`, `salida`, `wrapper`,
`pending-marks-container`) son ids de ese DOM, **desnudos** — sin el prefijo de paquete
que llevaría un recurso nativo (`cl.buk.asistencia.personal:id/...`). Ningún nodo de Buk
se reporta `clickable=true`: son elementos con listeners JavaScript, sin semántica de
botón accesible, así que `performAction(ACTION_CLICK)` falla y el tap real se hace
despachando un gesto sintético (`dispatchGesture`) sobre el centro de los `bounds` del
nodo, leídos **en el momento del tap**, nunca hardcodeados.

El flujo, cada vez que corresponde marcar:

```
LAUNCH ──→ AWAIT_SCREEN ──→ LOCATE ──→ TAP ──→ VERIFY ──→ DONE
```

1. **LAUNCH** — lanza `cl.buk.asistencia.personal/.MainActivity`.
2. **AWAIT_SCREEN** — espera a que aparezca el nodo `wrapper` (la pantalla de marcaje
   cargó).
3. **LOCATE** — busca el botón (`entrada` o `salida`) por id desnudo; si falla, cae a un
   respaldo por texto visible (`"Entrada"` / `"Salida"`), una segunda búsqueda
   secuencial.
4. **TAP** — `ACTION_CLICK`, y si retorna `false` (el caso esperado en Buk), gesto
   sintético sobre los bounds leídos en ese instante. Omitido por completo en modo
   ensayo.
5. **VERIFY** — espera 3 s a que la pantalla asiente y relee el árbol para comparar
   contra el estado previo al tap.
6. **DONE** — registra en Room, notifica, reprograma la siguiente marca.

Si el teléfono está bloqueado a la hora programada, el flujo no llega a intentar el tap
de forma ciega: se **difiere** (§4) y se ejecuta cuando el usuario desbloquea, dentro de
una ventana de una hora.

### Las dos propiedades de seguridad que gobiernan todo el diseño

Todo el código — guardas, mutex, reintentos, el criterio de verificación — existe al
servicio de exactamente dos invariantes. Un cambio que los rompa, aunque sea
"inofensivo" en apariencia, rompe el propósito de la app:

1. **Nunca marcar dos veces.** Una marca duplicada es un problema administrativo
   visible y difícil de deshacer.
2. **Nunca fallar en silencio, y siempre volver a armar la cadena de alarmas.** Una
   marca faltante es un problema conocido, notificado, y corregible por el usuario el
   mismo día — pero solo si de verdad se entera.

El sesgo explícito del proyecto es: **ante la duda, no marcar.** Preferir una
abstención notificada sobre un intento dudoso.

### El modelo de tres resultados

Cada ejecución termina en uno de tres `Resultado`, y la diferencia determina si hay
reintento:

| Resultado | Qué significa | Reintento |
|---|---|---|
| `EXITO` | `Verifier.evaluar` confirmó un cambio en el árbol tras el tap (o, en modo ensayo, el botón fue localizado sin tocarlo) | Nunca |
| `INDETERMINADO` | El tap se despachó pero la verificación no pudo confirmar el cambio | **Nunca** — a propósito |
| `FALLO` | Un estado previo a `TAP` agotó su timeout; el tap con certeza no ocurrió | Un único reintento a los 2 minutos, programado como alarma real (no un `postDelayed`, que no sobrevive a que el proceso muera) |

`INDETERMINADO` no reintenta nunca porque el tap ya se despachó: reintentar sobre una
duda es exactamente el riesgo de marcar dos veces que el proyecto evita. Además,
`GuardaEjecucion.yaMarcadoHoy` cuenta un `INDETERMINADO` como "ya hay un intento hoy",
así que bloquea también un segundo intento manual del mismo tipo ese día — el usuario
tiene que verificar a mano en Buk.

---

## 2. Arquitectura

```
cl.automarca.buk
├── domain/      Marca · MarcaDiferida · Resultado (MarkOutcome, Estado, Causa) · Settings · Zona
├── scheduler/   MarkScheduler · AlarmReceiver · BootReceiver · EjecucionService
│                EjecucionCoordinator · GuardaEjecucion · GestorDiferidas · PoliticaDiferida
│                PoliticaReintento · PoliticaHistorial · AlarmRequestCodes · ExpiracionReceiver
├── automation/  BukAccessibilityService · MarkRunner · NodeFinder · Tapper · Verifier · Arbol · Acciones
├── data/        SettingsRepository (DataStore/prefs) · MarkLogDao+Entry (Room) · DiferidoRepository
├── ui/          MainActivity · MainScreen (Compose) · MainViewModel · Permisos · EtiquetaHistorial
└── notify/      Notifier
```

Separación deliberada: `scheduler/` no conoce accesibilidad; `automation/` no conoce
alarmas. Las piezas puras y testeables en JVM (`MarkScheduler.proximaMarca`,
`GuardaEjecucion.evaluar`, `PoliticaDiferida`, `Verifier`, `NodeFinder`) no tocan
`Context`, Room ni `AlarmManager`; todo lo Android-dependiente queda reducido a
"pegamento" fino alrededor de esas decisiones puras.

### Por qué el reintento y la marca diferida corren en un foreground service, no en una corrutina suelta del receiver

`AlarmReceiver.onReceive` no puede simplemente lanzar una corrutina: el proceso puede
congelarse apenas `onReceive` retorna, y la automatización completa dura 30 s o más
(`AWAIT_SCREEN` hasta 15 s + `LOCATE` hasta 20 s en el peor caso + `VERIFY` 3 s). La
solución real: el receiver llama `goAsync()` solo para sostener el proceso mientras
**arranca** `EjecucionService` (un foreground service, tipo `shortService`), y libera el
`PendingResult` ahí — no cuando termina la automatización. El reintento de 2 minutos usa
el mismo mecanismo (una alarma real), no `Handler.postDelayed`.

Esto también explica por qué el arranque del servicio en background es **legal**: solo
lo es porque la app sostiene el permiso `SYSTEM_ALERT_WINDOW`. `ACTION_USER_PRESENT` (el
disparador del desbloqueo) no otorga ninguna exención de background-start por sí mismo.
**Si se revoca `SYSTEM_ALERT_WINDOW`, tanto la marca programada como la marca diferida
dejan de poder arrancar Buk desde background.**

### `ACTION_USER_PRESENT` y por qué vive dentro del servicio de accesibilidad

Desde Android 8, `ACTION_USER_PRESENT` ya no se puede declarar en el manifiesto: hay que
registrarlo en runtime, desde un componente que esté vivo cuando el desbloqueo ocurra.
`BukAccessibilityService` es el único componente de la app que el sistema mantiene
ligado durante toda la vida útil de la app — a diferencia de una `Activity` (el usuario
la cierra) o de `EjecucionService` (dura segundos) — así que el receptor de desbloqueo
vive ahí, aunque no tenga relación con accesibilidad. `BukAccessibilityService.
recibeDesbloqueos` expone si ese registro **de verdad** tuvo éxito (no solo si la
instancia existe): si el registro falló, la marca cae de vuelta a la ruta de
`SERVICIO_NO_ACTIVO` con su reintento, en vez de prometer una espera que nadie va a
cumplir.

---

## 3. Verificación post-tap — la pieza menos probada del sistema

`Verifier.evaluar(antes, despues)` compara dos instantáneas del árbol de accesibilidad:

- **Criterio primario:** `pending-marks-container` deja de estar colapsado
  (`bounds` distintos de `[0,0][0,0]`) — señal de una marca encolada.
- **Criterio secundario**, si el primario no aplica: la **huella** del árbol completo
  (ids + textos + bounds de todos los nodos) cambió entre el antes y el después.
- Si falta cualquiera de las dos instantáneas, el resultado es `false` →
  `INDETERMINADO`. (Antes de la ronda final de correcciones, un `antes == null`
  devolvía `true` — es decir, reportaba éxito sin una sola prueba previa. Se corrigió
  porque invertía el sesgo declarado del proyecto justo donde más importa.)

**Esto es la mayor incógnita abierta del proyecto.** El criterio secundario compara el
árbol *entero*: un reloj, un spinner, un ícono de red que cambie entre el antes y el
después se lee exactamente igual que "la marca se encoló". Un falso positivo se reporta
al usuario como "Marca confirmada" y, por diseño, **nunca se reintenta.** El criterio
primario es una hipótesis derivada de un único volcado de árbol (2026-11-18), no un
hecho verificado contra el comportamiento real de Buk bajo uso normal.

Se evaluó acotar la huella al subcontenedor de pendientes para blindar contra este
riesgo, y se rechazó deliberadamente: el espec define el criterio secundario
precisamente para capturar la aparición de un diálogo de confirmación — que podría
renderizarse fuera de ese contenedor — y acotar la huella ciega al sistema frente a lo
único que ese criterio debe detectar. El riesgo se asumió conscientemente, documentado,
no resuelto.

---

## 4. Marca diferida (pantalla bloqueada)

Función agregada después del diseño original, a partir de un hallazgo en hardware (§5):
con el teléfono bloqueado, la automatización **no puede leer la pantalla de Buk**, así
que intentar el tap a ciegas solo produce un fallo lento y ruidoso.

Diseño:

1. `GuardaEjecucion.evaluar` consulta `isKeyguardLocked()` **antes** de tocar nada. Si
   está bloqueado, y hay un receptor de `ACTION_USER_PRESENT` realmente registrado, la
   decisión es `Diferir` en vez de `Proceder` o `Abstenerse`.
2. Se persiste un estado (`tipo`, `diferidaEn`, `expiraEn`) con una ventana de **1 hora**
   desde el instante en que se detectó el bloqueo (no desde el horario programado —
   anclar al horario configurado podría producir una ventana que nace ya vencida si la
   alarma llegó con retraso).
3. Al desbloquear (`ACTION_USER_PRESENT`), si la ventana sigue vigente, se **consume el
   estado persistido antes de despachar la marca**, y solo se despacha si ese borrado
   llegó a disco (`commit()` exitoso, no solo "no lanzó"). Este orden —consumir antes de
   despachar, y solo despachar si consumir tuvo éxito— es lo que impide que un
   `ACTION_USER_PRESENT` duplicado (el usuario bloquea y desbloquea dos veces en
   segundos) dispare la misma marca dos veces.
4. Si la ventana se cierra sin desbloqueo, una alarma de expiración (`ExpiracionReceiver`,
   independiente de `AlarmReceiver` a propósito: ese camino no debe poder terminar en un
   tap) deja una fila `FALLO` y notifica — la marca diferida nunca queda esperando en
   silencio.

La fila que deja una marca diferida se registra como `Resultado.FALLO` (para no
interferir con `yaMarcadoHoy` ni con la política de reintento, que solo entienden tres
constantes), pero la UI la distingue por un prefijo en `detalle` (`"Diferida:"`) y la
etiqueta como "Diferida hasta desbloquear" en vez de "No se pudo marcar".

**Esta función está desplegada pero sin ejercitar.** El build `2c7bd42`, que la
contiene, quedó instalado en el OnePlus el 2026-11-19 a las 10:17 — pero ninguno de sus
caminos se ha ejecutado todavía. La marca real de ese mismo día, a las 08:00, corrió con
el build *anterior*, sin diferir, y funcionó porque el teléfono estaba desbloqueado: por
suerte, no por diseño.

Queda pendiente observar, como mínimo: el camino defer → unlock → ejecutar, el camino de
expiración, el comportamiento real de `isKeyguardLocked()` con la pantalla apagada en
ColorOS, y el caso sin servicio de accesibilidad activo. Hasta que eso ocurra, lo único
que se sabe de esta función es que compila, pasa 134 tests unitarios y sobrevivió una
revisión — nada de lo cual es evidencia de que funcione en el teléfono.

---

## 5. Lo verificado en hardware real (y las cifras exactas)

Dispositivo: **OnePlus CPH2409, Android 14 (ColorOS)**. App objetivo: **Buk v1.12.0**.

### Modo ensayo, teléfono desbloqueado

| Marca | Resultado | Duración | Detalle |
|---|---|---|---|
| ENTRADA | EXITO | 6068 ms | Botón detectado en (540, 1003), Buk tuvo que abrirse (arranque en frío) |
| SALIDA | EXITO | 488 ms | Botón detectado en (556, 1400), Buk ya estaba abierto |

Validado de punta a punta sin tocar Buk: botón manual → `EjecucionCoordinator` →
foreground service → `BukAccessibilityService` → `MarkRunner` (hasta `LOCATE`) → retorno
`Ensayo` antes del `TAP` → fila en Room → notificación. Ambas duraciones muy por debajo
del presupuesto de un `shortService`.

### Modo ensayo, teléfono bloqueado — 3 de 3 fallidas

| Intento | Resultado | Duración | Causa |
|---|---|---|---|
| 1 | FALLO | 16522 ms | `PANTALLA_NO_CARGA` |
| 2 | FALLO | 16306 ms | `PANTALLA_NO_CARGA` |
| 3 | FALLO | 16095 ms | `PANTALLA_NO_CARGA` |

Las tres duraciones son ~timeout de `AWAIT_SCREEN` (15 s) + overhead. Se confirmó en
hardware que **`lanzarBuk` sí funciona con la pantalla bloqueada** —
`ResumedActivity=cl.buk.asistencia.personal/.MainActivity` con el keyguard mostrándose
encima (`mDreamingLockscreen=true`), es decir `SYSTEM_ALERT_WINDOW` sí permite el
arranque de la Activity desde background. Lo que falla es **leer** su contenido: el
árbol de accesibilidad del WebView de Buk no se puebla detrás del keyguard, así que
`esperarPorId("wrapper")` agota su timeout sin ver nada. Esta es la causa concreta y
verificada por la que existe la marca diferida (§4).

Lo que sí funcionó, y vale la pena resaltarlo: el fallo fue **ruidoso** exactamente como
promete el diseño — fila en Room con la causa exacta, notificación, reintento armado
como alarma real a los 2 minutos, y la cadena de alarmas se reprogramó igual para la
siguiente marca. La propiedad "nunca en silencio" se sostuvo en hardware incluso en este
camino de fallo.

### Una marca real, programada, teléfono desbloqueado

```
2026-11-19 08:00:31 | ENTRADA | EXITO | 23347 ms | gesto en (540, 1003) | "Marca confirmada"
```

Disparada por la alarma programada, contra la app real de Buk, con `modo_ensayo = false`.
Coordenadas idénticas a las predichas por el volcado original y al ensayo previo.

> **Esto no está confirmado dentro de Buk.** `EXITO` solo significa que
> `Verifier.evaluar` devolvió `true` — es decir, que el árbol cambió de forma consistente
> con una marca encolada. Que la marca *efectivamente figure en Buk* no se ha verificado
> de forma independiente. Si el criterio de verificación (§3) resultara ser un falso
> positivo, esta es exactamente la situación en la que ocurriría, y nadie lo notaría
> porque un `EXITO` nunca reintenta ni vuelve a avisar. Es un dato consistente con que el
> diseño funciona — no una prueba de que funciona.
>
> Nota adicional: el APK instalado en ese momento era el build **anterior a la función
> de marca diferida**. Esta marca en particular funcionó porque el teléfono estaba
> desbloqueado a las 08:00, no porque el mecanismo de diferir la haya cubierto.

### Deriva de coordenadas — por qué los bounds se leen en runtime y no se hardcodean

El volcado original (2026-11-18) predijo, a partir de los `bounds` del DOM:

| Botón | Predicho (2026-11-18) | Medido (2026-11-19) | Diferencia |
|---|---|---|---|
| ENTRADA | (540, 1003) | (540, 1003) | 0 px |
| SALIDA | (540, 1408) | (556, 1400) | ~8 px |

ENTRADA coincidió exactamente un día después; SALIDA se corrió. Un layout de Buk que se
re-renderiza con un pixel de diferencia invalidaría cualquier coordenada hardcodeada de
un día para otro — este es el argumento concreto, medido, para leer los `bounds` de cada
nodo en el momento del tap en vez de guardarlos.

### Actualización in-place y el servicio de accesibilidad

Se instaló `2c7bd42` sobre una instalación previa (misma firma de build) y el servicio
de accesibilidad **siguió habilitado y bound** después de la actualización. No repitan
la idea de que actualizar una app siempre desactiva su servicio de accesibilidad — en
este equipo, con esta firma, no fue así.

---

## 6. Qué sigue sin validar en hardware

- El camino completo de la marca diferida: diferir → desbloquear → ejecutar.
- El camino de expiración de la ventana de 1 hora.
- El comportamiento real de `isKeyguardLocked()` con la pantalla **apagada** (no solo
  bloqueada con pantalla encendida) en ColorOS.
- El caso sin servicio de accesibilidad activo (debería caer a `SERVICIO_NO_ACTIVO` con
  reintento; nunca se forzó ese escenario con el servicio corriendo de verdad).
- Si el criterio primario de verificación (`pending-marks-container`) es real o es ruido
  — sigue siendo una hipótesis de un único volcado.
- Si la marca del 08:00 realmente quedó registrada dentro de Buk.

---

## 7. Riesgos conocidos y cómo se manifiestan

| Riesgo | Mitigación en el código | Estado |
|---|---|---|
| El criterio secundario de `Verifier` lee ruido de pantalla (reloj, spinner, ícono de red) como "marca confirmada" | Ninguna — riesgo aceptado conscientemente (§3) | Sin resolver, es el mayor del proyecto |
| Buk renombra sus `id` de DOM | Fallback por texto visible en `NodeFinder`; si también falla, `BOTON_NO_ENCONTRADO` explícito y notificado | Por diseño: falla fuerte, requiere cambio de código |
| Se revoca `SYSTEM_ALERT_WINDOW` | Ninguna — la marca programada y la diferida dejan de poder arrancar Buk desde background | Dependencia dura, sin alternativa en el diseño actual |
| OxygenOS/ColorOS mata el proceso o el servicio de accesibilidad | `BootReceiver` reprograma en `BOOT_COMPLETED` y en `MY_PACKAGE_REPLACED`; `MainViewModel.init` reprograma al abrir la app (cubre el force-stop, que no emite ningún broadcast) | Exclusión de batería manual sigue siendo necesaria |
| El `versionName` nunca subió de `0.1.0` | — | Wart conocido: `dumpsys` no puede distinguir builds instalados |

---

## 8. Testing

- **134 tests unitarios** (JVM, sin dispositivo) sobre la lógica pura: `MarkScheduler.
  proximaMarca` (calendario, zona horaria `America/Santiago` con `ZonedDateTime`, no
  aritmética sobre epoch — Chile tiene horario de verano), `GuardaEjecucion`,
  `PoliticaDiferida`, `Verifier`, `NodeFinder`, `GestorDiferidas` (con un repositorio
  falso que puede fallar, para probar las rutas de error del guardado/borrado).
- **15 tests instrumentados**, con dispositivo. Varios de los agregados en la última
  ronda están **compilados pero nunca ejecutados**: el build `2c7bd42` sí quedó
  instalado en el OnePlus (2026-11-19 10:17), pero no se corrió `connectedAndroidTest`
  después, para no arriesgar la alarma real de salida que estaba armada ese día. Son
  intención committeada, no evidencia de runtime.
- Deliberadamente **sin tests instrumentados de la capa de accesibilidad contra Buk
  real**: Buk es de un tercero, su estado no se controla, y pretender cubrirlo con un
  test automatizado sería teatro de cobertura. La validación de esa capa es manual, en
  hardware, con el modo ensayo.
- Dos caminos nuevos de la última ronda — `AlarmReceiver.recuperar` y
  `MainViewModel.init` — no tienen test automatizado: son Android-bound y el proyecto no
  usa Robolectric.

---

## 9. Dónde mirar primero si algo se rompe

- **No marca nada, nunca:** revisar la tarjeta de permisos en la app (accesibilidad es
  la causa más común — ver `docs/SETUP.md`), y si `settings.habilitado` está en `true`.
- **Marca pero el historial dice "No se intentó" o "Diferida...":** leer el `detalle` de
  la fila, no solo el ícono/resultado — `GuardaEjecucion` y `PoliticaDiferida` reusan
  `Resultado.EXITO`/`FALLO` para abstenciones y diferidas, así que el enum crudo miente.
- **Marca pero dudas si fue real:** revisar si el `detalle` dice "Marca confirmada" (vía
  = criterio que disparó) contra el historial real dentro de Buk — ver la advertencia de
  §3 y §5.
- **Dejó de marcar tras una actualización:** confirmar que `BOOT_COMPLETED` /
  `MY_PACKAGE_REPLACED` llegaron, y que la pantalla principal muestra una "Próxima
  marca" coherente al abrir la app.
