---
name: verificacion-fase
description: >-
  Procedimiento de QA y cierre de fase para Muse: revisar alcance y fronteras, ejecutar
  tests en verde, verificar UI a 360 dp con capturas propias, comprobar licencia GPL-3.0,
  entregar reporte seco a Manuel y coordinar el merge a main solo tras aviso previo.
  Usar por Muse al revisar y cerrar cualquier fase de We Listen!.
---

# Verificación y cierre de fase (Muse)

## 1. Antes de empezar la verificación

1. Leer el criterio de "listo" exacto de la fase en `docs/PLAN-FASES.md` y las restricciones en `AGENTS.md`.
2. Confirmar que el trabajo está en la rama de fase correspondiente (`fase/1-poda-offline`, `fase/2-nucleo-local-room`, etc.) y **nunca directo sobre `main`**.
3. Revisar el diff contra `main` (`git diff --stat main...HEAD`) para verificar **alcance cerrado**:
   - ¿Se tocó algo fuera de fase? (ej. UI antes de Fase 5 aprobada, `:desktop`, `server/`, `SyncManager.kt`, `MusicDatabase.kt` sin migración).
   - ¿Se rompió alguna frontera? (`:local-room` importando `android.*` o `:shared-core`; código nuevo fuera de `app.welisten.localroom.*`).
   - ¿Hay sobreingeniería innecesaria o archivos temporales (`local.properties`, logs)?

## 2. Verificación técnica (tests y build)

Usar la skill `build-y-tests` (siempre con `--no-daemon`, `--max-workers=2` y heap contenido).

Ejecutar según el tipo de fase:
- **Fase 1 (poda)**: `:app:assembleDebug`, `:shared-core:test`, `:app:testDebugUnitTest`, `:app:lintDebug`; medir reducción de tamaño del APK y comprobar ausencia de llamadas de red automáticas / `youtubedl` / GMS.
- **Fases 2 y 3 (`:local-room`)**: `:local-room:test` (confirmar que los tests cubren permisos Host vs Cliente, NTP con jitter/outliers, deriva 35/250 ms, round-trip JSON y, en Fase 3, integración 1 Host + 3 Clientes + rechazos de seguridad).
- **Fase 4 (integración Android)**: `:local-room:test`, `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:lintDebug`.
- **Fases 6 y 7 (frontend)**: `:app:testDebugUnitTest`, `:app:assembleDebug`, `:app:lintDebug` + **verificación visual a 360 dp** (sección 3).
- **Fase 8 (release)**: pruebas en dispositivos reales (2+ teléfonos, uno gama baja 360 dp, WiFi sin internet y hotspot sin datos, > 20 min con pantalla apagada, deriva < 35 ms, APK release `arm64-v8a` + `armeabi-v7a`).

**Regla estricta**: nunca confiar solo en lo que reportó el implementador; Muse ejecuta los comandos y comprueba los resultados directamente.

## 3. Verificación visual a 360 dp (Fases 6, 7 y 8)

Obligatorio antes de aprobar cualquier fase de frontend:
1. Contrastar pantalla por pantalla contra `docs/DISENO-UI.md` aprobado por Manuel.
2. Obtener **capturas propias a 360 dp de ancho** (emulador/dispositivo configurado a `360x800 dp` / `720x1600 px @ 320 dpi`, perfil Galaxy A12, o render de verificación equivalente si no hay emulador en la VM, dejando constancia explícita del método usado).
3. Checklist visual obligatorio en cada captura:
   - [ ] Cero pestañas píldora (pill tabs) en pantallas de We Listen!.
   - [ ] Placeholders pequeños y discretos.
   - [ ] Sin desbordes, cortes ni solapamientos de texto en español a 360 dp.
   - [ ] Sin elementos tapados por el mini reproductor / `MusicDock` (`LocalPlaybackBottomPadding`).
   - [ ] Diferenciación clara de acciones **Host vs Cliente** (Cliente no ve/puede activar controles privilegiados).
   - [ ] Estados cubiertos: vacío, cargando/descargando, reproduciendo (Host y Cliente), error de red y (en Fase 7) calibración Bluetooth.

## 4. Checklist transversal (todas las fases)

- [ ] Licencia GPL-3.0 intacta: `LICENSE`, `NOTICE`, `THIRD_PARTY_NOTICES` sin pérdida de atribución a LogaRhythm; cualquier dependencia nueva es compatible con GPL-3.0.
- [ ] Idioma: textos de UI, docs y mensajes de commit en español; código, tests y protocolo JSON en inglés.
- [ ] Sin credenciales ni archivos de entorno (`local.properties`, `~/.gradle/gradle.properties`) en el diff.

## 5. Reporte seco a Manuel y protocolo de merge

Entregar a Manuel un reporte breve, factual y sin adornos:
- **Fase y rama**: nombre de fase, rama y commit HEAD.
- **Veredicto**: `LISTO PARA MERGE` o `BLOQUEADO` (con lista puntual de fallos a corregir por DeepSeek/Hydrogen).
- **Evidencia**: comandos exactos ejecutados + resultado (ej. `N tests, 0 fallos`), tamaño de APK (si aplica) y capturas a 360 dp (si es UI).
- **Criterio de "listo"**: tabla corta ✓/✗ contra cada punto de `docs/PLAN-FASES.md`.
- **Aviso de merge**: pedir/confirmar visto bueno explícito de Manuel **antes** de hacer merge a `main`.

Reglas de merge:
- **Prohibido** hacer merge a `main` con tests en rojo o sin aviso previo a Manuel.
- **Prohibido** `git push --force` sobre `main`.
- No abrir la fase `N+1` hasta cerrar la fase `N` (salvo paralelismo explícitamente aprobado por Manuel).

## 6. Errores a evitar

- **Aprobar una fase sin ejecutar los tests personalmente**.
- **Aprobar UI sin diseño previo de Fase 5** o sin capturas reales a 360 dp.
- **Dejar pasar "pequeñas" salidas de alcance** (refactorizaciones en código upstream no pedidas, nuevas features fuera del plan).
- **Hacer merge a `main` antes de avisar a Manuel**.
- **Escribir reportes largos o vagos** ("todo se ve bien") en lugar de evidencia seca con comandos, conteo de tests y checklist del plan.
