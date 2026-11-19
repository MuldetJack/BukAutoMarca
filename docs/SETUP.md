# Setup — Buk Auto Marca

Procedimiento para instalar y dejar operando la app en un teléfono. Pensado para
seguirse sin adivinar nada. Probado en un **OnePlus CPH2409, Android 14 (ColorOS)**;
donde algo es específico de ese fabricante se dice explícitamente.

Antes de empezar: las marcas de esta app alimentan nómina. No actives el modo real
(§5) hasta haber corrido el ensayo y entender qué va a tocar.

---

## 0. Requisitos

- El teléfono objetivo, con **Buk Asistencia Colaborador** (`cl.buk.asistencia.personal`)
  instalada y con sesión iniciada (la app no maneja credenciales: si Buk pide login al
  abrir, la automatización no sabe qué hacer con eso y fallará con
  `BOTON_NO_ENCONTRADO`).
- Android Studio o el `gradlew` de este proyecto, para compilar.
- Para la primera instalación: cable USB y `adb` habilitado (depuración USB activa en
  el teléfono). Para instalaciones posteriores sobre la misma firma, ni siquiera eso es
  estrictamente necesario, pero es la vía más simple.

---

## 1. Compilar e instalar

```bash
cd buk-auto-marca
./gradlew assembleDebug
./gradlew installDebug
```

Si el teléfono ya tenía una versión anterior instalada **con la misma firma de
build**, esto es una actualización in-place: en el equipo de referencia, el servicio de
accesibilidad **siguió habilitado y bound** después de actualizar así. No se puede dar
por sentado que esto se cumpla en todo ROM/fabricante, pero no asuman lo contrario sin
comprobarlo primero — "actualizar siempre desactiva el servicio de accesibilidad" no es
cierto aquí.

`versionName` quedó fijo en `0.1.0` durante todo el desarrollo. Si instalan varios
builds distintos durante pruebas, `adb shell dumpsys package cl.automarca.buk | grep
versionName` **no les va a decir cuál está instalado**. Para distinguir builds, usen el
hash de commit o el SHA-256 del APK, no `versionName`.

---

## 2. Conceder permisos — la parte que de verdad importa

### Por qué esto no se puede hacer por `adb`

El diseño original documentaba atajos de `adb` para conceder accesibilidad sin pasar
por la UI de Ajustes. **Estos atajos existen documentados en otra parte del proyecto y
no funcionan en este equipo.** Verificado directamente:

```bash
# NO FUNCIONA en este equipo — SecurityException: falta WRITE_SECURE_SETTINGS
adb shell settings put secure enabled_accessibility_services $SVC

# NO FUNCIONA en este equipo — denegado: falta MANAGE_APP_OPS_MODES
adb shell appops set $PKG ACCESS_RESTRICTED_SETTINGS allow
```

Ambos fallan en un build `user`/release-keys de OnePlus/ColorOS: el shell de `adb` ahí
no tiene los permisos de sistema que esos comandos requieren. Son dos restricciones
**distintas** — el primero por `WRITE_SECURE_SETTINGS`, el segundo por
`MANAGE_APP_OPS_MODES` — así que no hay una única bandera que destrabe ambas.

**La vía real es la UI de Ajustes, a mano, en este orden.** La propia app tiene una
tarjeta de permisos en pantalla que detecta en vivo cuáles de los cinco faltan y, para
cada uno, un botón que abre la pantalla de Ajustes correspondiente — úsenla, es la
misma lista que sigue acá.

### 2.1 Servicio de accesibilidad — el paso que la gente se salta

1. Abran la app → tarjeta de permisos → **"Servicio de accesibilidad"** → botón
   **"Abrir ajustes"** (o manualmente: Ajustes → Accesibilidad → Apps instaladas).
2. Busquen **Buk Auto Marca** en la lista y entren.
3. **Si el interruptor para activarlo aparece atenuado / no responde al tocarlo**, esto
   es esperado en Android 13+ para una app instalada fuera de Play Store (*restricted
   settings*). El paso que casi todo el mundo se salta:
   - Vayan a **Ajustes → Apps → Buk Auto Marca**.
   - Toquen el menú **⋮** (arriba a la derecha).
   - Elijan **"Permitir ajustes restringidos" / "Allow restricted settings"**.
   - Vuelvan a Accesibilidad → Buk Auto Marca y actívenlo. Ahora el interruptor
     responde.
4. Confirmen que quedó activo volviendo a la app: la tarjeta de permisos se refresca
   sola al volver del primer plano (no hace falta tocar "Revisar de nuevo", aunque el
   botón también sirve).

Sin este permiso la app no puede hacer absolutamente nada: cualquier marca falla de
inmediato con `SERVICIO_NO_ACTIVO`.

### 2.2 Alarmas exactas

Botón **"Abrir ajustes"** en la fila correspondiente, o Ajustes → Apps → Buk Auto
Marca → Permisos → Alarmas y recordatorios → permitir.

El manifiesto declara `USE_EXACT_ALARM`, que es un permiso *normal* y se autoconcede en
la instalación — en la práctica, esta fila del checklist va a aparecer resuelta sola en
casi todos los casos. (Es sabido como código muerto en la UI: `canScheduleExactAlarms()`
devuelve `true` casi siempre con este permiso, así que esta fila rara vez bloquea nada
en la práctica — ver README §7.)

### 2.3 Notificaciones

Botón **"Pedir"** en la tarjeta — dispara el diálogo nativo de Android. Si lo rechazan
por error, botón **"Ajustes"** al lado, que lleva directo a la pantalla de
notificaciones de la app.

**Sin este permiso la app queda muda.** No es solo "no reciben avisos de éxito": tampoco
reciben el aviso cuando una marca **falla**. La garantía de "nunca en silencio" depende
por completo de que este permiso esté concedido — nada en el código fuerza esto, así
que no está de más repetirlo acá.

### 2.4 Mostrar sobre otras apps (`SYSTEM_ALERT_WINDOW`)

Botón **"Abrir ajustes"** en la tarjeta, o Ajustes → Apps → Buk Auto Marca → Permisos
avanzados → Mostrar sobre otras apps → permitir.

Este permiso no es decorativo: es lo que hace **legal** que la app abra Buk desde
background cuando dispara una alarma, y también es lo que habilita el arranque del
foreground service de la marca diferida tras un desbloqueo. Sin él, tanto la marca
programada como la marca diferida pierden su único camino para arrancar Buk sin que
haya una pantalla de la propia app en primer plano.

### 2.5 Batería sin optimizar / autoinicio (específico de ColorOS/OxygenOS)

Botón **"Abrir ajustes"** en la tarjeta para la exclusión de optimización de batería.
Adicionalmente, en ColorOS/OxygenOS conviene revisar a mano (la app no tiene botón para
esto, porque no hay una API estándar de Android para leerlo o pedirlo):

- Ajustes → Batería → uso de batería de Buk Auto Marca → sin restricciones.
- Ajustes de administrador de apps / "Inicio automático" → permitir que Buk Auto Marca
  se autoinicie.

Sin esto, el gestor de batería agresivo de estos fabricantes puede matar el proceso
entre alarmas. Si el proceso muere, la cadena de alarmas sigue viva en `AlarmManager`
(sobrevive a la muerte del proceso), pero si además el *sistema* las borra (reinicio,
actualización de la app, force-stop manual), hace falta que la app vuelva a abrirse una
vez, o que ocurra un reinicio/`MY_PACKAGE_REPLACED`, para que se reprogramen.

### 2.6 Confirmar que quedó todo listo

Vuelvan a la app. La tarjeta de permisos debe decir **"Todo listo."** Si falta algo,
sigue listado con su propio botón.

---

## 3. Modo ensayo antes que nada

La app arranca con `modoEnsayo = true` por defecto, deliberadamente: una instalación
nueva no puede generar marcas reales hasta que alguien lo desactive a mano.

Con los permisos de §2 concedidos:

1. En la pantalla principal, toquen **"Entrada ahora"** (o "Salida ahora").
2. Debe abrirse Buk, ejecutar hasta encontrar el botón, y **detenerse antes de
   tocarlo**. La fila de historial resultante dice algo como
   `Ensayo: botón detectado en (540, 1003), sin tocar`.
3. Revisen la notificación y la fila del historial. Un `EXITO` de ensayo confirma que
   el servicio de accesibilidad puede leer la pantalla de Buk y ubicar el botón
   correcto; no toca nada.

Si el ensayo falla, el `detalle` de la fila nombra la causa exacta
(`SERVICIO_NO_ACTIVO`, `BUK_NO_ABRE`, `PANTALLA_NO_CARGA`, `BOTON_NO_ENCONTRADO`,
`TAP_FALLIDO`) — no hay que adivinar, hay que leer esa línea.

**Antes de activar el modo real, prueben el ensayo con el teléfono bloqueado también.**
En el equipo de referencia esto falla siempre (`PANTALLA_NO_CARGA`, ~16 s) porque el
árbol de accesibilidad del WebView de Buk no se puebla detrás del keyguard — no es un
bug de esta app, es una limitación de leer contenido tras el keyguard. Si marcan a una
hora en que el teléfono suele estar bloqueado, lean el README §4 sobre la marca
diferida — y tengan presente que esa función **no está validada en hardware** al cierre
de esta rama.

---

## 4. Configurar horarios y días

En la tarjeta de configuración de la pantalla principal:

- Botones **"Entrada: HH:mm"** / **"Salida: HH:mm"** abren el selector de hora nativo de
  Android, **siempre en formato 24 horas** (fijo en el código, sin importar el ajuste
  del sistema). Esto es a propósito: en una prueba real, leer la hora en formato 12h
  desde la pantalla de bloqueo produjo una marca con 12 horas de error. Si ven un
  selector en AM/PM en algún punto, es un bug, no el comportamiento esperado.
- Chips **L M X J V S D** para los días activos. Por defecto lunes a viernes. Si quedan
  todos desmarcados, la pantalla lo advierte ("Sin días activos no se programará
  ninguna marca") pero lo permite — es reversible con un toque, no bloqueado.
- **"Pausar hoy"** / **"Pausar hasta…"** para saltarse un feriado o un rango de días
  (hasta 366 días desde hoy; más allá de eso el selector de fecha no deja avanzar,
  porque la cadena de alarmas no puede programarse tan lejos). "Reanudar" limpia la
  pausa.

Cualquier cambio en esta tarjeta pasa por el mismo camino que reprograma la cadena de
alarmas — no hace falta reiniciar la app ni el teléfono para que un cambio de horario
tome efecto.

---

## 5. Pasar a modo real

Switch **"Modo ensayo (no marca de verdad)"** → apagarlo.

Al desactivarlo aparece una confirmación explícita ("¿Marcar de verdad?") que no se pide
al volver a activarlo — pasar a real es la única acción de la pantalla que convierte una
app inofensiva en una que escribe asistencia real, así que es la única que se confirma.
Lean el texto del diálogo: la marca queda registrada en Buk y no se puede deshacer desde
esta app.

Una vez en real, la cadena de alarmas programadas dispara sola, sin intervención, a los
horarios configurados. Revisen el historial después de la primera marca real para
confirmar duración y resultado.

---

## 6. Qué revisar si algo no marca

1. **¿La tarjeta de permisos dice "Todo listo"?** Si no, empiecen ahí — es la causa más
   común.
2. **¿`settings.habilitado` está en `true`?** Es el switch "Automatización activa".
3. **¿Hay una pausa vigente?** La pantalla muestra "Pausado hasta el ... inclusive"
   solo mientras sigue vigente.
4. **¿El teléfono estaba bloqueado a la hora programada?** Revisen si la fila dice
   "Diferida: ..." — si la función de diferir está operando, la marca va a ejecutarse
   al desbloquear, dentro de la próxima hora desde que se detectó el bloqueo.
5. **Lean el `detalle` de la fila del historial, siempre**, no solo si dice "éxito" o
   "fallo": varias filas (abstenciones, diferidas) reusan los mismos tres resultados
   internos y el texto es lo único que dice la verdad completa.
6. **¿Hubo una actualización, un reinicio, o un force-stop reciente?** Abran la app una
   vez — `MainViewModel` reprograma la cadena al iniciar, que es el único camino que
   cubre un force-stop (no emite ningún broadcast que la app pueda escuchar).

---

## 7. Lo que este procedimiento NO cubre

- Instalación en un equipo con restricciones de fabricante más agresivas que ColorOS
  (MIUI, EMUI, etc.) — los pasos de batería/autoinicio de §2.5 van a diferir en nombre y
  ubicación, aunque la idea ("excluir de la gestión agresiva de batería") es la misma.
- Qué hacer si Buk cambia el DOM de su pantalla de marcaje (renombra `entrada`, `salida`,
  `wrapper` o `pending-marks-container`). La app lo detecta y falla con
  `BOTON_NO_ENCONTRADO` en vez de fallar en silencio, pero recuperarse de eso es un
  cambio de código, no de configuración.
