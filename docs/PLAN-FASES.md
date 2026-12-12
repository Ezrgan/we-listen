# Plan de implementación por fases — We Listen!

Cada fase tiene **alcance cerrado**, separa estrictamente **backend**, **diseño** y **frontend**, y debe cumplir su **criterio de "listo"** verificado por Muse antes de abrir la siguiente. Ningún merge a `main` se hace sin tests en verde y aviso previo a Manuel.

---

## Resumen de fases

| Fase | Nombre | Tipo | Responsables | Depende de |
| :---: | :--- | :--- | :--- | :---: |
| **0** | Estructura y documentos fundacionales | Estructura | Neon → Muse/Manuel | — |
| **1** | Poda offline y configuración de build We Listen! | Backend / Build | DeepSeek → Muse | Fase 0 + decisiones Manuel |
| **2** | Núcleo `:local-room` (modelos, protocolo, estado, reloj NTP) | Backend JVM | DeepSeek → Muse | Fase 0 |
| **3** | Transporte LAN (servidor Host, cliente WS/HTTP y descargas) | Backend JVM | DeepSeek → Muse | Fase 2 |
| **4** | Integración Android (servicio, NSD, caché y puente ExoPlayer) | Backend Android | DeepSeek → Muse | Fases 1 y 3 |
| **5** | Diseño de interfaz We Listen! (360 dp, gama baja) | **Diseño (sin código)** | Neon → Manuel | Fase 4 (o en paralelo tras Fase 2) |
| **6** | Frontend: descubrir, crear y unirse a sala | Frontend | DeepSeek → Muse | Fases 4 y 5 aprobada |
| **7** | Frontend: cola compartida, subida y calibración Bluetooth | Frontend | DeepSeek → Muse | Fase 6 |
| **8** | Endurecimiento en gama baja y Release v0.1 | QA / Release | Muse + DeepSeek → Manuel | Fase 7 |

---

## Detalle por fase

### Fase 0 — Estructura y documentos fundacionales
- **Tipo**: Estructura y arquitectura.
- **Alcance**:
  - `AGENTS.md`, `docs/ARQUITECTURA.md`, `docs/PLAN-FASES.md`, `docs/FASE-0.md`.
  - Creación del esqueleto del módulo `:local-room` (carpetas, `README.md`, `build.gradle.kts`, 3 interfaces justificadas) y carpetas base en `:app` sin lógica de producto.
- **Fuera de alcance**: lógica de negocio, servidor HTTP/WS, pantallas Compose, modificación de código upstream.
- **Entregable**: documentos aprobados por Manuel y estructura creada en el repo.
- **Criterio de "listo"**:
  - Documentos revisados y decisiones abiertas resueltas por Manuel.
  - `:local-room` reconocido por Gradle sin romper la compilación existente.

---

### Fase 1 — Poda offline y configuración de build We Listen!
- **Tipo**: Backend / Build.
- **Alcance**:
  - Eliminar dependencias pesadas o dependientes de internet/GMS: `youtubedl-android` y `play-services-code-scanner`.
  - Desactivar en build/runtime: telemetría (`InstallReporter`), auto-updater, descargador online, Release Radar, AI playlists y entrada de navegación al Live Jam online upstream.
  - Configurar `applicationId` propio de We Listen!, nombre de app, `localeFilters += "es"` y política de red controlada para LAN privada.
  - Actualizar `NOTICE` y créditos manteniendo intacta la atribución GPL-3.0 de LogaRhythm.
- **Fuera de alcance**: borrar archivos internos de `SyncManager` si genera demasiados cambios colaterales (basta desactivarlo y sacarlo de la navegación en esta fase); nada de UI nueva.
- **Entregable**: rama `fase/1-poda-offline` con build Android limpia y más ligera.
- **Criterio de "listo"**:
  - `./gradlew :app:assembleDebug` y `./gradlew :shared-core:test` en verde.
  - Reducción verificada del tamaño del APK respecto a la base upstream.
  - Verificación de que la app arranca offline sin errores de GMS ni peticiones salientes a internet.

---

### Fase 2 — Núcleo `:local-room`: modelos, protocolo, estado y reloj NTP
- **Tipo**: Backend JVM puro (sin Android).
- **Alcance**:
  - Modelos inmutables (`RoomInfo`, `RoomMember`, `RoomTrackMeta`, `QueueItem`, `PlaybackState`, `ClockEstimate`, `TrackTransferStatus`, `RoomSnapshot`).
  - Codec JSON de todos los mensajes WS y DTOs HTTP definidos en `docs/ARQUITECTURA.md`.
  - Máquina de estados del Host (`HostRoomStateMachine`): gestión de miembros, permisos estrictos (todos añaden; solo Host borra, reordena y controla reproducción), versión de cola y estado `TRACK_READY`.
  - `ClockSynchronizer`: cálculo de RTT/offset estilo NTP, ventana deslizante con filtro mínimo-RTT, proyección de `localStartMs` con `bluetoothOffsetMs` y cálculo de acción de deriva (`NONE`, `SPEED_ADJUST`, `HARD_SEEK`).
- **Fuera de alcance**: sockets reales, servidor HTTP, Android, UI.
- **Entregable**: módulo `:local-room` con dominio y lógica pura completa.
- **Criterio de "listo"**:
  - `./gradlew :local-room:test` en verde con cobertura de:
    - Permisos Host vs Cliente (un cliente no puede borrar/reordenar/pausar).
    - Sincronización de reloj con jitter simulado y valores atípicos.
    - Cálculo de arranque programado con y sin `bluetoothOffsetMs`.
    - Reglas de deriva (zona muerta ≤ 35 ms, micro-ajuste 35–250 ms, seek duro > 250 ms).
    - Round-trip JSON de todos los mensajes del protocolo.

---

### Fase 3 — Transporte LAN: servidor Host, cliente WS/HTTP y transferencias
- **Tipo**: Backend JVM puro (tests sobre `localhost`).
- **Alcance**:
  - Servidor embebido en el Host (Ktor CIO o la opción aprobada por Manuel): `/api/health`, `/api/join` (con rate limit de PIN), `HEAD/POST/GET /api/tracks/{sha256}` con soporte `Range`, `POST/GET /api/tracks/{sha256}/artwork`, y WebSocket `/ws`.
  - Validaciones de seguridad: solo IPs privadas RFC1918 + `127.0.0.1`, regex estricta de `sha256`, límite de 50 MB por audio / 256 KB por portada, límite de 2 descargas concurrentes.
  - Cliente OkHttp: unión con PIN, reconexión automática con backoff, bucle NTP periódico (ráfaga inicial + cada 15 s), subida deduplicada (`HEAD` → `POST` streaming), cola de descargas priorizada (actual → siguiente → resto) con reanudación `Range` y verificación `sha256`.
- **Fuera de alcance**: Android NSD, ForegroundService, ExoPlayer, UI.
- **Entregable**: cliente y servidor completos funcionando en `localhost` en `:local-room`.
- **Criterio de "listo"**:
  - `./gradlew :local-room:test` en verde con test de integración automatizado: **1 Host + 3 Clientes** en `localhost` donde un cliente sube una pista con portada, los otros dos la descargan automáticamente verificando `sha256`, reportan `TRACK_READY`, el Host emite `PLAY_SCHEDULED` y todos reciben la misma programación coherente.
  - Tests de rechazo: PIN incorrecto (`401`), token inválido, `sha256` malformado (path traversal), archivo > 50 MB.

---

### Fase 4 — Integración Android: servicio, NSD, caché y puente de reproducción
- **Tipo**: Backend Android (`:app/src/main/java/app/welisten/localroom/data/`).
- **Alcance**:
  - `LocalRoomService`: `ForegroundService` (`dataSync`/`mediaPlayback`) con notificación persistente, `WakeLock` y `WifiLock` para sobrevivir con pantalla apagada.
  - `NsdRoomDiscovery`: registro y descubrimiento `_welisten._tcp.` en LAN.
  - `RoomCacheStorage`: implementación de `TrackStorage` sobre `cacheDir/welisten_room/<roomId>/` con cuota 300 MB, LRU sobre pistas ya reproducidas y limpieza al salir de sala.
  - `LocalRoomPlaybackBridge`: implementación de `RoomPlaybackBridge` sobre `PlayerController` (carga de pista local, `prepare` + espera hasta `localStartMs`, micro-ajuste de velocidad `0.98x`/`1.02x` y seek duro).
  - Persistencia en DataStore: apodo de dispositivo, `bluetoothOffsetMs` (0–600 ms) y detección básica de salida Bluetooth activa.
  - Generación de payload QR (usando `zxing-core` ya incluido) y lectura de IP local WiFi/hotspot.
- **Fuera de alcance**: pantallas Compose de usuario final.
- **Entregable**: capa Android conectada vía Hilt y lista para ser consumida por ViewModels.
- **Criterio de "listo"**:
  - `./gradlew :app:testDebugUnitTest` y `./gradlew :local-room:test` en verde.
  - Tests unitarios/Robolectric de `RoomCacheStorage` (cuota y limpieza), `LocalRoomPlaybackBridge` (disparo programado y deriva) y serialización de payload QR.
  - Verificación de que el servicio inicia y cierra sin fugas de locks ni crash en API 26–35.

---

### Fase 5 — Diseño de interfaz We Listen! (sin implementación)
- **Tipo**: Diseño de producto y UI.
- **Alcance**:
  - Documento `docs/DISENO-UI.md` elaborado por Neon y aprobado por Manuel.
  - Especificación pantalla a pantalla para **360 dp de ancho** (Galaxy A12):
    1. Acceso a We Listen! dentro de la navegación de la app (sin pestañas píldora).
    2. Pantalla de entrada: crear sala / salas detectadas por mDNS / unirse por QR o IP+PIN.
    3. Sala activa: cabecera de sala (nombre, miembros, estado conexión/RTT), pista sonando, cola compartida (diferenciando acciones de Host vs Cliente) e indicadores discretos de descarga por canción.
    4. Selector de canciones desde la biblioteca local para añadir a la cola.
    5. Control de calibración de offset Bluetooth (en vivo, pasos ±10 ms / ±50 ms).
    6. Estados vacíos, errores de red (AP isolation, PIN incorrecto, desconexión) y placeholders pequeños.
- **Fuera de alcance**: escribir código Compose.
- **Entregable**: `docs/DISENO-UI.md` aprobado explícitamente por Manuel.
- **Criterio de "listo"**:
  - Visto bueno explícito de Manuel sobre flujos, textos en español y layout a 360 dp.

---

### Fase 6 — Frontend: descubrir, crear y unirse a sala
- **Tipo**: Frontend (Compose).
- **Alcance**:
  - Implementar en `app/.../localroom/ui/` las pantallas de entrada, creación de sala (QR + PIN + IP), lista de salas mDNS, unión manual IP+PIN y escáner QR 100% offline (CameraX + ZXing).
  - ViewModel conectado al backend de Fase 4.
- **Fuera de alcance**: cola compartida avanzada y calibración Bluetooth (Fase 7).
- **Entregable**: flujo completo para crear y entrar a una sala desde la app.
- **Criterio de "listo"**:
  - Tests de ViewModel y compilación en verde.
  - **Verificación visual de Muse**: capturas propias a **360 dp** sin desbordes de texto, sin pestañas píldora, placeholders pequeños y fiel al diseño de Fase 5.

---

### Fase 7 — Frontend: cola compartida, subida desde biblioteca y calibración Bluetooth
- **Tipo**: Frontend (Compose).
- **Alcance**:
  - Vista de sala activa con pista actual, portada, artista y cola compartida.
  - Acciones exclusivas de Host (borrar, reordenar, play/pause/seek/next) ocultas o deshabilitadas limpiamente para Clientes.
  - Selector desde la biblioteca local para subir canciones a la cola con progreso de subida/descarga.
  - Panel/hoja de calibración en vivo de retardo Bluetooth por usuario.
- **Fuera de alcance**: nuevas features fuera del diseño aprobado (chat, reacciones, historial online).
- **Entregable**: experiencia completa de We Listen! lista para pruebas de campo.
- **Criterio de "listo"**:
  - Tests en verde.
  - **Verificación visual de Muse**: capturas propias a **360 dp** en estados vacío, cargando, descargando, reproduciendo (Host y Cliente) y calibración Bluetooth.

---

### Fase 8 — Endurecimiento en gama baja y Release v0.1
- **Tipo**: QA en dispositivo real y empaquetado.
- **Alcance**:
  - Prueba real con al menos 2 teléfonos (uno gama baja 360 dp) en dos escenarios: WiFi local sin internet y hotspot creado por el Host sin datos móviles.
  - Medición de precisión de sincronización, estabilidad con pantalla apagada (> 20 min), reconexión tras apagar/encender WiFi y consumo de memoria/almacenamiento.
  - Revisión de cumplimiento GPL-3.0 (`LICENSE`, `NOTICE`, pantalla Acerca de, código fuente publicado).
  - Generación de APK release (`arm64-v8a`, `armeabi-v7a`).
- **Entregable**: informe de QA de Muse + tag `v0.1.0-welisten` + APK firmado.
- **Criterio de "listo"**:
  - Sincronización estable percibida al unísono (deriva objetivo < 35 ms tras arranque).
  - Cero crashes en sesión continua de 20+ minutos.
  - Aprobación final de Manuel para merge y release.
