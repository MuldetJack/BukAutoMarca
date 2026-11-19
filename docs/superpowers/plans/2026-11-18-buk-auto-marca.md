# Buk Auto Marca — Plan de Implementación

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Una app Android en Kotlin que, en los horarios configurados, abra `cl.buk.asistencia.personal` y presione el botón de entrada o salida mediante un `AccessibilityService`, verificando y notificando cada ejecución.

**Architecture:** Tres capas desacopladas. `scheduler/` calcula y programa alarmas exactas sin conocer accesibilidad. `automation/` ejecuta una máquina de estados (LAUNCH → AWAIT_SCREEN → LOCATE → TAP → VERIFY) sobre interfaces abstractas (`TreeSource`, `GestureDispatcher`, `NodeClicker`, `AppLauncher`) cuyas implementaciones reales viven en el `AccessibilityService`. Esa abstracción es lo que hace la lógica testeable en JVM sin dispositivo. El punto de encuentro entre capas es `MarkRequest`, un dato plano.

**Tech Stack:** Kotlin 2.2.10 · Jetpack Compose (BOM 2026.02.01) · Room 2.8.5 · AGP 9.4.1 · Gradle 9.6.0 · Java 21 · JUnit 4 + kotlinx-coroutines-test 1.9.0

**Spec:** `docs/superpowers/specs/2026-11-18-buk-auto-marca-design.md`

## Global Constraints

- `applicationId` y paquete raíz: `cl.automarca.buk`
- `minSdk` 33, `targetSdk` 35, `compileSdk` 35
- Zona horaria de todo cálculo de calendario: `ZoneId.of("America/Santiago")` — constante única en `domain/Zona.kt`. Nunca aritmética sobre epoch.
- App objetivo: paquete `cl.buk.asistencia.personal`, Activity `cl.buk.asistencia.personal.MainActivity`
- IDs del objetivo: `entrada`, `salida`, `wrapper`, `pending-marks-container` — **desnudos, sin prefijo de paquete** (son ids del DOM de un WebView, no recursos Android). Pasarlos con prefijo a `findAccessibilityNodeInfosByViewId` devuelve lista vacía sin error.
- Ningún nodo del objetivo reporta `clickable=true`: se asume que `ACTION_CLICK` falla y la vía real es `dispatchGesture`.
- Todo tipo que deba ser testeable en JVM no puede depender de clases del framework Android (`Rect`, `Bundle`, `AccessibilityNodeInfo`). Por eso existen `Bounds` y `NodeRef` propios.
- `modoEnsayo` por defecto `true` en instalación nueva.
- Idioma de la UI y de los textos de notificación: español.

### Desviación respecto del spec (§5.6)

El spec especifica DataStore para `Settings`. **El plan usa `SharedPreferences`** detrás de la interfaz `SettingsRepository`. Razón: son seis valores escalares; DataStore agregaría una dependencia externa cuya versión compatible con AGP 9.4.1 no está verificada en este entorno, a cambio de ningún beneficio real a esta escala. La interfaz deja el cambio a DataStore como reemplazo de un solo archivo si alguna vez hace falta.

---

## Estructura de archivos

```
automatic/buk-auto-marca/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle/libs.versions.toml
├── gradle/wrapper/                      (copiado del POC existente)
└── app/
    ├── build.gradle.kts
    └── src/
        ├── main/
        │   ├── AndroidManifest.xml
        │   ├── res/xml/accessibility_service_config.xml
        │   └── java/cl/automarca/buk/
        │       ├── domain/
        │       │   ├── Zona.kt               ZONA, Reloj, RelojSistema
        │       │   ├── Marca.kt              MarkType, MarkRequest
        │       │   ├── Settings.kt           Settings
        │       │   └── Resultado.kt          Estado, Causa, MarkOutcome, Resultado
        │       ├── scheduler/
        │       │   ├── MarkScheduler.kt      proximaMarca (puro) + programarSiguiente
        │       │   ├── AlarmGateway.kt       interfaz + impl AlarmManager
        │       │   ├── AlarmReceiver.kt      BroadcastReceiver de la alarma
        │       │   ├── BootReceiver.kt       reprograma tras reinicio
        │       │   └── PoliticaReintento.kt  decisión pura de reintento
        │       ├── automation/
        │       │   ├── Arbol.kt              Bounds, NodeRef, TreeSource
        │       │   ├── Acciones.kt           GestureDispatcher, NodeClicker, AppLauncher
        │       │   ├── NodeFinder.kt         espera por id / por texto
        │       │   ├── Tapper.kt             ACTION_CLICK → dispatchGesture
        │       │   ├── Verifier.kt           verificación post-tap (pura)
        │       │   ├── MarkRunner.kt         máquina de estados
        │       │   └── BukAccessibilityService.kt  adaptadores reales
        │       ├── data/
        │       │   ├── SettingsRepository.kt interfaz + impl SharedPreferences
        │       │   ├── MarkLogEntry.kt       entidad Room
        │       │   ├── MarkLogDao.kt
        │       │   └── AppDatabase.kt
        │       ├── notify/Notifier.kt
        │       └── ui/
        │           ├── MainActivity.kt
        │           ├── MainScreen.kt
        │           ├── MainViewModel.kt
        │           └── Permisos.kt           EstadoPermisos (puro) + detección
        ├── test/java/cl/automarca/buk/       (JUnit JVM — el grueso de los tests)
        └── androidTest/java/cl/automarca/buk/ (Room DAO en dispositivo real)
```

**Criterio de corte:** `domain/` no depende de nada; `scheduler/` y `automation/` dependen solo de `domain/` y de sus propias interfaces; las implementaciones que tocan el framework Android viven aisladas al final de cada capa (`AlarmGateway` impl, `BukAccessibilityService`) y no llevan tests unitarios porque son adaptadores sin lógica.

---

## Task 1: Scaffolding del proyecto

**Files:**
- Create: `settings.gradle.kts`, `build.gradle.kts`, `gradle/libs.versions.toml`
- Create: `app/build.gradle.kts`, `app/src/main/AndroidManifest.xml`
- Create: `app/src/main/java/cl/automarca/buk/ui/MainActivity.kt`
- Copy: `gradle/wrapper/` desde `../../pocs/dispositivo_test_hardware/gradle/wrapper/`

**Interfaces:**
- Consumes: nada
- Produces: proyecto compilable e instalable; paquete `cl.automarca.buk`

- [ ] **Step 1: Crear el repositorio y copiar el wrapper**

```bash
cd /Users/tonny.huamantuma/Klap/repositories/mobile/automatic/buk-auto-marca
git init
POC=../../pocs/dispositivo_test_hardware
mkdir -p gradle app/src/main/java/cl/automarca/buk/ui
cp -R $POC/gradle/wrapper gradle/
cp $POC/gradlew $POC/gradlew.bat .
chmod +x gradlew
printf 'build/\n.gradle/\nlocal.properties\n*.iml\n.idea/\n' > .gitignore
```

- [ ] **Step 2: Escribir `settings.gradle.kts`**

```kotlin
pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "buk-auto-marca"
include(":app")
```

- [ ] **Step 3: Escribir `gradle/libs.versions.toml`**

```toml
[versions]
agp = "9.4.1"
kotlin = "2.2.10"
ksp = "2.2.10-2.0.2"
coreKtx = "1.10.1"
junit = "4.13.2"
junitVersion = "1.1.5"
lifecycleViewmodelCompose = "2.8.7"
activityCompose = "1.8.0"
composeBom = "2026.02.01"
kotlinxCoroutinesTest = "1.9.0"
room = "2.8.5"

[libraries]
androidx-core-ktx = { group = "androidx.core", name = "core-ktx", version.ref = "coreKtx" }
junit = { group = "junit", name = "junit", version.ref = "junit" }
androidx-junit = { group = "androidx.test.ext", name = "junit", version.ref = "junitVersion" }
androidx-lifecycle-viewmodel-compose = { group = "androidx.lifecycle", name = "lifecycle-viewmodel-compose", version.ref = "lifecycleViewmodelCompose" }
androidx-lifecycle-runtime-compose = { group = "androidx.lifecycle", name = "lifecycle-runtime-compose", version.ref = "lifecycleViewmodelCompose" }
androidx-activity-compose = { group = "androidx.activity", name = "activity-compose", version.ref = "activityCompose" }
androidx-compose-bom = { group = "androidx.compose", name = "compose-bom", version.ref = "composeBom" }
androidx-compose-ui = { group = "androidx.compose.ui", name = "ui" }
androidx-compose-ui-tooling = { group = "androidx.compose.ui", name = "ui-tooling" }
androidx-compose-ui-tooling-preview = { group = "androidx.compose.ui", name = "ui-tooling-preview" }
androidx-compose-material3 = { group = "androidx.compose.material3", name = "material3" }
kotlinx-coroutines-test = { group = "org.jetbrains.kotlinx", name = "kotlinx-coroutines-test", version.ref = "kotlinxCoroutinesTest" }
androidx-room-runtime = { group = "androidx.room", name = "room-runtime", version.ref = "room" }
androidx-room-ktx = { group = "androidx.room", name = "room-ktx", version.ref = "room" }
androidx-room-compiler = { group = "androidx.room", name = "room-compiler", version.ref = "room" }
androidx-room-testing = { group = "androidx.room", name = "room-testing", version.ref = "room" }

[plugins]
android-application = { id = "com.android.application", version.ref = "agp" }
kotlin-android = { id = "org.jetbrains.kotlin.android", version.ref = "kotlin" }
kotlin-compose = { id = "org.jetbrains.kotlin.plugin.compose", version.ref = "kotlin" }
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
```

- [ ] **Step 4: Escribir `build.gradle.kts` raíz y `app/build.gradle.kts`**

`build.gradle.kts` (raíz):

```kotlin
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
}
```

`app/build.gradle.kts`:

```kotlin
plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

android {
    namespace = "cl.automarca.buk"
    compileSdk = 35

    defaultConfig {
        applicationId = "cl.automarca.buk"
        minSdk = 33
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlin { jvmToolchain(21) }
    buildFeatures { compose = true }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    debugImplementation(libs.androidx.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.room.testing)
}
```

- [ ] **Step 5: Manifest mínimo con todos los permisos declarados**

`app/src/main/AndroidManifest.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android">

    <uses-permission android:name="android.permission.USE_EXACT_ALARM" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />
    <uses-permission android:name="android.permission.RECEIVE_BOOT_COMPLETED" />
    <uses-permission android:name="android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS" />

    <queries>
        <package android:name="cl.buk.asistencia.personal" />
    </queries>

    <application
        android:allowBackup="false"
        android:label="Buk Auto Marca"
        android:supportsRtl="true"
        android:theme="@style/Theme.Material3.DayNight.NoActionBar">

        <activity
            android:name=".ui.MainActivity"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.MAIN" />
                <category android:name="android.intent.category.LAUNCHER" />
            </intent-filter>
        </activity>
    </application>
</manifest>
```

> El bloque `<queries>` es obligatorio desde Android 11: sin él, `getLaunchIntentForPackage("cl.buk.asistencia.personal")` devuelve `null` aunque la app esté instalada.

- [ ] **Step 6: `MainActivity` mínima**

`app/src/main/java/cl/automarca/buk/ui/MainActivity.kt`:

```kotlin
package cl.automarca.buk.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                Surface { Text("Buk Auto Marca") }
            }
        }
    }
}
```

- [ ] **Step 7: Compilar e instalar en el dispositivo**

```bash
./gradlew :app:assembleDebug
./gradlew :app:installDebug
adb shell monkey -p cl.automarca.buk -c android.intent.category.LAUNCHER 1
```

Esperado: BUILD SUCCESSFUL, la app abre y muestra "Buk Auto Marca".

- [ ] **Step 8: Commit**

```bash
git add -A
git commit -m "chore: scaffolding del proyecto buk-auto-marca"
```

---

## Task 2: Tipos de dominio

**Files:**
- Create: `app/src/main/java/cl/automarca/buk/domain/Zona.kt`
- Create: `app/src/main/java/cl/automarca/buk/domain/Marca.kt`
- Create: `app/src/main/java/cl/automarca/buk/domain/Settings.kt`
- Create: `app/src/main/java/cl/automarca/buk/domain/Resultado.kt`

**Interfaces:**
- Consumes: nada
- Produces: `ZONA`, `Reloj.ahora(): ZonedDateTime`, `RelojSistema`, `MarkType`, `MarkRequest(tipo, programadaPara)`, `Settings(...)`, `Estado`, `Causa`, `MarkOutcome`, `Resultado`

Esta tarea no lleva tests: son tipos sin comportamiento. Se validan compilando y por su uso en Task 3.

- [ ] **Step 1: Escribir los cuatro archivos de dominio**

`domain/Zona.kt`:

```kotlin
package cl.automarca.buk.domain

import java.time.ZoneId
import java.time.ZonedDateTime

val ZONA: ZoneId = ZoneId.of("America/Santiago")

fun interface Reloj {
    fun ahora(): ZonedDateTime
}

object RelojSistema : Reloj {
    override fun ahora(): ZonedDateTime = ZonedDateTime.now(ZONA)
}
```

`domain/Marca.kt`:

```kotlin
package cl.automarca.buk.domain

import java.time.ZonedDateTime

enum class MarkType(val viewId: String, val textoVisible: String) {
    ENTRADA("entrada", "Entrada"),
    SALIDA("salida", "Salida"),
}

data class MarkRequest(
    val tipo: MarkType,
    val programadaPara: ZonedDateTime,
)
```

`domain/Settings.kt`:

```kotlin
package cl.automarca.buk.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

data class Settings(
    val habilitado: Boolean = false,
    val modoEnsayo: Boolean = true,
    val horaEntrada: LocalTime = LocalTime.of(9, 0),
    val horaSalida: LocalTime = LocalTime.of(18, 0),
    val diasActivos: Set<DayOfWeek> = setOf(
        DayOfWeek.MONDAY,
        DayOfWeek.TUESDAY,
        DayOfWeek.WEDNESDAY,
        DayOfWeek.THURSDAY,
        DayOfWeek.FRIDAY,
    ),
    val pausadoHasta: LocalDate? = null,
)
```

`domain/Resultado.kt`:

```kotlin
package cl.automarca.buk.domain

enum class Estado { LAUNCH, AWAIT_SCREEN, LOCATE, TAP, VERIFY, DONE }

enum class Causa(val mensaje: String) {
    SERVICIO_NO_ACTIVO("El servicio de accesibilidad no está activo"),
    BUK_NO_ABRE("No se pudo abrir la app de Buk"),
    PANTALLA_NO_CARGA("La pantalla de Buk no terminó de cargar"),
    BOTON_NO_ENCONTRADO("No se encontró el botón en pantalla"),
    TAP_FALLIDO("El toque no se pudo despachar"),
}

enum class Resultado { EXITO, INDETERMINADO, FALLO }

sealed interface MarkOutcome {
    val resultado: Resultado
    val detalle: String

    data class Exito(val via: String) : MarkOutcome {
        override val resultado = Resultado.EXITO
        override val detalle = "Marca confirmada ($via)"
    }

    data class Ensayo(val x: Int, val y: Int) : MarkOutcome {
        override val resultado = Resultado.EXITO
        override val detalle = "Ensayo: botón detectado en ($x, $y), sin tocar"
    }

    data class Indeterminado(override val detalle: String) : MarkOutcome {
        override val resultado = Resultado.INDETERMINADO
    }

    data class Fallo(val estado: Estado, val causa: Causa) : MarkOutcome {
        override val resultado = Resultado.FALLO
        override val detalle = "${causa.mensaje} (estado $estado)"
    }
}
```

- [ ] **Step 2: Verificar que compila**

Run: `./gradlew :app:compileDebugKotlin`
Expected: BUILD SUCCESSFUL

- [ ] **Step 3: Commit**

```bash
git add -A && git commit -m "feat: tipos de dominio (marca, settings, resultado, zona)"
```

---

## Task 3: `MarkScheduler.proximaMarca` — el núcleo testeable

Esta es la tarea de mayor valor del plan: toda la lógica de calendario, y lo único que se puede verificar con certeza sin dispositivo.

**Files:**
- Create: `app/src/main/java/cl/automarca/buk/scheduler/MarkScheduler.kt`
- Test: `app/src/test/java/cl/automarca/buk/scheduler/MarkSchedulerTest.kt`

**Interfaces:**
- Consumes: `Reloj`, `Settings`, `MarkRequest`, `MarkType`, `ZONA` (Task 2)
- Produces: `MarkScheduler(reloj, gateway).proximaMarca(settings): MarkRequest?`

> `AlarmGateway` se introduce en Task 4. En esta tarea el constructor lo recibe pero `proximaMarca` no lo usa; declararlo ya evita cambiar la firma después.

- [ ] **Step 1: Escribir los tests que fallan**

`app/src/test/java/cl/automarca/buk/scheduler/MarkSchedulerTest.kt`:

```kotlin
package cl.automarca.buk.scheduler

import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Reloj
import cl.automarca.buk.domain.Settings
import cl.automarca.buk.domain.ZONA
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneOffset
import java.time.ZonedDateTime

class MarkSchedulerTest {

    private fun en(texto: String): Reloj =
        Reloj { ZonedDateTime.of(LocalDateTime.parse(texto), ZONA) }

    private fun scheduler(ahora: String) =
        MarkScheduler(en(ahora), AlarmGatewayFake())

    private val activo = Settings(habilitado = true)

    // 2026-11-16 es lunes; 2026-11-20 viernes; 2026-11-21 sábado; 2026-11-23 lunes.

    @Test
    fun `lunes temprano devuelve la entrada de hoy`() {
        val r = scheduler("2026-11-16T08:00").proximaMarca(activo)!!
        assertEquals(MarkType.ENTRADA, r.tipo)
        assertEquals(
            ZonedDateTime.of(LocalDate.of(2026, 11, 16), LocalTime.of(9, 0), ZONA),
            r.programadaPara,
        )
    }

    @Test
    fun `lunes despues de la entrada devuelve la salida de hoy`() {
        val r = scheduler("2026-11-16T09:30").proximaMarca(activo)!!
        assertEquals(MarkType.SALIDA, r.tipo)
        assertEquals(
            ZonedDateTime.of(LocalDate.of(2026, 11, 16), LocalTime.of(18, 0), ZONA),
            r.programadaPara,
        )
    }

    @Test
    fun `viernes en la noche salta el fin de semana`() {
        val r = scheduler("2026-11-20T18:30").proximaMarca(activo)!!
        assertEquals(MarkType.ENTRADA, r.tipo)
        assertEquals(LocalDate.of(2026, 11, 23), r.programadaPara.toLocalDate())
    }

    @Test
    fun `sabado devuelve la entrada del lunes`() {
        val r = scheduler("2026-11-21T12:00").proximaMarca(activo)!!
        assertEquals(MarkType.ENTRADA, r.tipo)
        assertEquals(LocalDate.of(2026, 11, 23), r.programadaPara.toLocalDate())
    }

    @Test
    fun `pausa salta los dias cubiertos inclusive`() {
        val s = activo.copy(pausadoHasta = LocalDate.of(2026, 11, 16))
        val r = scheduler("2026-11-16T08:00").proximaMarca(s)!!
        assertEquals(LocalDate.of(2026, 11, 17), r.programadaPara.toLocalDate())
    }

    @Test
    fun `deshabilitado no devuelve marca`() {
        assertNull(scheduler("2026-11-16T08:00").proximaMarca(Settings(habilitado = false)))
    }

    // Chile cambia a horario de verano el 2026-09-06: el viernes 4 está en -04:00
    // y el lunes 7 en -03:00. La marca debe conservar las 09:00 LOCALES.
    @Test
    fun `cruzar el cambio de hora conserva la hora local`() {
        val r = scheduler("2026-09-04T18:30").proximaMarca(activo)!!
        assertEquals(LocalDate.of(2026, 9, 7), r.programadaPara.toLocalDate())
        assertEquals(LocalTime.of(9, 0), r.programadaPara.toLocalTime())
        assertEquals(ZoneOffset.ofHours(-3), r.programadaPara.offset)
    }
}

class AlarmGatewayFake : AlarmGateway {
    val programadas = mutableListOf<cl.automarca.buk.domain.MarkRequest>()
    override fun programar(req: cl.automarca.buk.domain.MarkRequest) { programadas += req }
    override fun cancelarTodo() { programadas.clear() }
}
```

- [ ] **Step 2: Crear la interfaz `AlarmGateway` para que el test compile**

`app/src/main/java/cl/automarca/buk/scheduler/AlarmGateway.kt`:

```kotlin
package cl.automarca.buk.scheduler

import cl.automarca.buk.domain.MarkRequest

interface AlarmGateway {
    fun programar(req: MarkRequest)
    fun cancelarTodo()
}
```

- [ ] **Step 3: Ejecutar los tests y verificar que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests "cl.automarca.buk.scheduler.MarkSchedulerTest"`
Expected: FAIL — `Unresolved reference: MarkScheduler`

- [ ] **Step 4: Implementar `MarkScheduler.proximaMarca`**

`app/src/main/java/cl/automarca/buk/scheduler/MarkScheduler.kt`:

```kotlin
package cl.automarca.buk.scheduler

import cl.automarca.buk.domain.MarkRequest
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Reloj
import cl.automarca.buk.domain.Settings
import cl.automarca.buk.domain.ZONA
import java.time.LocalDate
import java.time.ZonedDateTime

class MarkScheduler(
    private val reloj: Reloj,
    private val gateway: AlarmGateway,
) {
    /**
     * Primera marca posterior a [Reloj.ahora] dentro de los próximos 14 días.
     * Función pura sobre (ahora, settings): es el núcleo testeable del sistema.
     */
    fun proximaMarca(settings: Settings): MarkRequest? {
        if (!settings.habilitado) return null
        if (settings.diasActivos.isEmpty()) return null

        val ahora = reloj.ahora()
        var fecha: LocalDate = ahora.toLocalDate()

        repeat(DIAS_HORIZONTE) {
            if (esDiaElegible(fecha, settings)) {
                candidatosDe(fecha, settings)
                    .firstOrNull { it.programadaPara.isAfter(ahora) }
                    ?.let { return it }
            }
            fecha = fecha.plusDays(1)
        }
        return null
    }

    fun programarSiguiente(settings: Settings) {
        gateway.cancelarTodo()
        proximaMarca(settings)?.let { gateway.programar(it) }
    }

    private fun esDiaElegible(fecha: LocalDate, s: Settings): Boolean {
        if (fecha.dayOfWeek !in s.diasActivos) return false
        val pausa = s.pausadoHasta
        return pausa == null || fecha.isAfter(pausa)
    }

    /** Candidatos del día, ordenados por hora. */
    private fun candidatosDe(fecha: LocalDate, s: Settings): List<MarkRequest> =
        listOf(
            MarkRequest(MarkType.ENTRADA, ZonedDateTime.of(fecha, s.horaEntrada, ZONA)),
            MarkRequest(MarkType.SALIDA, ZonedDateTime.of(fecha, s.horaSalida, ZONA)),
        ).sortedBy { it.programadaPara }

    private companion object {
        const val DIAS_HORIZONTE = 14
    }
}
```

- [ ] **Step 5: Ejecutar los tests y verificar que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests "cl.automarca.buk.scheduler.MarkSchedulerTest"`
Expected: PASS, 7 tests.

- [ ] **Step 6: Commit**

```bash
git add -A && git commit -m "feat: MarkScheduler.proximaMarca con cobertura de fin de semana, pausa y DST"
```

---

## Task 4: Alarmas reales y reprogramación

**Files:**
- Create: `app/src/main/java/cl/automarca/buk/scheduler/AlarmManagerGateway.kt`
- Create: `app/src/main/java/cl/automarca/buk/scheduler/AlarmReceiver.kt`
- Create: `app/src/main/java/cl/automarca/buk/scheduler/BootReceiver.kt`
- Modify: `app/src/main/AndroidManifest.xml` (registrar receivers)
- Test: `app/src/test/java/cl/automarca/buk/scheduler/ProgramarSiguienteTest.kt`

**Interfaces:**
- Consumes: `MarkScheduler`, `AlarmGateway`, `MarkRequest`, `MarkType`
- Produces: `AlarmManagerGateway(context)`, `AlarmReceiver` con `EXTRA_TIPO`, `AlarmReceiver.intentPara(context, MarkType)`

- [ ] **Step 1: Escribir el test que falla**

`app/src/test/java/cl/automarca/buk/scheduler/ProgramarSiguienteTest.kt`:

```kotlin
package cl.automarca.buk.scheduler

import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Reloj
import cl.automarca.buk.domain.Settings
import cl.automarca.buk.domain.ZONA
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZonedDateTime

class ProgramarSiguienteTest {

    @Test
    fun `programarSiguiente cancela lo anterior y programa una sola marca`() {
        val gateway = AlarmGatewayFake()
        gateway.programadas += cl.automarca.buk.domain.MarkRequest(
            MarkType.SALIDA,
            ZonedDateTime.of(LocalDateTime.parse("2026-11-10T18:00"), ZONA),
        )
        val reloj = Reloj { ZonedDateTime.of(LocalDateTime.parse("2026-11-16T08:00"), ZONA) }

        MarkScheduler(reloj, gateway).programarSiguiente(Settings(habilitado = true))

        assertEquals(1, gateway.programadas.size)
        assertEquals(MarkType.ENTRADA, gateway.programadas.single().tipo)
    }

    @Test
    fun `programarSiguiente deshabilitado deja todo cancelado`() {
        val gateway = AlarmGatewayFake()
        val reloj = Reloj { ZonedDateTime.of(LocalDateTime.parse("2026-11-16T08:00"), ZONA) }

        MarkScheduler(reloj, gateway).programarSiguiente(Settings(habilitado = false))

        assertTrue(gateway.programadas.isEmpty())
    }
}
```

- [ ] **Step 2: Ejecutar y verificar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "cl.automarca.buk.scheduler.ProgramarSiguienteTest"`
Expected: FAIL — `programarSiguiente` aún no cancela (o el test no compila si Task 3 no está).

> Si Task 3 ya dejó `programarSiguiente` implementado, estos tests pasan de inmediato. Es correcto: confirman el comportamiento y protegen contra regresiones. Anotar en el commit que pasaron sin cambio de implementación.

- [ ] **Step 3: Implementar `AlarmManagerGateway`**

`app/src/main/java/cl/automarca/buk/scheduler/AlarmManagerGateway.kt`:

```kotlin
package cl.automarca.buk.scheduler

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import cl.automarca.buk.domain.MarkRequest
import cl.automarca.buk.domain.MarkType

class AlarmManagerGateway(private val context: Context) : AlarmGateway {

    private val alarmManager =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    override fun programar(req: MarkRequest) {
        alarmManager.setExactAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            req.programadaPara.toInstant().toEpochMilli(),
            pendingIntent(req.tipo),
        )
    }

    override fun cancelarTodo() {
        MarkType.entries.forEach { alarmManager.cancel(pendingIntent(it)) }
    }

    private fun pendingIntent(tipo: MarkType): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            tipo.ordinal,
            AlarmReceiver.intentPara(context, tipo),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
}
```

- [ ] **Step 4: Implementar los receivers**

`app/src/main/java/cl/automarca/buk/scheduler/AlarmReceiver.kt`:

```kotlin
package cl.automarca.buk.scheduler

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import cl.automarca.buk.domain.MarkType

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val tipo = intent.getStringExtra(EXTRA_TIPO)
            ?.let { runCatching { MarkType.valueOf(it) }.getOrNull() }
            ?: return
        EjecucionCoordinator.obtener(context).disparar(tipo, esReintento = false)
    }

    companion object {
        const val EXTRA_TIPO = "tipo"
        const val ACTION = "cl.automarca.buk.MARCAR"

        fun intentPara(context: Context, tipo: MarkType): Intent =
            Intent(context, AlarmReceiver::class.java).apply {
                action = ACTION
                putExtra(EXTRA_TIPO, tipo.name)
            }
    }
}
```

`app/src/main/java/cl/automarca/buk/scheduler/BootReceiver.kt`:

```kotlin
package cl.automarca.buk.scheduler

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import cl.automarca.buk.data.SettingsRepositoryPrefs
import cl.automarca.buk.domain.RelojSistema

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val settings = SettingsRepositoryPrefs(context).cargar()
        MarkScheduler(RelojSistema, AlarmManagerGateway(context))
            .programarSiguiente(settings)
    }
}
```

> `EjecucionCoordinator` se implementa en Task 10 y `SettingsRepositoryPrefs` en Task 5. Para que esta tarea compile de forma aislada, crear primero esos dos archivos con la firma definitiva y cuerpo mínimo (`TODO()` no: usar un cuerpo vacío que no rompa). Si se ejecuta el plan en orden, implementar Task 5 antes que este paso y dejar `EjecucionCoordinator` como el stub descrito en el Step 5.

- [ ] **Step 5: Stub de `EjecucionCoordinator` para cerrar la compilación**

`app/src/main/java/cl/automarca/buk/scheduler/EjecucionCoordinator.kt` (se completa en Task 10):

```kotlin
package cl.automarca.buk.scheduler

import android.content.Context
import cl.automarca.buk.domain.MarkType

/** Puente entre la alarma y la capa de automatización. Se completa en Task 10. */
class EjecucionCoordinator private constructor(private val context: Context) {

    fun disparar(tipo: MarkType, esReintento: Boolean) {
        // Implementado en Task 10.
    }

    companion object {
        @Volatile private var instancia: EjecucionCoordinator? = null

        fun obtener(context: Context): EjecucionCoordinator =
            instancia ?: synchronized(this) {
                instancia ?: EjecucionCoordinator(context.applicationContext)
                    .also { instancia = it }
            }
    }
}
```

- [ ] **Step 6: Registrar los receivers en el manifest**

Agregar dentro de `<application>` en `app/src/main/AndroidManifest.xml`:

```xml
        <receiver
            android:name=".scheduler.AlarmReceiver"
            android:exported="false">
            <intent-filter>
                <action android:name="cl.automarca.buk.MARCAR" />
            </intent-filter>
        </receiver>

        <receiver
            android:name=".scheduler.BootReceiver"
            android:exported="true">
            <intent-filter>
                <action android:name="android.intent.action.BOOT_COMPLETED" />
            </intent-filter>
        </receiver>
```

- [ ] **Step 7: Ejecutar los tests y verificar que pasan**

Run: `./gradlew :app:testDebugUnitTest`
Expected: PASS, 9 tests.

- [ ] **Step 8: Commit**

```bash
git add -A && git commit -m "feat: alarmas exactas, AlarmReceiver y reprogramación tras reinicio"
```

---

## Task 5: Persistencia — Settings e historial

**Files:**
- Create: `app/src/main/java/cl/automarca/buk/data/SettingsRepository.kt`
- Create: `app/src/main/java/cl/automarca/buk/data/MarkLogEntry.kt`
- Create: `app/src/main/java/cl/automarca/buk/data/MarkLogDao.kt`
- Create: `app/src/main/java/cl/automarca/buk/data/AppDatabase.kt`
- Test: `app/src/test/java/cl/automarca/buk/data/SettingsCodecTest.kt`
- Test: `app/src/androidTest/java/cl/automarca/buk/data/MarkLogDaoTest.kt`

**Interfaces:**
- Consumes: `Settings`, `MarkType`, `Resultado` (Task 2)
- Produces: `SettingsRepository.cargar()/guardar(Settings)`, `SettingsRepositoryPrefs(context)`, `SettingsCodec.serializarDias/deserializarDias`, `MarkLogEntry`, `MarkLogDao.insertar/ultimas`, `AppDatabase.obtener(context)`

- [ ] **Step 1: Escribir el test del codec de días**

El único punto con lógica real en la persistencia es serializar `Set<DayOfWeek>`.

`app/src/test/java/cl/automarca/buk/data/SettingsCodecTest.kt`:

```kotlin
package cl.automarca.buk.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.DayOfWeek

class SettingsCodecTest {

    @Test
    fun `ida y vuelta conserva el conjunto`() {
        val dias = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
        assertEquals(dias, SettingsCodec.deserializarDias(SettingsCodec.serializarDias(dias)))
    }

    @Test
    fun `conjunto vacio ida y vuelta`() {
        assertEquals(emptySet<DayOfWeek>(), SettingsCodec.deserializarDias(SettingsCodec.serializarDias(emptySet())))
    }

    @Test
    fun `entrada corrupta se ignora sin lanzar`() {
        assertEquals(setOf(DayOfWeek.MONDAY), SettingsCodec.deserializarDias("1,basura,99"))
    }
}
```

- [ ] **Step 2: Ejecutar y verificar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "cl.automarca.buk.data.SettingsCodecTest"`
Expected: FAIL — `Unresolved reference: SettingsCodec`

- [ ] **Step 3: Implementar `SettingsRepository` y el codec**

`app/src/main/java/cl/automarca/buk/data/SettingsRepository.kt`:

```kotlin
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
        .getSharedPreferences("buk_auto_marca", Context.MODE_PRIVATE)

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

    private companion object {
        const val HABILITADO = "habilitado"
        const val ENSAYO = "modo_ensayo"
        const val ENTRADA = "hora_entrada"
        const val SALIDA = "hora_salida"
        const val DIAS = "dias_activos"
        const val PAUSA = "pausado_hasta"
    }
}
```

- [ ] **Step 4: Ejecutar el test del codec y verificar que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests "cl.automarca.buk.data.SettingsCodecTest"`
Expected: PASS, 3 tests.

- [ ] **Step 5: Implementar el historial con Room**

`app/src/main/java/cl/automarca/buk/data/MarkLogEntry.kt`:

```kotlin
package cl.automarca.buk.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Resultado

@Entity(tableName = "marcas")
data class MarkLogEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val epochMillis: Long,
    val tipo: MarkType,
    val modoEnsayo: Boolean,
    val resultado: Resultado,
    val detalle: String,
    val duracionMs: Long,
)
```

> Se guarda `epochMillis` (Long) en vez de `Instant` para no necesitar `TypeConverter`. Room convierte los enums a texto automáticamente.

`app/src/main/java/cl/automarca/buk/data/MarkLogDao.kt`:

```kotlin
package cl.automarca.buk.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MarkLogDao {
    @Insert
    suspend fun insertar(entry: MarkLogEntry): Long

    @Query("SELECT * FROM marcas ORDER BY epochMillis DESC LIMIT :limite")
    fun ultimas(limite: Int = 50): Flow<List<MarkLogEntry>>

    @Query("SELECT * FROM marcas ORDER BY epochMillis DESC LIMIT :limite")
    suspend fun ultimasAhora(limite: Int = 50): List<MarkLogEntry>
}
```

`app/src/main/java/cl/automarca/buk/data/AppDatabase.kt`:

```kotlin
package cl.automarca.buk.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [MarkLogEntry::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun marcas(): MarkLogDao

    companion object {
        @Volatile private var instancia: AppDatabase? = null

        fun obtener(context: Context): AppDatabase =
            instancia ?: synchronized(this) {
                instancia ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "buk_auto_marca.db",
                ).build().also { instancia = it }
            }
    }
}
```

- [ ] **Step 6: Test instrumentado del DAO (corre en el dispositivo real)**

`app/src/androidTest/java/cl/automarca/buk/data/MarkLogDaoTest.kt`:

```kotlin
package cl.automarca.buk.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Resultado
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MarkLogDaoTest {

    private lateinit var db: AppDatabase

    @Before fun abrir() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).build()
    }

    @After fun cerrar() = db.close()

    @Test fun devuelve_las_marcas_mas_recientes_primero() = runBlocking {
        val dao = db.marcas()
        dao.insertar(entrada(epochMillis = 1_000))
        dao.insertar(entrada(epochMillis = 3_000))
        dao.insertar(entrada(epochMillis = 2_000))

        val orden = dao.ultimasAhora().map { it.epochMillis }
        assertEquals(listOf(3_000L, 2_000L, 1_000L), orden)
    }

    private fun entrada(epochMillis: Long) = MarkLogEntry(
        epochMillis = epochMillis,
        tipo = MarkType.ENTRADA,
        modoEnsayo = true,
        resultado = Resultado.EXITO,
        detalle = "prueba",
        duracionMs = 10,
    )
}
```

- [ ] **Step 7: Ejecutar ambas suites**

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:connectedDebugAndroidTest    # requiere el OnePlus conectado
```

Expected: ambas PASS.

- [ ] **Step 8: Commit**

```bash
git add -A && git commit -m "feat: persistencia de settings (SharedPreferences) e historial (Room)"
```

---

## Task 6: Abstracciones del árbol de accesibilidad y `NodeFinder`

**Files:**
- Create: `app/src/main/java/cl/automarca/buk/automation/Arbol.kt`
- Create: `app/src/main/java/cl/automarca/buk/automation/Acciones.kt`
- Create: `app/src/main/java/cl/automarca/buk/automation/NodeFinder.kt`
- Test: `app/src/test/java/cl/automarca/buk/automation/NodeFinderTest.kt`

**Interfaces:**
- Consumes: nada de tareas previas
- Produces: `Bounds(left, top, right, bottom)` con `centroX`, `centroY`, `colapsado`; `NodeRef(viewId, texto, bounds, clickable, hijos)` con `recorrer()`; `TreeSource.snapshot(): NodeRef?`; `GestureDispatcher.tap(x, y): Boolean`; `NodeClicker.clickPorId(viewId): Boolean`; `AppLauncher.lanzar(): Boolean`; `NodeFinder(source).esperarPorId(viewId, timeoutMs)` y `.esperarPorTexto(texto, timeoutMs)`

- [ ] **Step 1: Escribir el test que falla**

`app/src/test/java/cl/automarca/buk/automation/NodeFinderTest.kt`:

```kotlin
package cl.automarca.buk.automation

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NodeFinderTest {

    /** Réplica del árbol real de Buk observado el 2026-11-18. */
    private val arbolBuk = NodeRef(
        viewId = "wrapper", texto = null, bounds = Bounds(0, 0, 1080, 2412), clickable = false,
        hijos = listOf(
            NodeRef(
                viewId = "pending-marks-container", texto = null,
                bounds = Bounds(0, 0, 0, 0), clickable = false,
                hijos = listOf(
                    NodeRef("entrada", "Entrada", Bounds(216, 822, 864, 1185), false),
                    NodeRef("salida", "Salida", Bounds(216, 1227, 864, 1590), false),
                ),
            ),
        ),
    )

    @Test
    fun `encuentra el nodo por id desnudo`() = runTest {
        val finder = NodeFinder(TreeSource { arbolBuk })
        val nodo = finder.esperarPorId("entrada", timeoutMs = 1_000)
        assertEquals(Bounds(216, 822, 864, 1185), nodo!!.bounds)
    }

    @Test
    fun `no encuentra el nodo si se pasa el id con prefijo de paquete`() = runTest {
        val finder = NodeFinder(TreeSource { arbolBuk })
        assertNull(finder.esperarPorId("cl.buk.asistencia.personal:id/entrada", timeoutMs = 1_000))
    }

    @Test
    fun `encuentra el nodo por texto visible`() = runTest {
        val finder = NodeFinder(TreeSource { arbolBuk })
        assertEquals("salida", finder.esperarPorTexto("Salida", timeoutMs = 1_000)!!.viewId)
    }

    @Test
    fun `reintenta hasta que el arbol aparece`() = runTest {
        var llamadas = 0
        val source = TreeSource { if (++llamadas < 3) null else arbolBuk }
        val nodo = NodeFinder(source).esperarPorId("entrada", timeoutMs = 5_000)
        assertEquals("entrada", nodo!!.viewId)
        assertEquals(3, llamadas)
    }

    @Test
    fun `devuelve null al agotar el timeout`() = runTest {
        val finder = NodeFinder(TreeSource { arbolBuk })
        assertNull(finder.esperarPorId("inexistente", timeoutMs = 1_000))
    }

    @Test
    fun `centro de bounds se calcula correctamente`() {
        assertEquals(540, Bounds(216, 822, 864, 1185).centroX)
        assertEquals(1003, Bounds(216, 822, 864, 1185).centroY)
    }

    @Test
    fun `bounds en cero se reconocen como colapsados`() {
        assertEquals(true, Bounds(0, 0, 0, 0).colapsado)
        assertEquals(false, Bounds(0, 0, 10, 10).colapsado)
    }
}
```

- [ ] **Step 2: Ejecutar y verificar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "cl.automarca.buk.automation.NodeFinderTest"`
Expected: FAIL — `Unresolved reference: NodeRef`

- [ ] **Step 3: Implementar `Arbol.kt`**

```kotlin
package cl.automarca.buk.automation

/** Rectángulo propio: `android.graphics.Rect` no existe en tests JVM. */
data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val centroX: Int get() = (left + right) / 2
    val centroY: Int get() = (top + bottom) / 2
    val colapsado: Boolean get() = left == 0 && top == 0 && right == 0 && bottom == 0
}

/** Instantánea inmutable de un nodo de accesibilidad. */
data class NodeRef(
    val viewId: String?,
    val texto: String?,
    val bounds: Bounds,
    val clickable: Boolean,
    val hijos: List<NodeRef> = emptyList(),
) {
    fun recorrer(): Sequence<NodeRef> = sequence {
        yield(this@NodeRef)
        hijos.forEach { yieldAll(it.recorrer()) }
    }
}

fun interface TreeSource {
    /** Árbol de la ventana activa, o null si no hay ninguna disponible. */
    fun snapshot(): NodeRef?
}
```

- [ ] **Step 4: Implementar `Acciones.kt`**

```kotlin
package cl.automarca.buk.automation

fun interface GestureDispatcher {
    suspend fun tap(x: Int, y: Int): Boolean
}

fun interface NodeClicker {
    /** `ACTION_CLICK` sobre el nodo vivo con ese id. Devuelve false si no aplica. */
    suspend fun clickPorId(viewId: String): Boolean
}

fun interface AppLauncher {
    fun lanzar(): Boolean
}
```

- [ ] **Step 5: Implementar `NodeFinder`**

```kotlin
package cl.automarca.buk.automation

import kotlinx.coroutines.delay

class NodeFinder(
    private val source: TreeSource,
    private val intervaloMs: Long = 300,
) {
    suspend fun esperarPorId(viewId: String, timeoutMs: Long): NodeRef? =
        esperar(timeoutMs) { nodo -> nodo.viewId == viewId }

    suspend fun esperarPorTexto(texto: String, timeoutMs: Long): NodeRef? =
        esperar(timeoutMs) { nodo -> nodo.texto == texto }

    private suspend fun esperar(timeoutMs: Long, criterio: (NodeRef) -> Boolean): NodeRef? {
        var transcurrido = 0L
        while (true) {
            source.snapshot()?.recorrer()?.firstOrNull(criterio)?.let { return it }
            if (transcurrido >= timeoutMs) return null
            delay(intervaloMs)
            transcurrido += intervaloMs
        }
    }
}
```

> `runTest` usa tiempo virtual: los `delay` no agregan duración real al test.

- [ ] **Step 6: Ejecutar los tests y verificar que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests "cl.automarca.buk.automation.NodeFinderTest"`
Expected: PASS, 7 tests.

- [ ] **Step 7: Commit**

```bash
git add -A && git commit -m "feat: abstracciones del arbol de accesibilidad y NodeFinder"
```

---

## Task 7: `Tapper` y `Verifier`

**Files:**
- Create: `app/src/main/java/cl/automarca/buk/automation/Tapper.kt`
- Create: `app/src/main/java/cl/automarca/buk/automation/Verifier.kt`
- Test: `app/src/test/java/cl/automarca/buk/automation/TapperTest.kt`
- Test: `app/src/test/java/cl/automarca/buk/automation/VerifierTest.kt`

**Interfaces:**
- Consumes: `NodeRef`, `Bounds`, `NodeClicker`, `GestureDispatcher` (Task 6)
- Produces: `TapResult` (`ClickNativo`, `Gesto(x, y)`, `Fallo(razon)`); `Tapper(clicker, gestos).tocar(nodo): TapResult`; `Verifier().evaluar(antes, despues): Boolean`

- [ ] **Step 1: Escribir los tests que fallan**

`app/src/test/java/cl/automarca/buk/automation/TapperTest.kt`:

```kotlin
package cl.automarca.buk.automation

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class TapperTest {

    private val boton = NodeRef("entrada", "Entrada", Bounds(216, 822, 864, 1185), clickable = false)

    @Test
    fun `usa ACTION_CLICK cuando el nodo lo acepta`() = runTest {
        var gestos = 0
        val tapper = Tapper(
            clicker = { true },
            gestos = { _, _ -> gestos++; true },
        )
        assertEquals(TapResult.ClickNativo, tapper.tocar(boton))
        assertEquals(0, gestos)
    }

    @Test
    fun `cae a gesto en el centro cuando ACTION_CLICK falla`() = runTest {
        val tapper = Tapper(clicker = { false }, gestos = { _, _ -> true })
        assertEquals(TapResult.Gesto(540, 1003), tapper.tocar(boton))
    }

    @Test
    fun `reporta fallo si el gesto no se despacha`() = runTest {
        val tapper = Tapper(clicker = { false }, gestos = { _, _ -> false })
        val r = tapper.tocar(boton)
        assertEquals(TapResult.Fallo("El gesto no fue despachado por el sistema"), r)
    }

    @Test
    fun `reporta fallo si el nodo no tiene id ni bounds utilizables`() = runTest {
        val tapper = Tapper(clicker = { false }, gestos = { _, _ -> true })
        val vacio = NodeRef(null, null, Bounds(0, 0, 0, 0), clickable = false)
        assertEquals(TapResult.Fallo("El nodo no tiene bounds utilizables"), tapper.tocar(vacio))
    }
}
```

`app/src/test/java/cl/automarca/buk/automation/VerifierTest.kt`:

```kotlin
package cl.automarca.buk.automation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VerifierTest {

    private fun arbol(boundsPendientes: Bounds, textoBoton: String = "Entrada") = NodeRef(
        "wrapper", null, Bounds(0, 0, 1080, 2412), false,
        hijos = listOf(
            NodeRef(
                "pending-marks-container", null, boundsPendientes, false,
                hijos = listOf(NodeRef("entrada", textoBoton, Bounds(216, 822, 864, 1185), false)),
            ),
        ),
    )

    @Test
    fun `criterio primario - el contenedor de pendientes deja de estar colapsado`() {
        val antes = arbol(Bounds(0, 0, 0, 0))
        val despues = arbol(Bounds(60, 400, 1020, 560))
        assertTrue(Verifier().evaluar(antes, despues))
    }

    @Test
    fun `sin cambios no confirma`() {
        val igual = arbol(Bounds(0, 0, 0, 0))
        assertFalse(Verifier().evaluar(igual, igual))
    }

    @Test
    fun `criterio secundario - cambio estructural del arbol confirma`() {
        val antes = arbol(Bounds(0, 0, 0, 0))
        val despues = arbol(Bounds(0, 0, 0, 0), textoBoton = "Marcando...")
        assertTrue(Verifier().evaluar(antes, despues))
    }

    @Test
    fun `arbol posterior nulo no confirma`() {
        assertFalse(Verifier().evaluar(arbol(Bounds(0, 0, 0, 0)), null))
    }
}
```

- [ ] **Step 2: Ejecutar y verificar que fallan**

Run: `./gradlew :app:testDebugUnitTest --tests "cl.automarca.buk.automation.TapperTest" --tests "cl.automarca.buk.automation.VerifierTest"`
Expected: FAIL — `Unresolved reference: Tapper`

- [ ] **Step 3: Implementar `Tapper`**

```kotlin
package cl.automarca.buk.automation

sealed interface TapResult {
    data object ClickNativo : TapResult
    data class Gesto(val x: Int, val y: Int) : TapResult
    data class Fallo(val razon: String) : TapResult
}

/**
 * Intenta ACTION_CLICK y cae a un gesto sintético.
 * En la app objetivo se espera que ACTION_CLICK falle siempre (ver spec §3.2);
 * el intento se mantiene por si Buk agrega semántica de botón.
 */
class Tapper(
    private val clicker: NodeClicker,
    private val gestos: GestureDispatcher,
) {
    suspend fun tocar(nodo: NodeRef): TapResult {
        val id = nodo.viewId
        if (id != null && clicker.clickPorId(id)) return TapResult.ClickNativo

        if (nodo.bounds.colapsado) return TapResult.Fallo("El nodo no tiene bounds utilizables")

        val x = nodo.bounds.centroX
        val y = nodo.bounds.centroY
        return if (gestos.tap(x, y)) TapResult.Gesto(x, y)
        else TapResult.Fallo("El gesto no fue despachado por el sistema")
    }
}
```

- [ ] **Step 4: Implementar `Verifier`**

```kotlin
package cl.automarca.buk.automation

/**
 * Confirma que el tap tuvo efecto comparando el árbol antes y después.
 *
 * Criterio primario: `pending-marks-container` deja de estar colapsado, lo que
 * indica una marca encolada. Es una HIPÓTESIS derivada del volcado del
 * 2026-11-18, a confirmar en la primera ejecución supervisada (Task 12).
 *
 * Criterio secundario: cualquier cambio estructural del árbol.
 */
class Verifier {

    fun evaluar(antes: NodeRef?, despues: NodeRef?): Boolean {
        if (despues == null) return false
        if (antes == null) return true

        val pendientesAntes = contenedorPendientes(antes)
        val pendientesDespues = contenedorPendientes(despues)
        if (pendientesAntes?.colapsado == true && pendientesDespues?.colapsado == false) {
            return true
        }
        return huella(antes) != huella(despues)
    }

    private fun contenedorPendientes(arbol: NodeRef): Bounds? =
        arbol.recorrer().firstOrNull { it.viewId == ID_PENDIENTES }?.bounds

    /** Firma estructural: ids, textos y bounds de todos los nodos. */
    private fun huella(arbol: NodeRef): String =
        arbol.recorrer().joinToString("|") { "${it.viewId}/${it.texto}/${it.bounds}" }

    private companion object {
        const val ID_PENDIENTES = "pending-marks-container"
    }
}
```

- [ ] **Step 5: Ejecutar los tests y verificar que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests "cl.automarca.buk.automation.TapperTest" --tests "cl.automarca.buk.automation.VerifierTest"`
Expected: PASS, 8 tests.

- [ ] **Step 6: Commit**

```bash
git add -A && git commit -m "feat: Tapper con fallback a gesto y Verifier post-tap"
```

---

## Task 8: `MarkRunner` — la máquina de estados

**Files:**
- Create: `app/src/main/java/cl/automarca/buk/automation/MarkRunner.kt`
- Test: `app/src/test/java/cl/automarca/buk/automation/MarkRunnerTest.kt`

**Interfaces:**
- Consumes: `AppLauncher`, `NodeFinder`, `Tapper`, `Verifier`, `TreeSource` (Tasks 6-7); `MarkRequest`, `MarkType`, `MarkOutcome`, `Estado`, `Causa` (Task 2)
- Produces: `MarkRunner(launcher, source, finder, tapper, verifier).ejecutar(req, ensayo): MarkOutcome`

- [ ] **Step 1: Escribir los tests que fallan**

`app/src/test/java/cl/automarca/buk/automation/MarkRunnerTest.kt`:

```kotlin
package cl.automarca.buk.automation

import cl.automarca.buk.domain.Causa
import cl.automarca.buk.domain.Estado
import cl.automarca.buk.domain.MarkOutcome
import cl.automarca.buk.domain.MarkRequest
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.ZONA
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZonedDateTime

class MarkRunnerTest {

    private val peticion = MarkRequest(
        MarkType.ENTRADA,
        ZonedDateTime.of(LocalDateTime.parse("2026-11-16T09:00"), ZONA),
    )

    private fun arbol(pendientes: Bounds) = NodeRef(
        "wrapper", null, Bounds(0, 0, 1080, 2412), false,
        hijos = listOf(
            NodeRef(
                "pending-marks-container", null, pendientes, false,
                hijos = listOf(NodeRef("entrada", "Entrada", Bounds(216, 822, 864, 1185), false)),
            ),
        ),
    )

    private val colapsado get() = arbol(Bounds(0, 0, 0, 0))
    private val expandido get() = arbol(Bounds(60, 400, 1020, 560))

    /**
     * El árbol cambia CUANDO ocurre el tap, no por número de llamada: así el
     * escenario modela la app real y los tests no dependen de cuántas veces
     * MarkRunner consulte el árbol.
     */
    private class Escenario(
        inicial: NodeRef?,
        val trasTap: NodeRef? = null,
        val lanza: Boolean = true,
        val tapOk: Boolean = true,
    ) {
        var actual: NodeRef? = inicial
        var taps = 0

        private val source = TreeSource { actual }

        fun runner(): MarkRunner {
            val tapper = Tapper(
                clicker = { false },
                gestos = { _, _ ->
                    taps++
                    if (tapOk && trasTap != null) actual = trasTap
                    tapOk
                },
            )
            return MarkRunner({ lanza }, source, NodeFinder(source), tapper, Verifier())
        }
    }

    @Test
    fun `exito cuando el contenedor de pendientes se expande tras el tap`() = runTest {
        val esc = Escenario(inicial = colapsado, trasTap = expandido)
        val outcome = esc.runner().ejecutar(peticion, ensayo = false)
        assertTrue("fue $outcome", outcome is MarkOutcome.Exito)
        assertEquals(1, esc.taps)
    }

    @Test
    fun `modo ensayo reporta coordenadas sin tocar`() = runTest {
        val esc = Escenario(inicial = colapsado, trasTap = expandido)
        val outcome = esc.runner().ejecutar(peticion, ensayo = true)
        assertEquals(MarkOutcome.Ensayo(540, 1003), outcome)
        assertEquals("el modo ensayo no debe despachar gestos", 0, esc.taps)
    }

    @Test
    fun `fallo si la app no abre`() = runTest {
        val esc = Escenario(inicial = colapsado, lanza = false)
        assertEquals(
            MarkOutcome.Fallo(Estado.LAUNCH, Causa.BUK_NO_ABRE),
            esc.runner().ejecutar(peticion, ensayo = false),
        )
    }

    @Test
    fun `fallo si la pantalla nunca carga`() = runTest {
        val esc = Escenario(inicial = null)
        assertEquals(
            MarkOutcome.Fallo(Estado.AWAIT_SCREEN, Causa.PANTALLA_NO_CARGA),
            esc.runner().ejecutar(peticion, ensayo = false),
        )
    }

    @Test
    fun `fallo si el boton no esta en el arbol`() = runTest {
        val sinBoton = NodeRef("wrapper", null, Bounds(0, 0, 1080, 2412), false)
        val esc = Escenario(inicial = sinBoton)
        assertEquals(
            MarkOutcome.Fallo(Estado.LOCATE, Causa.BOTON_NO_ENCONTRADO),
            esc.runner().ejecutar(peticion, ensayo = false),
        )
    }

    @Test
    fun `fallo si el gesto no se despacha`() = runTest {
        val esc = Escenario(inicial = colapsado, trasTap = expandido, tapOk = false)
        assertEquals(
            MarkOutcome.Fallo(Estado.TAP, Causa.TAP_FALLIDO),
            esc.runner().ejecutar(peticion, ensayo = false),
        )
    }

    @Test
    fun `indeterminado si el tap se despacha pero nada cambia`() = runTest {
        val esc = Escenario(inicial = colapsado, trasTap = null)
        val outcome = esc.runner().ejecutar(peticion, ensayo = false)
        assertTrue("fue $outcome", outcome is MarkOutcome.Indeterminado)
        assertEquals(1, esc.taps)
    }
}
```

- [ ] **Step 2: Ejecutar y verificar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "cl.automarca.buk.automation.MarkRunnerTest"`
Expected: FAIL — `Unresolved reference: MarkRunner`

- [ ] **Step 3: Implementar `MarkRunner`**

```kotlin
package cl.automarca.buk.automation

import cl.automarca.buk.domain.Causa
import cl.automarca.buk.domain.Estado
import cl.automarca.buk.domain.MarkOutcome
import cl.automarca.buk.domain.MarkRequest
import kotlinx.coroutines.delay

/**
 * Máquina de estados: LAUNCH → AWAIT_SCREEN → LOCATE → TAP → VERIFY → DONE.
 * Cada estado tiene su propio timeout y su propia causa de fallo.
 */
class MarkRunner(
    private val launcher: AppLauncher,
    private val source: TreeSource,
    private val finder: NodeFinder,
    private val tapper: Tapper,
    private val verifier: Verifier,
) {
    suspend fun ejecutar(req: MarkRequest, ensayo: Boolean): MarkOutcome {
        // LAUNCH
        if (!launcher.lanzar()) return MarkOutcome.Fallo(Estado.LAUNCH, Causa.BUK_NO_ABRE)

        // AWAIT_SCREEN
        finder.esperarPorId(ID_RAIZ, TIMEOUT_PANTALLA_MS)
            ?: return MarkOutcome.Fallo(Estado.AWAIT_SCREEN, Causa.PANTALLA_NO_CARGA)

        // LOCATE — por id desnudo, con respaldo por texto visible.
        val boton = finder.esperarPorId(req.tipo.viewId, TIMEOUT_BOTON_MS)
            ?: finder.esperarPorTexto(req.tipo.textoVisible, TIMEOUT_BOTON_MS)
            ?: return MarkOutcome.Fallo(Estado.LOCATE, Causa.BOTON_NO_ENCONTRADO)

        if (ensayo) return MarkOutcome.Ensayo(boton.bounds.centroX, boton.bounds.centroY)

        // TAP
        val antes = source.snapshot()
        val via = when (val r = tapper.tocar(boton)) {
            is TapResult.ClickNativo -> "ACTION_CLICK"
            is TapResult.Gesto -> "gesto en (${r.x}, ${r.y})"
            is TapResult.Fallo -> return MarkOutcome.Fallo(Estado.TAP, Causa.TAP_FALLIDO)
        }

        // VERIFY
        delay(ESPERA_VERIFICACION_MS)
        val despues = source.snapshot()
        return if (verifier.evaluar(antes, despues)) {
            MarkOutcome.Exito(via)
        } else {
            MarkOutcome.Indeterminado(
                "Se despachó el tap ($via) pero no se pudo confirmar el cambio en pantalla. " +
                    "Verifica manualmente en Buk.",
            )
        }
    }

    private companion object {
        const val ID_RAIZ = "wrapper"
        const val TIMEOUT_PANTALLA_MS = 15_000L
        const val TIMEOUT_BOTON_MS = 10_000L
        const val ESPERA_VERIFICACION_MS = 3_000L
    }
}
```

- [ ] **Step 4: Ejecutar los tests y verificar que pasan**

Run: `./gradlew :app:testDebugUnitTest --tests "cl.automarca.buk.automation.MarkRunnerTest"`
Expected: PASS, 7 tests.

- [ ] **Step 5: Commit**

```bash
git add -A && git commit -m "feat: MarkRunner con maquina de estados y modo ensayo"
```

---

## Task 9: `BukAccessibilityService` — los adaptadores reales

Esta tarea conecta las interfaces con el framework. No lleva tests unitarios: es un adaptador sin lógica propia, y se valida en hardware (Task 12).

**Files:**
- Create: `app/src/main/java/cl/automarca/buk/automation/BukAccessibilityService.kt`
- Create: `app/src/main/res/xml/accessibility_service_config.xml`
- Create: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/AndroidManifest.xml`

**Interfaces:**
- Consumes: `TreeSource`, `GestureDispatcher`, `NodeClicker`, `AppLauncher`, `NodeRef`, `Bounds`, `MarkRunner` (Tasks 6-8)
- Produces: `BukAccessibilityService.instancia`, `BukAccessibilityService.ejecutar(req, ensayo): MarkOutcome`

- [ ] **Step 1: Crear `strings.xml`**

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="app_name">Buk Auto Marca</string>
    <string name="accesibilidad_descripcion">
        Permite marcar entrada y salida en la app de Buk de forma automática,
        a los horarios que configures. Solo actúa sobre la app de Buk.
    </string>
</resources>
```

- [ ] **Step 2: Crear la configuración del servicio**

`app/src/main/res/xml/accessibility_service_config.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<accessibility-service xmlns:android="http://schemas.android.com/apk/res/android"
    android:accessibilityEventTypes="typeWindowStateChanged|typeWindowContentChanged"
    android:accessibilityFeedbackType="feedbackGeneric"
    android:accessibilityFlags="flagDefault|flagRetrieveInteractiveWindows|flagReportViewIds"
    android:canPerformGestures="true"
    android:canRetrieveWindowContent="true"
    android:description="@string/accesibilidad_descripcion"
    android:notificationTimeout="100"
    android:packageNames="cl.buk.asistencia.personal" />
```

> `flagReportViewIds` es obligatorio: sin él, `viewIdResourceName` llega `null` y la búsqueda por id nunca encuentra nada. `packageNames` acota el servicio a la app de Buk — no observa ninguna otra app.

- [ ] **Step 3: Implementar el servicio**

```kotlin
package cl.automarca.buk.automation

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import cl.automarca.buk.domain.MarkOutcome
import cl.automarca.buk.domain.MarkRequest
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine

class BukAccessibilityService : AccessibilityService() {

    override fun onServiceConnected() {
        super.onServiceConnected()
        instancia = this
    }

    override fun onDestroy() {
        instancia = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    suspend fun ejecutar(req: MarkRequest, ensayo: Boolean): MarkOutcome {
        val source = TreeSource { rootInActiveWindow?.let(::aNodeRef) }
        return MarkRunner(
            launcher = ::lanzarBuk,
            source = source,
            finder = NodeFinder(source),
            tapper = Tapper(clicker = ::clickPorId, gestos = ::tap),
            verifier = Verifier(),
        ).ejecutar(req, ensayo)
    }

    private fun lanzarBuk(): Boolean {
        val intent = packageManager.getLaunchIntentForPackage(PAQUETE_BUK) ?: return false
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        return runCatching { startActivity(intent) }.isSuccess
    }

    private suspend fun clickPorId(viewId: String): Boolean {
        val nodo = rootInActiveWindow
            ?.findAccessibilityNodeInfosByViewId(viewId)
            ?.firstOrNull()
            ?: return false
        return nodo.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private suspend fun tap(x: Int, y: Int): Boolean =
        suspendCancellableCoroutine { cont ->
            val trazo = GestureDescription.StrokeDescription(
                Path().apply { moveTo(x.toFloat(), y.toFloat()) },
                0L,
                DURACION_TAP_MS,
            )
            val gesto = GestureDescription.Builder().addStroke(trazo).build()
            val despachado = dispatchGesture(
                gesto,
                object : GestureResultCallback() {
                    override fun onCompleted(d: GestureDescription?) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onCancelled(d: GestureDescription?) {
                        if (cont.isActive) cont.resume(false)
                    }
                },
                null,
            )
            if (!despachado && cont.isActive) cont.resume(false)
        }

    /** Convierte el árbol vivo del framework en la instantánea inmutable de [NodeRef]. */
    private fun aNodeRef(nodo: AccessibilityNodeInfo): NodeRef {
        val rect = android.graphics.Rect().also { nodo.getBoundsInScreen(it) }
        val hijos = (0 until nodo.childCount).mapNotNull { i ->
            nodo.getChild(i)?.let(::aNodeRef)
        }
        return NodeRef(
            // Los ids de Buk son del DOM y llegan desnudos; los nativos llegan
            // como "paquete:id/nombre". Se conserva el valor tal cual.
            viewId = nodo.viewIdResourceName,
            texto = nodo.text?.toString(),
            bounds = Bounds(rect.left, rect.top, rect.right, rect.bottom),
            clickable = nodo.isClickable,
            hijos = hijos,
        )
    }

    companion object {
        const val PAQUETE_BUK = "cl.buk.asistencia.personal"
        private const val DURACION_TAP_MS = 60L

        @Volatile
        var instancia: BukAccessibilityService? = null
            private set
    }
}
```

- [ ] **Step 4: Registrar el servicio en el manifest**

Agregar dentro de `<application>`:

```xml
        <service
            android:name=".automation.BukAccessibilityService"
            android:exported="false"
            android:label="@string/app_name"
            android:permission="android.permission.BIND_ACCESSIBILITY_SERVICE">
            <intent-filter>
                <action android:name="android.accessibilityservice.AccessibilityService" />
            </intent-filter>
            <meta-data
                android:name="android.accessibilityservice"
                android:resource="@xml/accessibility_service_config" />
        </service>
```

Y cambiar `android:label="Buk Auto Marca"` en `<application>` por `android:label="@string/app_name"`.

- [ ] **Step 5: Compilar e instalar**

```bash
./gradlew :app:installDebug
adb shell settings put secure enabled_accessibility_services \
  cl.automarca.buk/cl.automarca.buk.automation.BukAccessibilityService
adb shell settings put secure accessibility_enabled 1
adb shell settings get secure enabled_accessibility_services
```

Expected: la última línea incluye `cl.automarca.buk/...BukAccessibilityService`.

- [ ] **Step 6: Commit**

```bash
git add -A && git commit -m "feat: BukAccessibilityService con dispatchGesture y snapshot del arbol"
```

---

## Task 10: Coordinador de ejecución, reintentos y notificaciones

**Files:**
- Create: `app/src/main/java/cl/automarca/buk/scheduler/PoliticaReintento.kt`
- Create: `app/src/main/java/cl/automarca/buk/notify/Notifier.kt`
- Modify: `app/src/main/java/cl/automarca/buk/scheduler/EjecucionCoordinator.kt` (reemplaza el stub de Task 4)
- Test: `app/src/test/java/cl/automarca/buk/scheduler/PoliticaReintentoTest.kt`

**Interfaces:**
- Consumes: `MarkOutcome`, `Resultado`, `MarkType`, `MarkRequest` (Task 2); `BukAccessibilityService.instancia` (Task 9); `MarkLogDao`, `AppDatabase`, `SettingsRepositoryPrefs` (Task 5); `MarkScheduler`, `AlarmManagerGateway` (Tasks 3-4)
- Produces: `PoliticaReintento.debeReintentar(outcome, esReintento): Boolean`, `Notifier(context).notificar(tipo, outcome)`, `EjecucionCoordinator.disparar(tipo, esReintento)`

- [ ] **Step 1: Escribir el test de la política de reintento**

`app/src/test/java/cl/automarca/buk/scheduler/PoliticaReintentoTest.kt`:

```kotlin
package cl.automarca.buk.scheduler

import cl.automarca.buk.domain.Causa
import cl.automarca.buk.domain.Estado
import cl.automarca.buk.domain.MarkOutcome
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PoliticaReintentoTest {

    private val fallo = MarkOutcome.Fallo(Estado.LOCATE, Causa.BOTON_NO_ENCONTRADO)

    @Test
    fun `un fallo en el primer intento se reintenta`() {
        assertTrue(PoliticaReintento.debeReintentar(fallo, esReintento = false))
    }

    @Test
    fun `un fallo en el reintento ya no se reintenta`() {
        assertFalse(PoliticaReintento.debeReintentar(fallo, esReintento = true))
    }

    @Test
    fun `indeterminado nunca se reintenta`() {
        val indet = MarkOutcome.Indeterminado("sin confirmar")
        assertFalse(PoliticaReintento.debeReintentar(indet, esReintento = false))
        assertFalse(PoliticaReintento.debeReintentar(indet, esReintento = true))
    }

    @Test
    fun `exito nunca se reintenta`() {
        assertFalse(PoliticaReintento.debeReintentar(MarkOutcome.Exito("gesto"), esReintento = false))
    }

    @Test
    fun `ensayo nunca se reintenta`() {
        assertFalse(PoliticaReintento.debeReintentar(MarkOutcome.Ensayo(540, 1003), esReintento = false))
    }
}
```

- [ ] **Step 2: Ejecutar y verificar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "cl.automarca.buk.scheduler.PoliticaReintentoTest"`
Expected: FAIL — `Unresolved reference: PoliticaReintento`

- [ ] **Step 3: Implementar la política**

```kotlin
package cl.automarca.buk.scheduler

import cl.automarca.buk.domain.MarkOutcome

/**
 * Sesgo explícito: ante la duda, no marcar.
 * Un INDETERMINADO jamás se reintenta — marcar dos veces es peor que no marcar.
 */
object PoliticaReintento {

    const val ESPERA_REINTENTO_MS = 2 * 60 * 1000L

    fun debeReintentar(outcome: MarkOutcome, esReintento: Boolean): Boolean =
        outcome is MarkOutcome.Fallo && !esReintento
}
```

- [ ] **Step 4: Ejecutar y verificar que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests "cl.automarca.buk.scheduler.PoliticaReintentoTest"`
Expected: PASS, 5 tests.

- [ ] **Step 5: Implementar `Notifier`**

```kotlin
package cl.automarca.buk.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationCompat
import cl.automarca.buk.domain.MarkOutcome
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.Resultado

class Notifier(private val context: Context) {

    private val manager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    init {
        listOf(
            NotificationChannel(CANAL_EXITO, "Marcas exitosas", NotificationManager.IMPORTANCE_LOW),
            NotificationChannel(CANAL_DUDA, "Marcas sin confirmar", NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(CANAL_FALLO, "Marcas fallidas", NotificationManager.IMPORTANCE_HIGH),
        ).forEach(manager::createNotificationChannel)
    }

    fun notificar(tipo: MarkType, outcome: MarkOutcome) {
        val canal = when (outcome.resultado) {
            Resultado.EXITO -> CANAL_EXITO
            Resultado.INDETERMINADO -> CANAL_DUDA
            Resultado.FALLO -> CANAL_FALLO
        }
        val titulo = when (outcome.resultado) {
            Resultado.EXITO -> "${tipo.textoVisible} marcada"
            Resultado.INDETERMINADO -> "${tipo.textoVisible}: sin confirmar"
            Resultado.FALLO -> "${tipo.textoVisible}: no se pudo marcar"
        }
        val notificacion = NotificationCompat.Builder(context, canal)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(titulo)
            .setContentText(outcome.detalle)
            .setStyle(NotificationCompat.BigTextStyle().bigText(outcome.detalle))
            .setAutoCancel(true)
            .build()
        manager.notify(tipo.ordinal, notificacion)
    }

    private companion object {
        const val CANAL_EXITO = "marcas_exito"
        const val CANAL_DUDA = "marcas_duda"
        const val CANAL_FALLO = "marcas_fallo"
    }
}
```

- [ ] **Step 6: Completar `EjecucionCoordinator` (reemplaza el stub de Task 4)**

```kotlin
package cl.automarca.buk.scheduler

import android.content.Context
import android.os.Handler
import android.os.Looper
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
import cl.automarca.buk.notify.Notifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Puente entre la alarma y la capa de automatización. */
class EjecucionCoordinator private constructor(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val settings = SettingsRepositoryPrefs(context)
    private val notifier by lazy { Notifier(context) }

    fun disparar(tipo: MarkType, esReintento: Boolean) {
        scope.launch {
            val config = settings.cargar()
            val inicio = System.currentTimeMillis()
            val peticion = MarkRequest(tipo, RelojSistema.ahora())

            val outcome = BukAccessibilityService.instancia
                ?.ejecutar(peticion, config.modoEnsayo)
                ?: MarkOutcome.Fallo(Estado.LAUNCH, Causa.SERVICIO_NO_ACTIVO)

            registrar(tipo, config.modoEnsayo, outcome, System.currentTimeMillis() - inicio)
            notifier.notificar(tipo, outcome)

            if (PoliticaReintento.debeReintentar(outcome, esReintento)) {
                Handler(Looper.getMainLooper()).postDelayed(
                    { disparar(tipo, esReintento = true) },
                    PoliticaReintento.ESPERA_REINTENTO_MS,
                )
            }

            // La siguiente marca se programa siempre, haya pasado lo que haya pasado.
            MarkScheduler(RelojSistema, AlarmManagerGateway(context))
                .programarSiguiente(config)
        }
    }

    private suspend fun registrar(
        tipo: MarkType,
        ensayo: Boolean,
        outcome: MarkOutcome,
        duracionMs: Long,
    ) {
        AppDatabase.obtener(context).marcas().insertar(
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

    companion object {
        @Volatile private var instancia: EjecucionCoordinator? = null

        fun obtener(context: Context): EjecucionCoordinator =
            instancia ?: synchronized(this) {
                instancia ?: EjecucionCoordinator(context.applicationContext)
                    .also { instancia = it }
            }
    }
}
```

- [ ] **Step 7: Ejecutar toda la suite**

Run: `./gradlew :app:testDebugUnitTest`
Expected: PASS, 39 tests.

- [ ] **Step 8: Commit**

```bash
git add -A && git commit -m "feat: coordinador de ejecucion, politica de reintento y notificaciones"
```

---

## Task 11: UI — checklist de permisos, configuración e historial

**Files:**
- Create: `app/src/main/java/cl/automarca/buk/ui/Permisos.kt`
- Create: `app/src/main/java/cl/automarca/buk/ui/MainViewModel.kt`
- Create: `app/src/main/java/cl/automarca/buk/ui/MainScreen.kt`
- Modify: `app/src/main/java/cl/automarca/buk/ui/MainActivity.kt`
- Test: `app/src/test/java/cl/automarca/buk/ui/EstadoPermisosTest.kt`

**Interfaces:**
- Consumes: `Settings`, `MarkType`, `MarkOutcome` (Task 2); `SettingsRepositoryPrefs`, `AppDatabase`, `MarkLogEntry` (Task 5); `EjecucionCoordinator` (Task 10); `MarkScheduler`, `AlarmManagerGateway` (Tasks 3-4)
- Produces: `EstadoPermisos(...)` con `todosConcedidos` y `faltantes`; `MainViewModel` (incluye `pausarHasta(LocalDate?)`, el mecanismo de feriados del spec §13); `MainScreen`

- [ ] **Step 1: Escribir el test del estado de permisos**

`app/src/test/java/cl/automarca/buk/ui/EstadoPermisosTest.kt`:

```kotlin
package cl.automarca.buk.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EstadoPermisosTest {

    private val todos = EstadoPermisos(
        accesibilidad = true,
        alarmaExacta = true,
        notificaciones = true,
        overlay = true,
        bateriaSinOptimizar = true,
    )

    @Test
    fun `con los cinco concedidos esta listo`() {
        assertTrue(todos.todosConcedidos)
        assertTrue(todos.faltantes.isEmpty())
    }

    @Test
    fun `lista los faltantes con nombre legible`() {
        val estado = todos.copy(accesibilidad = false, overlay = false)
        assertFalse(estado.todosConcedidos)
        assertEquals(
            listOf("Servicio de accesibilidad", "Mostrar sobre otras apps"),
            estado.faltantes,
        )
    }
}
```

- [ ] **Step 2: Ejecutar y verificar que falla**

Run: `./gradlew :app:testDebugUnitTest --tests "cl.automarca.buk.ui.EstadoPermisosTest"`
Expected: FAIL — `Unresolved reference: EstadoPermisos`

- [ ] **Step 3: Implementar `Permisos.kt`**

```kotlin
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
```

> `BukAccessibilityService.instancia != null` detecta el servicio *vivo*, que es lo que realmente importa: puede estar habilitado en Ajustes y haber sido matado por el sistema.

- [ ] **Step 4: Ejecutar y verificar que pasa**

Run: `./gradlew :app:testDebugUnitTest --tests "cl.automarca.buk.ui.EstadoPermisosTest"`
Expected: PASS, 2 tests.

- [ ] **Step 5: Implementar `MainViewModel`**

```kotlin
package cl.automarca.buk.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cl.automarca.buk.data.AppDatabase
import cl.automarca.buk.data.MarkLogEntry
import cl.automarca.buk.data.SettingsRepositoryPrefs
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.RelojSistema
import cl.automarca.buk.domain.Settings
import cl.automarca.buk.scheduler.AlarmManagerGateway
import cl.automarca.buk.scheduler.EjecucionCoordinator
import cl.automarca.buk.scheduler.MarkScheduler
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val repo = SettingsRepositoryPrefs(app)

    private val _settings = MutableStateFlow(repo.cargar())
    val settings: StateFlow<Settings> = _settings.asStateFlow()

    private val _permisos = MutableStateFlow(EstadoPermisos.leer(app))
    val permisos: StateFlow<EstadoPermisos> = _permisos.asStateFlow()

    val historial: StateFlow<List<MarkLogEntry>> =
        AppDatabase.obtener(app).marcas().ultimas()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun refrescarPermisos() {
        _permisos.value = EstadoPermisos.leer(getApplication())
    }

    fun actualizar(nuevos: Settings) {
        _settings.value = nuevos
        repo.guardar(nuevos)
        MarkScheduler(RelojSistema, AlarmManagerGateway(getApplication()))
            .programarSiguiente(nuevos)
    }

    /**
     * Pausa hasta el final de [fecha] inclusive, o reanuda si es null.
     * Es el mecanismo del spec §13 para feriados, sin integrar un calendario.
     */
    fun pausarHasta(fecha: LocalDate?) {
        actualizar(_settings.value.copy(pausadoHasta = fecha))
    }

    fun ejecutarAhora(tipo: MarkType) {
        viewModelScope.launch {
            EjecucionCoordinator.obtener(getApplication()).disparar(tipo, esReintento = true)
        }
    }

    /** Próxima marca programada, para mostrarla en pantalla. */
    fun proximaMarca() =
        MarkScheduler(RelojSistema, AlarmManagerGateway(getApplication()))
            .proximaMarca(_settings.value)
}
```

> `ejecutarAhora` pasa `esReintento = true` deliberadamente: un disparo manual no debe encadenar reintentos automáticos.

- [ ] **Step 6: Implementar `MainScreen` y conectar `MainActivity`**

`app/src/main/java/cl/automarca/buk/ui/MainScreen.kt`:

```kotlin
package cl.automarca.buk.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cl.automarca.buk.data.MarkLogEntry
import cl.automarca.buk.domain.MarkType
import cl.automarca.buk.domain.ZONA
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
fun MainScreen(vm: MainViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val permisos by vm.permisos.collectAsStateWithLifecycle()
    val historial by vm.historial.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card(Modifier.padding(4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("Permisos", style = MaterialTheme.typography.titleMedium)
                    if (permisos.todosConcedidos) {
                        Text("Todo listo.")
                    } else {
                        Text("Faltan: ${permisos.faltantes.joinToString(", ")}")
                    }
                    Button(onClick = vm::refrescarPermisos) { Text("Revisar de nuevo") }
                }
            }
        }

        item {
            Card(Modifier.padding(4.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Fila("Automatización activa", settings.habilitado) {
                        vm.actualizar(settings.copy(habilitado = it))
                    }
                    Fila("Modo ensayo (no marca de verdad)", settings.modoEnsayo) {
                        vm.actualizar(settings.copy(modoEnsayo = it))
                    }
                    Text("Entrada: ${settings.horaEntrada} · Salida: ${settings.horaSalida}")
                    val proxima = vm.proximaMarca()
                    Text(
                        if (proxima == null) "Sin marcas programadas"
                        else "Próxima: ${proxima.tipo.textoVisible} el ${proxima.programadaPara.toLocalDate()} a las ${proxima.programadaPara.toLocalTime()}",
                    )

                    val pausa = settings.pausadoHasta
                    if (pausa == null) {
                        Button(onClick = { vm.pausarHasta(LocalDate.now(ZONA)) }) {
                            Text("Pausar hoy (feriado)")
                        }
                    } else {
                        Text("Pausado hasta el $pausa inclusive")
                        Button(onClick = { vm.pausarHasta(null) }) { Text("Reanudar") }
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { vm.ejecutarAhora(MarkType.ENTRADA) }) { Text("Entrada ahora") }
                Button(onClick = { vm.ejecutarAhora(MarkType.SALIDA) }) { Text("Salida ahora") }
            }
        }

        item { Text("Historial", style = MaterialTheme.typography.titleMedium) }

        items(historial) { entrada ->
            FilaHistorial(entrada)
            HorizontalDivider()
        }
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
        Text("$cuando · ${e.tipo.textoVisible} · ${e.resultado}" + if (e.modoEnsayo) " (ensayo)" else "")
        Text(e.detalle, style = MaterialTheme.typography.bodySmall)
    }
}
```

`MainActivity.kt` (reemplazo completo):

```kotlin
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
                    MainScreen(vm)
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // El estado de accesibilidad puede cambiar mientras el usuario está en Ajustes.
    }
}
```

- [ ] **Step 7: Compilar, instalar y verificar la pantalla**

```bash
./gradlew :app:testDebugUnitTest
./gradlew :app:installDebug
adb shell am start -n cl.automarca.buk/.ui.MainActivity
```

Expected: tests PASS (41); la app muestra el checklist de permisos, los switches y el historial vacío.

- [ ] **Step 8: Commit**

```bash
git add -A && git commit -m "feat: UI con checklist de permisos, configuracion e historial"
```

---

## Task 12: Validación en hardware y documentación de setup

Esta tarea no agrega código de producción: cierra el ciclo con la evidencia real y resuelve la incógnita del spec §12.

**Files:**
- Create: `README.md`
- Create: `docs/SETUP.md`

**Interfaces:**
- Consumes: la app completa (Tasks 1-11)
- Produces: evidencia de funcionamiento; respuesta documentada sobre el diálogo de confirmación

- [ ] **Step 1: Conceder los cinco permisos**

```bash
PKG=cl.automarca.buk
SVC=$PKG/$PKG.automation.BukAccessibilityService
adb shell appops set $PKG ACCESS_RESTRICTED_SETTINGS allow
adb shell settings put secure enabled_accessibility_services $SVC
adb shell settings put secure accessibility_enabled 1
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb shell dumpsys deviceidle whitelist +$PKG
```

Verificar en la app que el checklist muestra "Todo listo".

- [ ] **Step 2: Ejecutar en MODO ENSAYO y capturar el resultado**

Con `modoEnsayo = true`, pulsar "Entrada ahora". Observar el teléfono.

Expected: Buk se abre, la app vuelve al frente, y la notificación dice
`Ensayo: botón detectado en (540, 1003), sin tocar`.

Si las coordenadas no son `(540, 1003)`, anotar las reales: significa que el layout de Buk
cambió respecto al volcado del 2026-11-18, y el dato sirve para el registro del README.

> **Este paso NO genera ninguna marca en Buk.** Es seguro repetirlo cuantas veces haga falta.

- [ ] **Step 3: Diagnóstico si el ensayo falla**

Si la notificación reporta `BOTON_NO_ENCONTRADO`, volcar el árbol real y comparar con el spec §3:

```bash
adb shell uiautomator dump /sdcard/ui.xml && adb pull /sdcard/ui.xml /tmp/ui.xml
grep -o 'resource-id="[^"]*"' /tmp/ui.xml | sort -u
```

Si los ids ya no son `entrada` / `salida`, actualizar `MarkType` en `domain/Marca.kt` con los
nuevos valores y repetir el Step 2. Si el id desapareció pero el texto sigue, el respaldo por
texto de `MarkRunner` debería haberlo cubierto — revisar por qué no.

- [ ] **Step 4: Primera ejecución REAL supervisada**

**Este paso genera una marca de asistencia real.** Hacerlo en un momento en que esa marca sea
legítima, con el teléfono a la vista.

Desactivar `modoEnsayo` en la app, pulsar "Entrada ahora", y observar la pantalla de Buk.
Registrar dos cosas:

1. **¿Apareció un diálogo de confirmación tras el tap?** Si sí, volcar su árbol
   (`adb shell uiautomator dump`) y agregar un estado `CONFIRM` a `MarkRunner` entre `TAP` y
   `VERIFY`, con la misma estructura de `esperarPorId` + `tocar`. El spec §12 ya contempla este
   caso sin cambios estructurales.
2. **¿Qué resultado notificó la app?** Si fue `EXITO`, el criterio primario del `Verifier`
   (`pending-marks-container` expandido) quedó confirmado. Si fue `INDETERMINADO` pero la marca
   sí quedó registrada en Buk, el criterio primario es falso: documentarlo y dejar el criterio
   secundario como único mecanismo.

- [ ] **Step 5: Validar el agendamiento de extremo a extremo**

Configurar la hora de entrada 3 minutos en el futuro, activar la automatización, bloquear la
pantalla y dejar el teléfono quieto.

Expected: a la hora configurada el teléfono despierta, Buk se abre, se marca y llega la
notificación. Si no ocurre, el culpable casi siempre es la gestión de batería de OxygenOS:
revisar Ajustes → Batería → Uso de batería de apps → Buk Auto Marca → "Permitir actividad en
segundo plano".

- [ ] **Step 6: Validar que las alarmas sobreviven un reinicio**

Con la automatización activa, anotar la próxima marca que muestra la pantalla, reiniciar el
teléfono y volver a abrir la app sin tocar nada más.

```bash
adb reboot
# esperar a que arranque
adb wait-for-device shell am start -n cl.automarca.buk/.ui.MainActivity
adb shell dumpsys alarm | grep -A3 cl.automarca.buk
```

Expected: `dumpsys alarm` lista una alarma pendiente del paquete y la pantalla muestra la misma
próxima marca de antes del reinicio. Esto cubre el criterio de aceptación 3 del spec.

Si no hay alarma, el `BootReceiver` no se ejecutó: en OxygenOS verificar que la app tenga
permitido el inicio automático (Ajustes → Apps → Buk Auto Marca → Inicio automático).

- [ ] **Step 7: Escribir `README.md` y `docs/SETUP.md`**

`README.md` debe contener: qué hace la app, el dispositivo y versión de Buk contra los que se
verificó, el resultado real de los Steps 2 y 4 (coordenadas detectadas, si hubo diálogo de
confirmación, si el criterio primario de verificación se confirmó), y la advertencia de que las
marcas alimentan nómina y la app no simula ubicación.

`docs/SETUP.md` debe contener los cinco permisos con sus pasos manuales en OxygenOS y el bloque
de comandos `adb` del Step 1.

- [ ] **Step 8: Commit final**

```bash
git add -A
git commit -m "docs: README y guia de setup con los resultados de la validacion en hardware"
```

---

## Resumen de cobertura de tests

| Componente | Tests | Dónde |
|---|---|---|
| `MarkScheduler.proximaMarca` | 7 | JVM |
| `MarkScheduler.programarSiguiente` | 2 | JVM |
| `SettingsCodec` | 3 | JVM |
| `NodeFinder` + `Bounds` | 7 | JVM |
| `Tapper` | 4 | JVM |
| `Verifier` | 4 | JVM |
| `MarkRunner` | 7 | JVM |
| `PoliticaReintento` | 5 | JVM |
| `EstadoPermisos` | 2 | JVM |
| `MarkLogDao` | 1 | Dispositivo |
| **Total** | **42** | |

Sin tests: `BukAccessibilityService`, `AlarmManagerGateway`, los receivers y la UI Compose — son
adaptadores del framework sin lógica propia. Se validan en Task 12 sobre hardware real.
