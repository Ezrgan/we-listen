# Fase 0 — Estructura del proyecto

Este documento describe la estructura inicial de carpetas, módulos e interfaces creada para **We Listen!** junto al código upstream de LogaRhythm, **sin lógica de producto**.

---

## 1. Principios de organización

1. **Separación de código propio vs upstream**:
   - El código heredado de LogaRhythm permanece en `com.yasinjahantigh.logarhythm.*` (módulos `:shared-core` y `:app`) para minimizar conflictos y mantener clara la autoría GPL-3.0.
   - Todo código nuevo de We Listen! vive bajo el paquete `app.welisten.localroom.*`:
     - En el nuevo módulo JVM puro **`:local-room`** para protocolo, estado, reloj y transporte.
     - En **`:app`** (`app/src/main/java/app/welisten/localroom/`) para la integración Android y, a partir de la Fase 6, la interfaz Compose.
2. **Solo abstracciones justificadas**:
   - En Fase 0 solo se crean **3 interfaces** donde existe variación real entre Android y tests JVM deterministas:
     1. `MonotonicClock` — `SystemClock.elapsedRealtime()` en Android vs reloj controlado en tests.
     2. `TrackStorage` — caché en disco (`cacheDir`) en Android vs almacenamiento temporal en tests.
     3. `RoomPlaybackBridge` — puente hacia `PlayerController` (ExoPlayer) en Android vs reproductor falso en tests.
   - Ninguna otra interfaz especulativa se crea por adelantado.

---

## 2. Árbol de estructura propuesta (y creada en Fase 0)

```text
repo/
├── AGENTS.md                                   # Reglas del proyecto para todos los agentes
├── settings.gradle.kts                         # Incluye :local-room junto a :shared-core, :app, :desktop
├── docs/
│   ├── ARQUITECTURA.md                         # Arquitectura técnica completa
│   ├── PLAN-FASES.md                           # Plan cerrado por fases (backend / diseño / frontend)
│   └── FASE-0.md                               # Este documento
│
├── local-room/                                 # NUEVO módulo Kotlin JVM puro (sin Android)
│   ├── README.md                               # Propósito y límites del módulo
│   ├── build.gradle.kts                        # Configuración Gradle (kotlin-jvm, coroutines, okhttp, junit)
│   └── src/
│       ├── main/kotlin/app/welisten/localroom/
│       │   ├── clock/
│       │   │   └── MonotonicClock.kt           # Interfaz de reloj monotónico (testable)
│       │   ├── model/                          # (Fase 2) DTOs y estado inmutable de sala
│       │   ├── protocol/                       # (Fase 2) Mensajes JSON WS/HTTP
│       │   ├── state/                          # (Fase 2) Máquina de estados de sala y permisos
│       │   ├── transfer/
│       │   │   └── TrackStorage.kt             # Interfaz de almacenamiento de pistas y portadas
│       │   └── transport/
│       │       └── RoomPlaybackBridge.kt       # Interfaz puente hacia el reproductor local
│       └── test/kotlin/app/welisten/localroom/ # (Fases 2-3) Tests unitarios y de integración JVM
│
└── app/src/main/java/app/welisten/localroom/   # NUEVO adaptador Android de We Listen!
    ├── README.md                               # Reglas de frontera (data/ vs ui/)
    ├── data/                                   # (Fase 4) LocalRoomService, NSD, caché, puente PlayerController
    └── ui/                                     # (Fases 6-7) BLOQUEADO hasta diseño aprobado en Fase 5
```

---

## 3. Dependencias de `:local-room`

En Fase 0, `local-room/build.gradle.kts` replica la configuración JVM de `:shared-core` (Java 11 target, Kotlin JVM toolchain 21) usando únicamente librerías ya presentes en `gradle/libs.versions.toml`:
- `kotlinx-coroutines-core`
- `okhttp`
- `org.json` (`compileOnly` en main / `testImplementation` en tests, igual que `:shared-core`)
- `junit`, `kotlinx-coroutines-test`, `mockwebserver` en `testImplementation`

Las dependencias del servidor embebido (Ktor Server CIO, si Manuel aprueba la recomendación) se agregarán al iniciar la **Fase 3**, no antes.

---

## 4. Criterio de cierre de Fase 0

- [x] `AGENTS.md` creado con metodología, roles, reglas de gama baja y licencia GPL-3.0.
- [x] `docs/ARQUITECTURA.md` creado con evaluación de LogaRhythm, módulos, protocolo, sincronización y seguridad.
- [x] `docs/PLAN-FASES.md` creado con fases cerradas separando backend, diseño y frontend.
- [x] `docs/FASE-0.md` y estructura de carpetas/módulo creados sin lógica de producto.
- [ ] Visto bueno de Manuel sobre decisiones abiertas antes de abrir Fase 1 / Fase 2.
