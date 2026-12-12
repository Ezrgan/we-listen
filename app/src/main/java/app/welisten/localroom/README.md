# Adaptador Android de We Listen! (`app.welisten.localroom`)

Este paquete contiene únicamente el código Android específico de **We Listen!**, separado del código upstream de LogaRhythm (`com.yasinjahantigh.logarhythm.*`).

## Subpaquetes
- `data/` *(Fase 4)*: `LocalRoomService` (ForegroundService + WifiLock/WakeLock), `NsdRoomDiscovery` (mDNS), `RoomCacheStorage`, `LocalRoomPlaybackBridge` (puente a `PlayerController`), módulo Hilt y preferencias de sala (DataStore).
- `ui/` *(Fases 6–7)*: **BLOQUEADO** hasta que el documento `docs/DISENO-UI.md` de la Fase 5 esté aprobado por Manuel. No crear pantallas ni componentes Compose aquí antes de esa aprobación.
