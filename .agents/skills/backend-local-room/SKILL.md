---
name: backend-local-room
description: >-
  Convenciones y reglas de arquitectura para implementar y testear el módulo Kotlin JVM puro
  :local-room (Fases 2 y 3: modelos, protocolo JSON, máquina de estados, reloj NTP,
  transporte HTTP/WS y descargas). Usar por DeepSeek al trabajar en :local-room.
---

# Backend de sala local (`:local-room`)

## 1. Fronteras innegociables del módulo

`:local-room` es un módulo **Kotlin JVM puro** (`local-room/build.gradle.kts`, `JavaVersion.VERSION_11`).

- **Paquete base**: `app.welisten.localroom.*`
  - `clock/` — `MonotonicClock`, estimación NTP mínimo-RTT, proyección de arranque y deriva.
  - `model/` — DTOs y estado inmutable (`RoomInfo`, `RoomMember`, `RoomTrackMeta`, `QueueItem`, `PlaybackState`, `ClockEstimate`, `TrackTransferStatus`, `RoomSnapshot`).
  - `protocol/` — Envoltorio `{ "type": "...", "payload": { ... } }` y codec JSON para mensajes WS y DTOs HTTP.
  - `state/` — Máquina de estados del Host (`HostRoomStateMachine`), versión de cola, permisos y `readyByTrack`.
  - `transfer/` — `TrackStorage`, cálculo `sha256` en streaming (búfer 64 KB), cola de descargas priorizada.
  - `transport/` — `RoomPlaybackBridge`, servidor embebido Host (Fase 3) y cliente OkHttp HTTP/WS (Fase 3).
- **Cero dependencias de Android**: prohibido importar `android.*` o `androidx.*`.
- **Cero dependencia de `:shared-core`** y **cero contacto con `SyncManager.kt` upstream**. El mapeo `Track` ↔ `RoomTrackMeta` vive en `:app`.
- **Dependencias permitidas en Fase 2**: solo las ya declaradas en `local-room/build.gradle.kts` (`kotlinx-coroutines-core`, `okhttp`, `org.json`; en test `junit`, `kotlinx-coroutines-test`, `mockwebserver`). El servidor embebido (Ktor Server CIO) entra únicamente en **Fase 3**.

## 2. Interfaces existentes (no inventar abstracciones extra)

En Fase 0 ya existen las únicas 3 interfaces justificadas (ver `docs/FASE-0.md`):
1. `app.welisten.localroom.clock.MonotonicClock` (`fun interface`, `nowMs(): Long`).
2. `app.welisten.localroom.transfer.TrackStorage` (audio + portadas indexados por `sha256`).
3. `app.welisten.localroom.transport.RoomPlaybackBridge` (`prepareLocalTrack`, `startPlayback`, `pausePlayback`, `seekTo`, `setPlaybackSpeed`, `currentPositionMs`, `isPlaying`).

Para todo lo demás que tenga una sola implementación sin necesidad de doble de test, usar **clases concretas** (regla anti-sobreingeniería de `AGENTS.md`).

## 3. Reglas de dominio y protocolo (ver `docs/ARQUITECTURA.md`)

### Permisos Host vs Cliente (aplicar en `HostRoomStateMachine`)
- **Host y Cliente**: añadir canción a la cola (`QUEUE_ADD`), reportar `TRACK_READY`, salir (`LEAVE`).
- **Solo Host**: borrar de la cola, reordenar cola, `play` / `pause` / `seek` / `next` / `previous`, expulsar miembro, cerrar sala.
- Cualquier acción privilegiada recibida desde un `memberId` que no sea Host debe ser **rechazada explícitamente** con error estructurado (`ERROR`), sin mutar el estado.

### Reloj monotónico y NTP
- **Prohibido `System.currentTimeMillis()`** para sincronización de audio o timestamps de reproducción. Usar siempre `MonotonicClock.nowMs()`.
- Fórmulas por muestra `(t1, t2, t3, t4)`:
  - `rtt = (t4 - t1) - (t3 - t2)`
  - `offset = ((t2 - t1) + (t3 - t4)) / 2` (`hostTime ≈ clientTime + offset`)
- Filtro mínimo-RTT: descartar muestras con `rtt < 0 || rtt >= 2000`; ventana deslizante de las **últimas 8 muestras** válidas; tomar las **3 con menor RTT** y devolver la **mediana de `offset`**.
- Ráfaga inicial: 6 pings separados 150 ms; en sesión activa: 1 ping cada 15 s.

### Arranque programado y corrección de deriva
- Arranque: `LEAD_TIME_MS = 1000L`; `localStartMs = startAtHostMs - clockOffsetMs - bluetoothOffsetMs`. Si `localStartMs` ya pasó, proyectar `targetPos = positionMs + (localNow - localStartMs)` y arrancar inmediato.
- Deriva (`driftMs = actualPosMs - expectedPosMs`):
  - `|driftMs| <= 35 ms` → `NONE` (zona muerta).
  - `35 ms < |driftMs| <= 250 ms` → `SPEED_ADJUST` (`0.98f` si adelantado, `1.02f` si atrasado; volver a `1.0f` al entrar en `< 20 ms`).
  - `|driftMs| > 250 ms` → `HARD_SEEK` (`seekTo(expectedPosMs)`).

### Seguridad LAN y límites (Fase 3)
- Rechazar destinos fuera de RFC1918 (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`) y `127.0.0.1` (tests).
- Validar `sha256` con regex estricta `^[a-f0-9]{64}$` antes de tocar cualquier ruta en disco (prevención de path traversal).
- Límites: audio ≤ **50 MB**, portada ≤ **256 KB**, máx. **2 descargas concurrentes** servidas por el Host, máx. **10 miembros**, rate limit `/api/join` (5 intentos fallidos de PIN por IP cada 30 s), token obligatorio `X-Room-Token` / `?token=...` (`401` si falta o no coincide).
- Deduplicación: `HEAD /api/tracks/{sha256}` antes de `POST`; prioridad de descarga en cliente: pista actual → siguiente → resto (1 audio a la vez por cliente).

## 4. Tests deterministas

1. Usar `MonotonicClock` falso (reloj manual avanzable) y `kotlinx.coroutines.test.runTest` con `StandardTestDispatcher`. **Nunca usar `Thread.sleep` ni `delay` real en tests de Fase 2.**
2. Cobertura mínima obligatoria por fase:
   - **Fase 2**: permisos Host vs Cliente, filtro NTP con jitter y outliers, arranque con/sin `bluetoothOffsetMs` y arranque tardío, umbrales exactos de deriva (35 ms / 250 ms), round-trip JSON de todos los mensajes WS/HTTP.
   - **Fase 3**: integración 1 Host + 3 Clientes en `localhost` (subida + portada + descarga verificada por `sha256` + `TRACK_READY` + `PLAY_SCHEDULED`) y tests de rechazo (`401` PIN/token, path traversal en `sha256`, > 50 MB).
3. Ejecutar siempre con la skill `build-y-tests` (`:local-room:test`).

## 5. Errores a evitar

- **Usar `System.currentTimeMillis()` o `Instant.now()`** en lugar de `MonotonicClock`.
- **Cargar archivos de audio completos en `ByteArray` en RAM** al calcular `sha256` o subir/descargar: en gama baja (3 GB RAM) causa OOM; usar siempre streams con búfer de 64 KB.
- **Mezclar tareas de Fase 3 en Fase 2** (no añadir Ktor ni sockets reales mientras la fase activa sea Fase 2).
- **Cambiar nombres de campos JSON o tipos de mensaje** definidos en `docs/ARQUITECTURA.md` §4 sin acuerdo previo con Neon/Manuel.
- **Nombres de protocolo o código en español**: código Kotlin, tests y protocolo JSON van en **inglés**; documentación y mensajes de commit van en **español**.
