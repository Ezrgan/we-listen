# AGENTS.md — Reglas del proyecto We Listen!

Este archivo define las reglas de trabajo para todos los agentes que participen en **We Listen!**.
Leer antes de tocar cualquier archivo del repositorio.

---

## 1. Qué es We Listen!

Aplicación Android para escuchar música sincronizada en red local (WiFi o hotspot), **sin internet**, diseñada para el contexto de Cuba (datos móviles caros y teléfonos de gama baja como caso principal).

- **Base**: Fork de [LogaRhythm](https://github.com/Yasinjahantigh/LogaRhythm-Android) v3.0.0 (GPL-3.0, Kotlin, Jetpack Compose, Media3/ExoPlayer, Room, Hilt).
- **Alcance principal**: Sala local con 1 Host y N Clientes, cola compartida en el Host (todos suben canciones desde su biblioteca; solo el Host borra, reordena y controla la reproducción), descarga automática de audio + metadatos + portada al resto de la sala antes de sonar, sincronización de reloj estilo NTP y compensación fija de retardo Bluetooth por persona.

---

## 2. Roles del equipo

| Rol | Responsable | Qué hace | Qué NO hace |
| :--- | :--- | :--- | :--- |
| **Producto** | **Manuel** | Aprueba arquitectura, alcance, diseños de UI, decisiones abiertas y merges a `main`. | — |
| **Arquitectura y Diseño** | **Neon** | Redacta arquitectura, planes por fases, contratos y diseños de UI previos a implementación. | No implementa código de producto ni escribe pantallas sin encargo explícito. |
| **Dirección y QA** | **Muse** | Dirige la ejecución fase a fase, revisa código, corre tests, valida en emulador/dispositivo (capturas propias a **360 dp**) y coordina merges. | No salta fases ni aprueba UI sin diseño previo. |
| **Implementación** | **DeepSeek** | Implementa código y tests siguiendo estrictamente la fase cerrada, los contratos y el diseño aprobado. | No inventa features, no rediseña arquitectura ni cambia pantallas por su cuenta. |

---

## 3. Metodología de trabajo (innegociable)

1. **Diseño primero**: Ninguna fase de frontend/UI se implementa sin un documento de diseño aprobado por Manuel.
2. **Fases cerradas una a una**: Backend y frontend van en fases separadas. No se empieza la fase `N+1` hasta que la fase `N` cumpla su criterio de "listo" verificado por Muse.
3. **Gama baja como caso principal**:
   - Referencia de diseño y rendimiento: **Samsung Galaxy A12** (ancho **360 dp**, 3 GB RAM, 32 GB almacenamiento, Android 10–12).
   - Placeholders pequeños y discretos.
   - **Nada de pestañas píldora (pill tabs)**.
   - Evitar animaciones costosas, bitmaps sin redimensionar y recomposiciones innecesarias en Compose.
4. **Sin sobreingeniería**: Introducir interfaces o abstracciones solo donde exista variación real (ej. `MonotonicClock` para tests deterministas, `RoomPlaybackBridge` para desacoplar de ExoPlayer). Si solo hay una implementación y no necesita doble de test, usar clase concreta.
5. **Ramas y merge a `main`**:
   - Cada fase se desarrolla en su propia rama (`fase/0-estructura`, `fase/1-protocolo`, etc.).
   - **Merge a `main` solo con tests en verde** y **aviso previo a Manuel antes de tocar `main`**.
   - Prohibido `push --force` sobre `main`.

---

## 4. Qué NO tocar sin permiso explícito

- **UI de We Listen!**: Prohibido crear o modificar pantallas/componentes de sala local sin diseño aprobado por Manuel.
- **Rama `main`**: No hacer commit directo ni merge sin aviso previo a Manuel y verificación de tests por Muse.
- **`SyncManager.kt` y Live Jam online de LogaRhythm**: No extender ni mezclar la lógica de sala local dentro del código de sincronización en la nube upstream (`app/.../data/sync/SyncManager.kt` tiene >2,000 líneas acopladas al servidor Cloudflare). Toda lógica de We Listen! vive aislada en `:local-room` y en `app/.../localroom/`.
- **Esquema de Room (`MusicDatabase.kt`)**: No modificar entidades ni versiones sin migración explícita y test de migración en verde.
- **`PlaybackService.kt` / `PlayerController.kt`**: Solo cambios mínimos, aditivos y justificados para el puente de reproducción sincronizada.
- **Licencia y créditos (`LICENSE`, `NOTICE`, `THIRD_PARTY_NOTICES`)**: Nunca eliminar ni alterar el aviso de copyright upstream. Solo añadir créditos propios donde corresponda.
- **Módulos fuera de alcance (`:desktop`, `server/`)**: No tocarlos; están congelados para este proyecto.

---

## 5. Licencia GPL-3.0 y atribución upstream

LogaRhythm está licenciado bajo **GNU General Public License v3.0 (GPL-3.0)** (`Copyright 2026 Yasin Jahan Tigh`).

Obligaciones para todo el equipo:
1. **We Listen! hereda GPL-3.0**: cualquier código nuevo o modificado distribuido en el APK queda bajo GPL-3.0.
2. **Atribución intacta**: conservar `LICENSE`, `NOTICE` y `THIRD_PARTY_NOTICES` visibles en el repo y en la pantalla "Acerca de" de la app, indicando claramente que es una obra derivada de LogaRhythm.
3. **Código fuente disponible**: cada vez que se distribuya un APK de We Listen!, el código fuente correspondiente debe estar disponible bajo GPL-3.0.
4. **Librerías nuevas**: verificar que cualquier dependencia agregada sea compatible con GPL-3.0 (Apache-2.0, MIT, BSD, GPL-3.0).

---

## 6. Convenciones del repositorio

- **Idioma**:
  - Documentación técnica, mensajes de commit, issues y textos de UI de We Listen!: **español**.
  - Nombres de paquetes, clases, funciones, tests y protocolo JSON: **inglés** (coherente con el código Kotlin existente).
- **Estilo Kotlin**: `kotlin.code.style=official` (ya configurado en `gradle.properties`).
- **Tests**:
  - `:local-room` es un módulo Kotlin JVM puro: toda lógica de protocolo, estado de sala, sincronización de relojes y colas debe tener tests unitarios rápidos (`./gradlew :local-room:test`) usando `junit` y `kotlinx-coroutines-test`, sin depender de Android.
  - `:app` usa Robolectric/JUnit para adaptadores Android y verificación visual de Muse a 360 dp para fases de UI.
- **Commits**: formato convencional en español (`docs: ...`, `feat(local-room): ...`, `fix(sync): ...`, `test(local-room): ...`).

---

## 7. Documentos de referencia

Antes de empezar cualquier tarea, consultar:
- [docs/ARQUITECTURA.md](docs/ARQUITECTURA.md) — evaluación de la base, módulos, protocolo, sincronización y seguridad.
- [docs/PLAN-FASES.md](docs/PLAN-FASES.md) — secuencia de fases cerradas (backend y frontend) y criterios de "listo".
- [docs/FASE-0.md](docs/FASE-0.md) — estructura inicial de módulos y paquetes.
- [.agents/skills/](.agents/skills/) — skills operativas del proyecto (`build-y-tests`, `backend-local-room`, `integracion-android-media3-room`, `poda-upstream`, `frontend-compose-logarhythm`, `verificacion-fase`); leer la skill correspondiente antes de actuar.
