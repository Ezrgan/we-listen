# Arquitectura técnica — We Listen!

> **Estado**: Propuesta fundacional (pendiente visto bueno de Manuel en decisiones marcadas).
> **Base**: Fork de LogaRhythm v3.0.0 (`minSdk = 26`, `targetSdk = 35`, Kotlin 2.0.21, Jetpack Compose, Media3 1.5.1, Room 2.7.0, Hilt 2.52).

---

## 1. Evaluación de la base (LogaRhythm)

### 1.1 Veredicto
**Sí vale la pena conservar LogaRhythm como base del reproductor y biblioteca local**, pero **aislando completamente** la sala local de We Listen! en un módulo propio (`:local-room`) y podando las funciones online/pesadas del upstream.

LogaRhythm ya resuelve bien problemas que llevan meses construir desde cero: escaneo MediaStore + Room, reproducción estable en segundo plano con Media3/ExoPlayer detrás de una interfaz limpia (`PlayerController`), manejo de colas, extracción de portadas y lectura de tags/letras locales. Además ya tiene un módulo `:shared-core` en Kotlin JVM puro que demuestra que el proyecto soporta bien una separación modular sin Android.

Sin embargo, su código de sincronización (`SyncManager.kt`, 2,022 líneas) está diseñado para un **servidor en la nube (Cloudflare Worker)** con polling HTTP, sin transferencia de audio (depende de descargar canciones desde iTunes/Deezer/YouTube). Extender eso sería un error de acoplamiento.

### 1.2 Qué se queda, qué se quita y dónde entra lo nuevo

| Área | Decisión | Motivo |
| :--- | :--- | :--- |
| Biblioteca local (`MusicDatabase`, `TrackRepository`, MediaStore) | **Se queda** | Es el núcleo para que cada usuario navegue su propia música offline. |
| Reproductor (`PlaybackService`, `PlayerController`, Media3/ExoPlayer) | **Se queda** | Interfaz `PlayerController` ya desacoplada; soporta `seekTo`, `setPlaybackSpeed`, cola y servicio en primer plano. |
| Letras embebidas / `.lrc` locales y temas básicos | **Se queda** | Valor offline real con coste bajo. |
| `shared-core` (modelos `Track`, `Lyrics`, utilidades) | **Se queda** | Reutilizable sin tocarlo; `:app` mapea entre `Track` y los modelos de sala. |
| `youtubedl-android` (Python + FFmpeg embebidos) | **Se quita** | Añade ~50–100 MB al APK y exige `useLegacyPackaging = true` (extrae `.so` al instalar). Inaceptable en gama baja (32 GB) y sin uso en We Listen!. |
| `SyncManager` / Live Jam online / Cuentas cloud | **Se desactiva / oculta** (poda progresiva) | Depende de internet y Cloudflare Worker. Se oculta de la navegación desde el inicio y se puede retirar del build más adelante sin romper historial. |
| Descargador online (Deezer, iTunes, YouTube, Radio Javan), Release Radar, AI playlists | **Se desactiva / quita** | Requieren internet; aumentan superficie de fallos, permisos y tamaño del APK. |
| Telemetría (`InstallReporter` / `INSTALL_ENDPOINT`) y auto-updater GitHub/Myket | **Se desactiva / quita** | We Listen! es 100% local y sin llamadas a internet. |
| `play-services-code-scanner` (GMS) | **Se quita** | Depende de Google Play Services y descarga un módulo online la primera vez (falla en Cuba sin datos). Para QR usar escáner 100% offline (CameraX + ZXing, `zxing-core` ya está en el repo) o entrada manual de PIN/IP. |
| Módulos `:desktop` y `server/` | **Congelados** | Fuera de alcance del MVP Android. No se tocan. |
| **Sala local We Listen!** | **Nuevo módulo `:local-room` + adaptador en `:app`** | Aislamiento total, tests JVM rápidos y cero contaminación del upstream. |

### 1.3 Riesgos técnicos y mitigación

1. **Tamaño y acoplamiento de `:app` (303 archivos Kotlin)**:
   - *Riesgo*: tocar código disperso en `:app` introduce regresiones en reproductor o biblioteca.
   - *Mitigación*: toda la lógica de protocolo, estado de sala, reloj NTP y transferencias vive en `:local-room` (Kotlin JVM puro). En `:app` solo entra un adaptador delgado (`data/localroom`) y la UI (`feature/localroom`).
2. **Rendimiento y espacio en gama baja (Galaxy A12, 360 dp, 3 GB RAM, 32 GB ROM)**:
   - *Riesgo*: APK inflado por `youtubedl-android`, caché de canciones llenando el disco, CPU saturada sirviendo archivos a varios clientes mientras reproduce.
   - *Mitigación*: eliminar `youtubedl-android`, limitar descargas concurrentes en el Host (máx. 2 simultáneas), recomprimir portadas compartidas (máx. 512 px / ≤ 80 KB), establecer cuota de caché de sala (default 300–500 MB con limpieza al salir) y diseñar UI simple para 360 dp sin animaciones pesadas ni pestañas píldora.
   - *Detalle detectado*: `app/build.gradle.kts` tiene `localeFilters += listOf("en", "fa")`. Habrá que añadir `"es"` para español.
3. **Restricciones de red local en Android**:
   - *Riesgo A*: `app/src/main/res/xml/network_security_config.xml` tiene `cleartextTrafficPermitted="false"`, lo que bloquea `http://` y `ws://` en LAN con OkHttp.
   - *Riesgo B*: Doze mode / ahorro de batería corta el servidor del Host o el WebSocket del Cliente al apagar la pantalla.
   - *Riesgo C*: En algunos WiFi públicos (o ciertos routers), "AP Isolation" impide tráfico entre clientes; en hotspots Android, mDNS a veces no propaga bien.
   - *Mitigación*: ForegroundService dedicado (`LocalRoomService`) con `WakeLock` + `WifiLock` (`WIFI_MODE_FULL_HIGH_PERF` / `WIFI_MODE_FULL_LOW_LATENCY` según API); política explícita de red LAN (ver sección 7); doble mecanismo de descubrimiento (mDNS + QR/IP manual).
4. **Retardo heterogéneo de salida de audio (Bluetooth)**:
   - *Riesgo*: incluso con relojes sincronizados a <15 ms, audífonos Bluetooth SBC/AAC introducen 150–350 ms de latencia que Android no reporta con precisión uniforme entre fabricantes.
   - *Mitigación*: offset manual por persona (`bluetoothOffsetMs`, persistido localmente y ajustable en vivo).
5. **Licencia GPL-3.0**:
   - *Riesgo*: incumplir copyleft al distribuir APKs o borrar atribuciones.
   - *Mitigación*: reglas explícitas en `AGENTS.md`, mantener `LICENSE` y `NOTICE`, publicar fuente en cada release.

---

## 2. Arquitectura de módulos

```
┌────────────────────────────────────────────────────────────────┐
│                          :app (Android)                        │
│                                                                │
│  feature/localroom/  (UI Compose — solo tras diseño aprobado)  │
│          │                                                     │
│          ▼                                                     │
│  data/localroom/                                               │
│   ├── LocalRoomService        (ForegroundService + WifiLock)   │
│   ├── NsdRoomDiscovery        (Android NSD / mDNS)             │
│   ├── LocalRoomPlaybackBridge (conecta con PlayerController)   │
│   ├── RoomCacheStorage        (archivos + portadas + cuota)    │
│   └── LocalRoomRepository     (DI Hilt, DataStore, mapeo Track)│
└──────────────────┬───────────────────────────┬─────────────────┘
                   │                           │
                   ▼                           ▼
┌─────────────────────────────────┐  ┌───────────────────────────┐
│     :local-room (Kotlin JVM)    │  │ :shared-core (upstream)   │
│                                 │  │  domain/model/Track, etc. │
│  model/      (DTOs y estado)    │  └───────────────────────────┘
│  protocol/   (mensajes JSON)    │
│  clock/      (NTP + filtro RTT) │
│  state/      (máquina de sala)  │
│  transport/  (server + client)  │
│  transfer/   (cola descargas)   │
└─────────────────────────────────┘
```

### Principios de frontera
- `:local-room` **no depende de Android ni de `:shared-core`**. Solo depende de `kotlinx-coroutines-core`, `okhttp` (cliente HTTP/WS, ya en el catálogo), `org.json` (o `kotlinx-serialization`) y el servidor embebido ligero.
- Esto garantiza tests unitarios de sala completa (1 Host + N Clientes simulados en memoria o `localhost`) en segundos sobre JVM.
- `:app` traduce `com.yasinjahantigh.logarhythm.domain.model.Track` ↔ `RoomTrackMeta` al subir canciones o al alimentar a `PlayerController`.

---

## 3. Topología de sala local (Host y N Clientes)

- **Host (1 teléfono)**:
  - Arranca el servidor HTTP + WebSocket en puerto configurado (default `8765`, con fallback a puerto libre si está ocupado).
  - Mantiene la **única fuente de verdad** de la sala: lista de miembros, cola ordenada, pista actual, estado de reproducción y reloj de referencia.
  - Almacena en su caché de sala los archivos subidos por clientes que no estén ya en su propia biblioteca local.
  - Publica el servicio vía NSD/mDNS (`_welisten._tcp.`) y expone un código de unión (IP:puerto + PIN de 4–6 dígitos, también codificable en QR offline).
- **Clientes (N teléfonos, objetivo práctico 1–8 en WiFi/hotspot)**:
  - Descubren salas por mDNS o se conectan manualmente por IP + PIN / QR.
  - Mantienen su propia biblioteca local intacta (nunca se sube la biblioteca entera, solo las canciones que el usuario decide agregar a la cola).
  - Descargan automáticamente las canciones de la cola que no tengan localmente y notifican `TRACK_READY`.
  - Ejecutan las órdenes de reproducción programada del Host contra su propio `ExoPlayer` leyendo el archivo local.

### Reglas de permisos de sala
| Acción | Host | Cliente |
| :--- | :---: | :---: |
| Ver su propia biblioteca local | Sí | Sí |
| Subir / añadir canción a la cola compartida | Sí | Sí |
| Borrar canción de la cola | Sí | No |
| Reordenar cola | Sí | No |
| Play / Pause / Seek / Siguiente / Anterior | Sí | No |
| Expulsar miembro / cerrar sala | Sí | No |
| Ajustar su propio offset Bluetooth | Sí | Sí |

---

## 4. Protocolo de comunicación (WebSocket + HTTP)

### 4.1 Stack de servidor embebido en el Host
- **Recomendación**: **Ktor Server CIO** (`io.ktor:ktor-server-core`, `ktor-server-cio`, `ktor-server-websockets`).
  - *Por qué*: Kotlin nativo sobre corrutinas (sin hilos bloqueantes por cliente), soporta HTTP streaming con `Range` y WebSockets en la misma pila, sin arrastrar Netty (~2 MB aprox. con R8 en release).
- **Alternativa considerada**: `NanoHTTPD` + `Java-WebSocket` (más pequeño en KB, pero API bloqueante Java, manejo manual de WebSocket + HTTP en puertos distintos o acoplado frágil, peor mantenimiento).
- **Cliente**: `OkHttp` (ya incluido en el proyecto, soporta HTTP/1.1 streaming y WebSockets).

### 4.2 Autenticación y unión
1. Cliente envía `POST /api/join` con `{ "pin": "4821", "deviceName": "Galaxy A12 de Ana", "protocolVersion": 1 }`.
2. Host valida PIN y cupo de sala; responde `200 OK` con `{ "memberId": "m_...", "sessionToken": "<32 hex>", "room": { ... } }`.
3. Todas las peticiones HTTP posteriores llevan header `X-Room-Token: <sessionToken>` y el WebSocket conecta a `ws://<ip>:<port>/ws?token=<sessionToken>`.

### 4.3 Canal de control — WebSocket (`/ws`)

Mensajes JSON con envoltorio plano `{ "type": "...", "payload": { ... } }`:

**Cliente → Host**
- `PING`: `{ "seq": 12, "t1": 100500 }` (reloj monotónico del cliente en ms).
- `QUEUE_ADD`: `{ "trackHash": "<sha256>", "meta": { title, artist, album, durationMs, mimeType, sizeBytes, hasArtwork } }` (se envía tras confirmar que el archivo ya está en el Host vía `HEAD`/`POST`).
- `TRACK_READY`: `{ "trackHash": "<sha256>" }` (el cliente ya tiene copia local verificada y lista para reproducir).
- `LEAVE`: `{}` (salida limpia).

**Host → Clientes**
- `WELCOME`: snapshot completo al conectar/reconectar (`roomInfo`, `members`, `queue`, `playbackState`, `readyByTrack`).
- `PONG`: `{ "seq": 12, "t1": 100500, "t2": 500120, "t3": 500121 }` (`t2` recepción y `t3` envío en reloj monotónico del Host).
- `QUEUE_UPDATED`: `{ "version": 7, "queue": [ ... ] }`.
- `MEMBER_UPDATED`: `{ "members": [ ... ] }`.
- `PLAY_SCHEDULED`: `{ "queueItemId": "...", "trackHash": "...", "positionMs": 0, "startAtHostMs": 501500, "playbackSeq": 4 }`.
- `PAUSE_AT`: `{ "positionMs": 42310, "atHostMs": 543810, "playbackSeq": 5 }`.
- `SEEK_SCHEDULED`: `{ "positionMs": 90000, "startAtHostMs": 550000, "isPlaying": true, "playbackSeq": 6 }`.
- `SYNC_HEARTBEAT` (cada 4 s mientras reproduce): `{ "queueItemId": "...", "positionMs": 64100, "hostNowMs": 565600, "isPlaying": true, "playbackSeq": 4 }`.
- `ERROR`: `{ "code": "...", "message": "..." }`.
- `ROOM_CLOSED`: `{ "reason": "host_closed" }`.

### 4.4 Canal de archivos — HTTP (`/api/...`)

| Método | Ruta | Propósito |
| :--- | :--- | :--- |
| `GET` | `/api/health` | Verificación rápida de conectividad y versión de protocolo (sin token). |
| `POST` | `/api/join` | Intercambio de PIN por `sessionToken`. |
| `HEAD` | `/api/tracks/{sha256}` | Comprueba si el Host ya posee el archivo (evita resubidas duplicadas). |
| `POST` | `/api/tracks/{sha256}` | Sube el audio en streaming (`application/octet-stream`), verificando `sha256` al escribir. |
| `POST` | `/api/tracks/{sha256}/artwork` | Sube portada redimensionada (JPEG ≤ 512 px, máx. 256 KB). |
| `GET` | `/api/tracks/{sha256}` | Descarga el audio en streaming con soporte `Range` (reanudación parcial). |
| `GET` | `/api/tracks/{sha256}/artwork` | Descarga la portada para mostrarla en cola y reproductor. |

---

## 5. Sincronización de relojes y reproducción

### 5.1 Reloj de referencia
- Prohibido usar `System.currentTimeMillis()` para sincronizar audio (puede saltar por NTP de la operadora o cambios manuales de hora).
- En Android se usa `SystemClock.elapsedRealtime()` (monotónico en ms), inyectado tras `interface MonotonicClock { fun nowMs(): Long }`.

### 5.2 Estimación de offset estilo NTP
Cada muestra `(t1, t2, t3, t4)` produce:
- `rtt = (t4 - t1) - (t3 - t2)`
- `offset = ((t2 - t1) + (t3 - t4)) / 2`
- Relación: `hostTime ≈ clientTime + offset`

Algoritmo de filtrado (simple y robusto ante picos de WiFi):
1. Al unirse a la sala: ráfaga de **6 pings** separados 150 ms.
2. Mantener ventana deslizante de las **últimas 8 muestras** válidas (`rtt >= 0 && rtt < 2000 ms`).
3. Seleccionar el subconjunto con **menor RTT** (top 3 muestras más rápidas) y tomar su mediana de `offset`. El menor RTT corresponde al camino con menos cola WiFi y menor asimetría.
4. En sesión activa: 1 ping cada **15 segundos** para absorber deriva de cristal entre teléfonos.

### 5.3 Arranque programado con colchón (Scheduled Start)
1. **Regla de copia local**: nadie reproduce por streaming. Cada teléfono reproduce su archivo local en disco.
2. Cuando el Host inicia una pista, comprueba qué clientes reportaron `TRACK_READY`:
   - Si todos están listos (o tras un colchón de espera opcional breve), el Host calcula `startAtHostMs = hostNow + LEAD_TIME_MS` (`LEAD_TIME_MS = 1000 ms`) y envía `PLAY_SCHEDULED`.
   - Si algún cliente aún está descargando, no bloquea indefinidamente a la sala: al terminar su descarga, ese cliente usa el último `SYNC_HEARTBEAT` para proyectar la posición actual y hacer `seekTo` + arranque sincronizado.
3. Cada cliente calcula su instante local de disparo:
   ```
   localStartMs = startAtHostMs - clockOffsetMs - bluetoothOffsetMs
   ```
4. Preparación previa: el cliente carga el archivo local en ExoPlayer, hace `seekTo(positionMs)` con `playWhenReady = false`, espera hasta `localStartMs` y llama a `play()`.
   - Si `localStartMs` ya quedó en el pasado (por latencia o incorporación tardía), proyecta `targetPos = positionMs + (now - localStartMs)` y arranca inmediatamente en `targetPos`.

### 5.4 Corrección de deriva (Drift Correction)
Al recibir `SYNC_HEARTBEAT` mientras ambos están en `PLAYING`:
- Posición esperada local:
  `expectedPosMs = hb.positionMs + ((localNow + clockOffsetMs + bluetoothOffsetMs) - hb.hostNowMs)`
- `driftMs = actualPosMs - expectedPosMs`
- Reglas de corrección:
  - `|driftMs| <= 35 ms`: **zona muerta**, no tocar nada (imperceptible al oído).
  - `35 ms < |driftMs| <= 250 ms`: **micro-ajuste de velocidad** (`0.98f` si va adelantado, `1.02f` si va atrasado) hasta entrar en `< 20 ms`, luego volver a `1.0f`. Evita clicks/saltos.
  - `|driftMs| > 250 ms`: **seek duro** (`seekTo(expectedPosMs)`).

### 5.5 Offset Bluetooth por persona
- Cada teléfono guarda su `bluetoothOffsetMs` en DataStore (rango `0..600 ms`, default `0 ms`).
- Efecto: adelanta la reproducción local `bluetoothOffsetMs` milisegundos para compensar el búfer de los audífonos Bluetooth.
- El usuario puede ajustarlo en pasos de ±10 ms / ±50 ms sin afectar al resto de la sala.
- Si se desconecta Bluetooth (vuelve a altavoz/cable), la app recuerda que el offset Bluetooth aplica solo cuando la salida activa es Bluetooth (o ofrece botón rápido de activación/cero).

---

## 6. Descarga, caché y almacenamiento en gama baja

1. **Deduplicación por contenido (`sha256`)**:
   - Antes de subir, el cliente calcula `sha256` del archivo (en streaming con búfer de 64 KB, sin cargar el archivo entero en RAM) y hace `HEAD /api/tracks/{sha256}`.
   - Si el Host ya lo tiene (en su biblioteca o caché de sala), se evita la transferencia y solo se envía `QUEUE_ADD`.
2. **Prioridad de descarga en Clientes**:
   - Cola de descargas secuencial (1 archivo a la vez por cliente, máx. 2 descargas simultáneas servidas por el Host) priorizando:
     1. Pista actual (`playing`).
     2. Siguiente pista en cola (`next`).
     3. Resto de la cola en orden.
   - Las portadas (≤ 80 KB) se descargan en paralelo de forma inmediata para que la cola se vea completa aunque el audio tarde unos segundos.
3. **Almacenamiento temporal y cuota**:
   - Directorio: `context.cacheDir/welisten_room/<roomId>/`.
   - Cuota por defecto: **300 MB** (configurable hasta 1 GB; en gama baja 32 GB no se debe abusar).
   - Política de limpieza: al cerrar o salir de la sala se limpia el caché temporal de esa sala; durante sesiones largas se aplica LRU eliminando solo pistas ya reproducidas que no estén pendientes en cola.
   - Las canciones descargadas de otros participantes **no se inyectan automáticamente** en la biblioteca personal del dispositivo (cada quien mantiene limpia su biblioteca).

---

## 7. Modelo de datos (`:local-room`)

Entidades principales en Kotlin inmutable (sin anotaciones Android):
- `RoomInfo(roomId, name, hostDeviceName, hostAddress, port, protocolVersion)`
- `RoomMember(memberId, name, isHost, isConnected, rttMs)`
- `RoomTrackMeta(sha256, title, artist, album, durationMs, mimeType, sizeBytes, hasArtwork)`
- `QueueItem(itemId, track, addedByMemberId, addedByName, addedAtHostMs)`
- `PlaybackState(queueItemId, trackHash, isPlaying, positionMs, anchorHostMs, playbackSeq)`
- `ClockEstimate(offsetMs, minRttMs, sampleCount, updatedAtLocalMs)`
- `TrackTransferStatus` (`PENDING`, `DOWNLOADING(bytesRead, totalBytes)`, `READY`, `FAILED(reason)`)
- `RoomSnapshot(info, members, queue, playback, trackStatuses)`

---

## 8. Seguridad y privacidad en red local

- **Sin internet**: el módulo `:local-room` rechaza conectar a direcciones fuera de rangos privados RFC1918 (`10.0.0.0/8`, `172.16.0.0/12`, `192.168.0.0/16`) y `127.0.0.1` (tests).
- **Cleartext controlado en Android**: `network_security_config.xml` no admite rangos CIDR en `<domain-config>`. Para permitir `http://192.168.x.x` / `ws://192.168.x.x`, se habilitará cleartext únicamente en la configuración de red de la app **acompañado de validación estricta en código** que bloquea cualquier petición HTTP sin TLS hacia destinos que no sean IP privada LAN.
- **Control de acceso a sala**: PIN de 4–6 dígitos + `sessionToken` aleatorio de 128 bits en header/query. El Host rechaza cualquier petición sin token válido con `401`.
- **Protección de recursos del Host**:
  - Validación estricta de `sha256` (`^[a-f0-9]{64}$`) antes de construir cualquier ruta de archivo (prevención de path traversal).
  - Límite de tamaño de archivo subido: **50 MB** (cubre MP3/M4A/OGG/FLAC razonables).
  - Límite de tamaño de portada: **256 KB**.
  - Límite de miembros simultáneos: **10** (configurable, default seguro para gama baja).
  - Rate limit básico en `/api/join` (máx. 5 intentos fallidos de PIN por IP cada 30 s).

---

## 9. Decisiones tomadas y alternativas descartadas

| Tema | Decisión | Alternativa descartada | Por qué se descarta |
| :--- | :--- | :--- | :--- |
| Reproducción en clientes | **Copia local completa antes de sonar** | Streaming HTTP/RTSP desde el Host | En WiFi con jitter o 5 clientes, el streaming desincroniza buffers, corta audio y satura al Host gama baja. |
| Topología | **Host autoritativo (estrella)** | P2P mesh entre todos | Complejidad alta de consenso de cola/reloj, NAT/sockets N×N y consumo excesivo de batería en gama baja. |
| Integración en repo | **Módulo nuevo `:local-room` (JVM)** | Extender `SyncManager.kt` upstream | `SyncManager` (2,022 líneas) está atado a Cloudflare Worker y catálogo online; aislar reduce riesgo y acelera tests. |
| Reloj de sincronización | **`MonotonicClock` (`elapsedRealtime`) + NTP mínimo-RTT** | `System.currentTimeMillis()` | El reloj de pared salta por cambios de zona/red y arruina el cálculo de offset. |
| Servidor embebido | **Ktor Server CIO** (propuesta) | Netty / NanoHTTPD+Java-WebSocket | Netty es pesado para Android gama baja; NanoHTTPD obliga a mezclar dos librerías bloqueantes. |
| Escaneo QR | **Offline (CameraX + ZXing)** + entrada manual IP/PIN | `play-services-code-scanner` (GMS) | GMS requiere descarga online de módulo ML Kit; inservible sin internet en Cuba. |
| Identificador de app | Nuevo `applicationId` para We Listen! | Mantener `com.yasinjahantigh.logarhythm` | Evita colisiones si el usuario ya tiene LogaRhythm instalado y refleja claramente el fork. |
