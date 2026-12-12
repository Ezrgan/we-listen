---
name: poda-upstream
description: >-
  Procedimiento seguro para desactivar o eliminar funciones online/pesadas de LogaRhythm
  (youtubedl-android, GMS, telemetría, auto-updater, Live Jam online) sin romper el build
  ni violar la licencia GPL-3.0 y sus créditos. Usar por DeepSeek en Fase 1 y en cualquier
  limpieza del código upstream.
---

# Poda controlada del código upstream (LogaRhythm)

## 1. Principio rector: podar sin desangrar el repo

`:app` tiene ~303 archivos Kotlin heredados de LogaRhythm. Borrar a lo bruto rompe inyección Hilt, DAOs de Room, navegación y tests existentes.
La estrategia en We Listen! es **poda quirúrgica y progresiva**:
1. **Eliminar de verdad** las dependencias binarias pesadas o dependientes de Google Play Services.
2. **Desactivar en build/runtime y ocultar de la navegación** los módulos online muy acoplados (como `SyncManager.kt`), sin borrar cientos de archivos si eso dispara cambios colaterales innecesarios.

## 2. Qué se quita y qué se desactiva (Fase 1)

### A. Dependencias a eliminar (`gradle/libs.versions.toml` + `app/build.gradle.kts`)
1. **`youtubedl-android`** (`io.github.junkfood02.youtubedl-android:library`):
   - Quitar la dependencia y **eliminar `jniLibs { useLegacyPackaging = true }`** en `app/build.gradle.kts` (ya no hace falta extraer `.so` de Python/FFmpeg al instalar; ahorra ~50–100 MB de APK y espacio en 32 GB).
   - Sustituir o aislar las llamadas en `data/download/` con stubs/flags en falso para que el proyecto compile limpio.
2. **`play-services-code-scanner`** (`com.google.android.gms:play-services-code-scanner`):
   - Requiere GMS + descarga online de ML Kit (inservible en Cuba sin internet).
   - Conservar `zxing-core` (ya está en el catálogo) para QR 100% offline.

### B. Funciones online a desactivar y ocultar de la UI/runtime
- **Telemetría**: `data/analytics/InstallReporter.kt` y `INSTALL_ENDPOINT` (dejar vacío o desactivado en `app/build.gradle.kts` y no disparar peticiones HTTP al iniciar). Revisar también `CrashUploadWorker.kt`.
- **Auto-updater**: `data/update/UpdateManager.kt` y `SELF_UPDATE_ENABLED = false` (`REQUEST_INSTALL_PACKAGES` ya no es necesario).
- **Descargador online**: `ENABLE_DOWNLOADER = false`, `ENABLE_YOUTUBE_DOWNLOADER = false`, ocultar accesos en `HomeScreen` / `SettingsScreen` / `MusicNavGraph`.
- **Release Radar y AI playlists**: `data/radar/` (`ReleaseRadarWorker`, `ReleaseRadarService`), `data/ai/` (`AiKeyStore`), ocultar entradas en navegación y asegurar que no se programen `WorkManager` periódicos hacia internet.
- **Live Jam online upstream**: ocultar accesos a `NavDestination.ROUTE_SYNC` (`SyncScreen`) y al deep link `logarhythm://sync` en `AndroidManifest.xml` si interfiere, **sin modificar ni extender `SyncManager.kt`**.

### C. Configuración We Listen! en `app/build.gradle.kts` y recursos
- Cambiar `applicationId` a identificador propio de We Listen! (manteniendo `namespace = "com.yasinjahantigh.logarhythm"` para no romper imports de `R` y `BuildConfig` en 300 archivos upstream).
- Añadir `"es"` en `androidResources { localeFilters += listOf("en", "es", "fa") }` y crear `app/src/main/res/values-es/strings.xml` con el nombre de la app y textos propios.
- Ajustar `app/src/main/res/xml/network_security_config.xml` para permitir cleartext en LAN **únicamente acompañado de validación estricta en código** que bloquee tráfico HTTP sin TLS fuera de RFC1918 + `127.0.0.1` (ver `docs/ARQUITECTURA.md` §8).

## 3. Qué NO tocar nunca

- **`SyncManager.kt`**: no extenderlo ni reutilizarlo para sala local.
- **Esquema de `MusicDatabase.kt` (versión 16)**: no borrar `DownloadEntity`, `DownloadCatalogEntity`, `FollowedArtistEntity`, `ArtistReleaseEntity` ni sus DAOs durante la poda (evita migraciones destructivas y mantiene `MusicDatabaseMigrationTest` en verde).
- **Biblioteca local y reproductor**: `TrackRepository`, `MusicDatabase`, `PlaybackService`, `PlayerController`, letras locales y temas básicos se quedan intactos.
- **Módulos `:desktop` y `server/`**: congelados; no editarlos ni quitarlos de `settings.gradle.kts` salvo instrucción explícita.

## 4. Cumplimiento GPL-3.0 y créditos (obligatorio)

LogaRhythm es **GPL-3.0** (`Copyright 2026 Yasin Jahan Tigh`). Al podar:
1. **Nunca borrar ni alterar** `LICENSE` ni el aviso de copyright upstream en `NOTICE` y `THIRD_PARTY_NOTICES`.
2. Añadir en `NOTICE` la línea de obra derivada de **We Listen!** bajo GPL-3.0.
3. Si se elimina `youtubedl-android`, actualizar `THIRD_PARTY_NOTICES` solo para reflejar que ya no se empaqueta ese binario, conservando íntegras la atribución a LogaRhythm, su URL upstream y las licencias de AndroidX/OkHttp/Coil/fuentes OFL.
4. En la pantalla "Acerca de" de la app, mantener visible la atribución a LogaRhythm y la licencia GPL-3.0.

## 5. Verificación tras la poda

1. Correr con la skill `build-y-tests`:
   - `:app:assembleDebug`
   - `:shared-core:test`
   - `:app:testDebugUnitTest` (si algún test upstream testeaba exclusivamente un descargador eliminado, documentarlo y ajustarlo sin desactivar tests sanos).
2. Comparar tamaño del APK debug antes y después de quitar `youtubedl-android` y registrarlo en el reporte de fase.
3. Verificar con `grep` que no quedan referencias a `youtubedl`, `play-services-code-scanner` ni llamadas salientes automáticas al arrancar (`INSTALL_ENDPOINT`, `UpdateManager`, `ReleaseRadarWorker`).

## 6. Errores a evitar

- **Cambiar `android.namespace`** junto con `applicationId`: rompe cientos de imports de `com.yasinjahantigh.logarhythm.R` y `BuildConfig`. Cambiar solo `applicationId`.
- **Borrar entidades de Room** de features desactivadas sin migración: rompe `MusicDatabaseMigrationTest` y crashea instalaciones existentes.
- **Dejar `useLegacyPackaging = true`** después de quitar `youtubedl-android`: infla el espacio ocupado en disco en teléfonos de 32 GB.
- **Abrir `cleartextTrafficPermitted="true"` globalmente sin guardia de IP privada**: deja expuesta cualquier petición saliente accidental.
- **Eliminar `LICENSE`, `NOTICE` o créditos de LogaRhythm**: incumple GPL-3.0.
