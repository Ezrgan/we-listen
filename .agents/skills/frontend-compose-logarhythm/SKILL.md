---
name: frontend-compose-logarhythm
description: >-
  Cómo construir pantallas y componentes Jetpack Compose en We Listen! adoptando el
  sistema visual, tema, navegación y patrones reales de LogaRhythm, respetando el target
  gama baja (360 dp), placeholders pequeños y la prohibición de pestañas píldora. Usar por
  Hydrogen en Fases 6 y 7 (y como referencia de Neon en Fase 5).
---

# Frontend Compose en LogaRhythm / We Listen!

## 1. Regla previa obligatoria (puerta de diseño)

**Prohibido crear o modificar pantallas en `app/src/main/java/app/welisten/localroom/ui/` antes de que `docs/DISENO-UI.md` (Fase 5) esté aprobado por Manuel.**
Al implementar Fases 6 y 7, ceñirse estrictamente a ese diseño y no inventar pantallas, flujos ni features extra.

## 2. Dónde vive el código de UI

- **UI propia de We Listen!**: `app/src/main/java/app/welisten/localroom/ui/` (pantallas, componentes de sala y `@HiltViewModel` de sala).
- **Código upstream a reutilizar (sin duplicar ni reescribir)**:
  - Tema: `com.yasinjahantigh.logarhythm.ui.theme` (`LogaRhythmTheme`, paleta *Ink & Ember* en `Color.kt`, formas en `Shape.kt`, tipografía en `Typography.kt`).
  - Design system: `com.yasinjahantigh.logarhythm.ui.designsystem` (`AppMotion`, `LocalPlaybackBottomPadding`).
  - Componentes reutilizables: `com.yasinjahantigh.logarhythm.ui.components` (`ArtworkImage`, `MetaText`, etc.).
  - Navegación: `com.yasinjahantigh.logarhythm.ui.navigation` (`NavDestination`, `MusicNavGraph`, `MusicBottomBar`).
- **Textos de UI**: todos los textos visibles de We Listen! van en **español** en `app/src/main/res/values-es/strings.xml` (con fallback en `values/strings.xml`), nunca hardcodeados en los `@Composable`.

## 3. Convenciones reales del codebase

### Tema y colores
- Usar siempre `MaterialTheme.colorScheme.*`, `MaterialTheme.typography.*` y `MaterialTheme.shapes.*`. **Nunca hardcodear colores hex** (la app soporta modos *dark*, *light*, *oled*, *album_art*, *wallpaper* y *presets* mediante `LogaRhythmTheme`).
- Jerarquía de superficies Material 3 que usa LogaRhythm: `background` → `surfaceContainerLow` → `surfaceContainer` → `surfaceContainerHigh` → `surfaceContainerHighest`, con bordes finos `outlineVariant.copy(alpha = 0.45f..0.55f)`.

### Navegación y padding inferior
- Registrar nuevas rutas como constantes en `NavDestination.kt` y composables en `MusicNavGraph.kt`, usando `launchSingleTop = true` cuando corresponda.
- Respetar **`LocalPlaybackBottomPadding.current`** como `contentPadding` inferior en listas (`LazyColumn`) y pantallas con scroll, para que el mini reproductor + barra inferior (`MusicDock`) nunca tapen el último ítem ni los botones de acción.

### Estado y ViewModels
- Patrón estándar del repo (ver `LibraryViewModel.kt`):
  - `@HiltViewModel class ...ViewModel @Inject constructor(...) : ViewModel()`
  - Estado único inmutable expuesto como `StateFlow<...UiState>` (`_uiState = MutableStateFlow(...)`, `val uiState = _uiState.asStateFlow()`).
  - Eventos de una sola vez (errores de red, snackbars) vía `Channel<...>(Channel.BUFFERED)` + `receiveAsFlow()`.
  - En Compose: `hiltViewModel()` y **`collectAsStateWithLifecycle()`** (nunca `collectAsState()` sin lifecycle).
- El proyecto activa `ComposeFeatureFlag.StrongSkipping` en `app/build.gradle.kts`: mantener los modelos de `UiState` inmutables (`data class` con `List` inmutable o primitivos) y pasar lambdas estables para evitar recomposiciones innecesarias.

### Portadas e imágenes
- Reutilizar `ArtworkImage(uri, fallbackKey, ...)` de `ui/components/Artwork.kt` cuando aplique, o `AsyncImage` de Coil con tamaño explícito (`Modifier.size(48.dp)` / `56.dp`) para no decodificar bitmaps grandes en RAM.

## 4. Restricciones innegociables de We Listen! (gama baja 360 dp)

Referencia física: **Samsung Galaxy A12** (**360 dp de ancho**, 3 GB RAM, Android 10–12).

1. **Nada de pestañas píldora (pill tabs)**:
   - Aunque `MusicDock` / `SearchPill` del upstream usen formas píldora, **en las pantallas de We Listen! están prohibidas las pestañas píldora**. Usar tabs estándar con indicador inferior, botones/segmentos compactos sobrios o navegación lineal simple según `docs/DISENO-UI.md`.
2. **Placeholders pequeños y discretos**:
   - Estados vacíos, carga de salas mDNS o descarga de canciones usan íconos y bloques compactos (sin ilustraciones gigantes ni skeletons que ocupen media pantalla).
   - El progreso de descarga por canción en la cola debe ser un indicador discreto en la fila (barra fina o badge compacto).
3. **Layout seguro a 360 dp**:
   - Padding horizontal de pantalla: `12.dp`–`16.dp` (nunca excesivo).
   - Todos los textos de título, artista, nombre de sala o dispositivo llevan `maxLines = 1` (o `2` donde el diseño lo indique) + `overflow = TextOverflow.Ellipsis`.
   - En `Row` con título + acciones/badges, aplicar `Modifier.weight(1f)` al bloque de texto para que nunca empuje ni corte los botones.
   - Botones de acción con área táctil mínima de `48.dp` y etiquetas cortas en español que no se partan en 2 líneas feas a 360 dp.
   - Evitar filas con más de 2–3 controles horizontales apretados; preferir menú contextual (`DropdownMenu`) para acciones secundarias del Host.
4. **Rendimiento en gama baja**:
   - Evitar `shadow` grandes con blur, `animateContentSize` en cada fila de `LazyColumn`, shaders o animaciones continuas (shimmers/ondas).
   - Siempre asignar `key = { it.itemId }` en `LazyColumn` de cola y listas de canciones/salas.
   - Separar acciones de **Host** vs **Cliente** limpiamente: controles exclusivos del Host (borrar, reordenar, play/pause/seek/next) se ocultan o deshabilitan según `isHost` en `UiState`.

## 5. Previews y verificación local

- Añadir `@Preview(widthDp = 360, heightDp = 760, showBackground = true)` en cada pantalla nueva para estados clave (vacío, cargando, Host, Cliente, error) envueltos en `LogaRhythmTheme`.
- Verificar que `:app:assembleDebug`, `:app:testDebugUnitTest` y `:app:lintDebug` pasan (usar skill `build-y-tests`).

## 6. Errores a evitar

- **Crear UI antes de la Fase 5 aprobada** o saltarse el diseño de `docs/DISENO-UI.md`.
- **Meter pestañas píldora o filtros en chips píldora** en pantallas de We Listen!.
- **Olvidar `LocalPlaybackBottomPadding`**: el mini reproductor tapa la parte inferior de la cola o el botón de añadir canción.
- **Usar `Modifier.fillMaxWidth()` sin `weight(1f)` dentro de un `Row`** o textos sin `TextOverflow.Ellipsis`: a 360 dp rompen el layout.
- **Mezclar lógica de red/sockets o llamadas directas a `PlayerController` en Composables**: todo pasa por el ViewModel y los repositorios de Fase 4.
- **Modificar `SyncScreen.kt` o pantallas de Live Jam online upstream** para meter We Listen!.
