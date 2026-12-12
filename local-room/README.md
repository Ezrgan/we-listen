# `:local-room`

Módulo Kotlin JVM puro para la lógica de sala local de **We Listen!**.

## Responsabilidades
- Modelos inmutables de sala, miembros, cola compartida y estado de reproducción (`model/`).
- Protocolo JSON sobre WebSocket y contratos HTTP (`protocol/`).
- Máquina de estados de sala y reglas de permisos Host vs Cliente (`state/`).
- Sincronización de reloj estilo NTP con filtro mínimo-RTT y cálculo de arranque/deriva (`clock/`).
- Transferencia deduplicada de audio y portadas por `sha256` (`transfer/`).
- Servidor embebido (Host) y cliente HTTP/WS (Cliente) sobre red local (`transport/`).

## Fronteras (no romper)
- **Sin dependencias de Android** (`android.*`, `androidx.*`).
- **Sin dependencia de `:shared-core`** ni de `SyncManager.kt` upstream.
- Toda lógica debe ser verificable mediante tests JVM rápidos (`./gradlew :local-room:test`).

Ver [docs/ARQUITECTURA.md](../docs/ARQUITECTURA.md) y [docs/PLAN-FASES.md](../docs/PLAN-FASES.md).
