---
name: integracion-android-media3-room
description: >-
  Cómo integrar :local-room en Android (:app/src/main/java/app/welisten/localroom/data/)
  tocando de forma segura Media3/PlayerController, ForegroundService, NSD/mDNS, caché,
  DataStore, Hilt y respetando las reglas estrictas de Room (MusicDatabase). Usar por
  DeepSeek en Fase 4 y en cualquier tarea Android que roce reproducción o base de datos.
---

# Integración Android: Media3, Room, Servicio y Hilt

## 1. Frontera de paquetes en `:app`

- **Todo código Android nuevo de We Listen!** vive en `app/src/main/java/app/welisten/localroom/data/`.
- El código upstream (`com.yasinjahantigh.logarhythm.*`) solo se toca con **cambios mínimos, aditivos y justificados** (por ejemplo, wiring en `AndroidManifest.xml`, Hilt o un método aditivo en `PlayerController` si fuera estrictamente necesario).

## 2. Cómo tocar Media3 / `PlayerController`

LogaRhythm ya desacopla ExoPlayer detrás de `com.yasinjahantigh.logarhythm.playback.PlayerController` (implementado por `PlayerControllerImpl.kt` sobre `PlaybackService.kt` con Media3 1.5.1).

Métodos ya disponibles en `PlayerController`:
- Estado: `currentTrack`, `isPlaying`, `position`, `duration`, `queue`, `queueIndex`, `playbackSpeed`.
- Control: `play(list, startIndex)`, `pause()`, `resume()`, `seekTo(positionMs)`, `setPlaybackSpeed(speed)`, `clearQueue()`.

Reglas para `LocalRoomPlaybackBridge` (implementación de `app.welisten.localroom.transport.RoomPlaybackBridge`):
1. **No duplicar ExoPlayer ni crear un segundo `MediaSessionService`**: delegar siempre en `PlayerController` existente.
2. **Solo reproducción desde archivo local**: convertir el `File` de `RoomCacheStorage` a `Track` (mapeando `RoomTrackMeta` ↔ `com.yasinjahantigh.logarhythm.domain.model.Track`) con URI `file://` o `Uri.fromFile(file)`. Nunca pasar URLs `http://` del Host a ExoPlayer.
3. **Arranque programado (`prepareLocalTrack` + `startPlayback`)**: preparar la pista en `positionMs` en pausa y disparar `resume()` exactamente al llegar a `localStartMs` usando `MonotonicClock` (`SystemClock.elapsedRealtime()`). Si `PlayerController` necesita un método aditivo `preparePaused(track, positionMs)`, añadirlo con implementación por defecto para no romper mocks/tests upstream.
4. **Corrección de deriva**: usar `setPlaybackSpeed(0.98f)` / `setPlaybackSpeed(1.02f)` y restaurar `1.0f` al entrar en `< 20 ms`, o `seekTo(expectedPosMs)` si `|driftMs| > 250 ms`. Al salir de la sala, restaurar siempre `setPlaybackSpeed(1.0f)`.
5. **No tocar `PlaybackService.kt`** salvo necesidad real documentada.

## 3. Reglas estrictas de Room (`MusicDatabase.kt`)

`com.yasinjahantigh.logarhythm.data.room.MusicDatabase` está en **versión 16** con `exportSchema = true` (esquemas en `app/schemas/`), migraciones explícitas `MIGRATION_1_2`..`MIGRATION_15_16` y test `MusicDatabaseMigrationTest.kt`.

1. **We Listen! NO necesita tablas nuevas en Room para el MVP**:
   - El estado de sala es efímero en memoria (`:local-room`).
   - El caché de pistas/portadas vive en disco (`context.cacheDir/welisten_room/<roomId>/`), **sin inyectar las canciones descargadas de otros usuarios en `tracks` ni en MediaStore**.
   - Las preferencias locales (`deviceName`, `bluetoothOffsetMs` 0..600 ms, cuota de caché) van en **DataStore Preferences** (ya incluido: `androidx-datastore-preferences`).
2. **Si en el futuro se modifica cualquier `@Entity` o `@Database`**:
   - Incrementar `version`, añadir `Migration(N, N+1)` explícita, exportar el nuevo JSON en `app/schemas/` y añadir/actualizar el test en `MusicDatabaseMigrationTest.kt`. Nunca usar `fallbackToDestructiveMigration()`.

## 4. `LocalRoomService`, NSD, Caché y Hilt

### `LocalRoomService` (`ForegroundService`)
- Declarar en `AndroidManifest.xml` con `android:exported="false"` y `android:foregroundServiceType="dataSync"` (el permiso `FOREGROUND_SERVICE_DATA_SYNC` y `WAKE_LOCK` ya existen en el manifest; añadir `CHANGE_WIFI_MULTICAST_STATE` / `ACCESS_WIFI_STATE` si NSD o `WifiLock` lo requieren).
- Adquirir `PowerManager.PARTIAL_WAKE_LOCK` y `WifiManager.WifiLock` (`WIFI_MODE_FULL_LOW_LATENCY` en API 29+, `WIFI_MODE_FULL_HIGH_PERF` en API 26–28) al entrar en sala y **liberarlos siempre en `onDestroy()` / al salir de sala** (evitar fugas de batería).
- Notificación persistente en español indicando rol (Anfitrión / Conectado) y acción para salir.

### `NsdRoomDiscovery` (mDNS)
- Registrar/descubrir servicio `_welisten._tcp.` con `NsdManager`.
- Manejar correctamente la compatibilidad API 26–35 (`resolveService` deprecado en API 34 → usar `registerServiceInfoCallback` en API 34+ o fallback controlado sin crash).
- Recordar que en hotspots Android mDNS puede fallar: el flujo debe degradar limpiamente a QR / IP+PIN manual.

### `RoomCacheStorage` (implementación de `TrackStorage`)
- Ruta fija: `File(context.cacheDir, "welisten_room/$roomId")`.
- Validar `sha256` (`^[a-f0-9]{64}$`) antes de crear cualquier `File`.
- Cuota por defecto **300 MB**, escritura atómica (`.tmp` → rename tras verificar `sha256`), LRU eliminando solo pistas ya reproducidas que no estén pendientes en cola, y borrado total en `clearRoomCache()` al cerrar/salir.

### Inyección Hilt
- Crear un módulo propio `app/src/main/java/app/welisten/localroom/data/LocalRoomModule.kt` (`@Module @InstallIn(SingletonComponent::class)`), sin mezclar bindings de We Listen! en `core/di/AppModule.kt` ni `PlaybackModule.kt`.
- Proveer `MonotonicClock { SystemClock.elapsedRealtime() }`, `TrackStorage`, `RoomPlaybackBridge` y repositorios de sala.

## 5. Tests de Fase 4

- Usar **JUnit + Robolectric** (`:app:testDebugUnitTest`, ya configurado con `isIncludeAndroidResources = true`):
  - `RoomCacheStorage`: cuota 300 MB, LRU, rechazo de `sha256` inválido, limpieza al salir.
  - `LocalRoomPlaybackBridge`: disparo programado con `MonotonicClock` falso, micro-ajuste `0.98f`/`1.02f`, seek duro y restauración de velocidad `1.0f`.
  - Payload QR (generación/parseo offline con `zxing-core`) y persistencia DataStore de `bluetoothOffsetMs`.
- Verificar que `LocalRoomService` inicia y detiene liberando `WakeLock` y `WifiLock`.

## 6. Errores a evitar

- **Inyectar canciones descargadas de la sala en Room o MediaStore**: contamina la biblioteca personal del usuario.
- **Tocar `MusicDatabase.kt` sin migración + schema + `MusicDatabaseMigrationTest`**.
- **Olvidar liberar `WakeLock` / `WifiLock` o no desregistrar `NsdManager`**: drena la batería y falla en reconexiones.
- **Instanciar un segundo `ExoPlayer`** en lugar de pasar por `PlayerController`.
- **Olvidar `implementation(project(":local-room"))`** en `app/build.gradle.kts` al iniciar Fase 4.
