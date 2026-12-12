---
name: build-y-tests
description: >-
  Compilar módulos y ejecutar tests en la VM de We Listen! usando el JDK, Android SDK y
  Gradle locales con memoria contenida y proxy preconfigurado. Usar siempre antes de
  correr compilaciones, tests unitarios/Robolectric o verificar que una rama está en verde
  antes de merge.
---

# Build y tests en la VM de We Listen!

## 1. Entorno real de la VM

En esta VM `java` y `adb` no están en el `PATH` por defecto. Las herramientas viven en `/home/hatch/workspace/we-listen/tools/`:

- **JDK local**: `/home/hatch/workspace/we-listen/tools/jdk-17.0.21.1+2`
- **Android SDK**: `/home/hatch/workspace/we-listen/tools/android-sdk` (incluye `platforms/android-35`, `build-tools/35.0.1`, `platform-tools`, `cmdline-tools`)
- **Gradle local**: `/home/hatch/workspace/we-listen/tools/gradle-8.13/bin/gradle`
- **Proxy de salida**: ya configurado en `~/.gradle/gradle.properties` (`hatch-egress-proxy:3128`) y en `/etc/environment`. **No sobreescribir `~/.gradle/gradle.properties` ni copiar credenciales al repositorio.**

### Paso previo en cada worktree

`local.properties` está ignorado por git; cada worktree necesita el suyo para compilar `:app`:

```bash
printf 'sdk.dir=/home/hatch/workspace/we-listen/tools/android-sdk\n' > local.properties
```

Exportar el entorno en la misma línea de comando (las sesiones de shell no persisten):

```bash
export JAVA_HOME=/home/hatch/workspace/we-listen/tools/jdk-17.0.21.1+2
export ANDROID_HOME=/home/hatch/workspace/we-listen/tools/android-sdk
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:/home/hatch/workspace/we-listen/tools/gradle-8.13/bin:$PATH"
```

## 2. Gestión de RAM (crítico)

La VM tiene **~7.8 GiB de RAM total** y suelen correr varias sesiones/worktrees en paralelo.
El `gradle.properties` del repo define `org.gradle.jvmargs=-Xmx4g` y `org.gradle.workers.max=4`, lo que provoca OOM si se levantan 2 daemons a la vez.

Reglas obligatorias al invocar Gradle:
1. Usar `gradle` local (o `./gradlew`) con **`--no-daemon`** y **`--max-workers=2`**.
2. Reducir heap por invocación con `-Dorg.gradle.jvmargs="-Xmx1536m -XX:MaxMetaspaceSize=512m"` (hasta `-Xmx2g` solo para `:app:assembleDebug` si hace falta).
3. Si en algún momento quedó un daemon colgado, pararlo con `gradle --stop`.
4. Verificar RAM disponible antes de builds pesados de `:app` con `free -h`.

Plantilla recomendada:

```bash
JAVA_HOME=/home/hatch/workspace/we-listen/tools/jdk-17.0.21.1+2 \
ANDROID_HOME=/home/hatch/workspace/we-listen/tools/android-sdk \
/home/hatch/workspace/we-listen/tools/gradle-8.13/bin/gradle \
  --no-daemon --max-workers=2 \
  -Dorg.gradle.jvmargs="-Xmx1536m -XX:MaxMetaspaceSize=512m" \
  <tarea>
```

> **Nota sobre toolchain Kotlin JVM**: `:local-room` y `:shared-core` declaran `jvmToolchain(21)` con `jvmTarget = JVM_11`. Con el proxy activo, Foojay puede descargar JDK 21 a `~/.gradle/jdks` la primera vez. Si se requiere correr completamente offline con el JDK 17 local, verificar primero si `~/.gradle/jdks` ya tiene JDK 21 cacheado antes de tocar `build.gradle.kts`.

## 3. Comandos por módulo

| Módulo | Qué valida | Tarea Gradle |
| :--- | :--- | :--- |
| `:local-room` | Lógica JVM pura (modelos, protocolo, estado, NTP, transporte) | `:local-room:test` |
| `:shared-core` | Modelos y utilidades upstream sin regresiones | `:shared-core:test` |
| `:app` (unit + Robolectric) | Adaptadores Android, Room, ViewModels, poda | `:app:testDebugUnitTest` |
| `:app` (APK debug) | Compilación completa, recursos, KSP (Hilt + Room), R | `:app:assembleDebug` |
| `:app` (lint) | Reglas Android/Compose (`abortOnError = true`) | `:app:lintDebug` |

- Para correr un solo test rápido en `:local-room`:
  `:local-room:test --tests "app.welisten.localroom.clock.ClockSynchronizerTest"`
- Para correr un solo test en `:app`:
  `:app:testDebugUnitTest --tests "app.welisten.localroom.*"`
- **No compilar `:desktop`** (módulo congelado fuera de alcance).

## 4. Qué significa "verde" antes de merge a `main`

1. Todas las tareas requeridas por el criterio de "listo" de la fase en `docs/PLAN-FASES.md` pasan con **0 fallos** (sin tests deshabilitados ni `@Ignore` nuevos).
2. Si se tocó `:local-room`: `:local-room:test` en verde.
3. Si se tocó `:app` o dependencias: `:app:assembleDebug`, `:app:testDebugUnitTest` y `:shared-core:test` en verde.
4. Ningún archivo temporal (`local.properties`, logs, dumps) en `git status`.
5. Muse ha verificado los comandos y Manuel recibió aviso previo antes de tocar `main`.

## 5. Errores a evitar

- **Lanzar `./gradlew` sin `--no-daemon` ni límite de `-Xmx`**: dispara un daemon de 4 GB y mata procesos de otros agentes en paralelo por OOM.
- **Asumir que `local.properties` existe en un worktree nuevo**: fallará con `SDK location not found`.
- **Commitear `local.properties` o editar `~/.gradle/gradle.properties`**: `local.properties` es local a la máquina y `~/.gradle/gradle.properties` contiene credenciales de proxy.
- **Usar `buildToolsVersion` inexistente**: en la VM está instalado `build-tools/35.0.1` y `platforms/android-35`; revisar si AGP intenta descargar `35.0.0` al primer build.
- **Compilar `:desktop` o correr `gradle test` a nivel raíz**: desperdicia RAM y tiempo en módulos congelados. Ejecutar siempre tareas calificadas por módulo (`:local-room:test`, `:app:testDebugUnitTest`).
