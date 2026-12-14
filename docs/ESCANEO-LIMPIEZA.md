# Escaneo de limpieza y rendimiento — We Listen!

Auditoría del repositorio tras la Fase 1 (`merge: Fase 1 poda offline`) para identificar todo lo heredado de **LogaRhythm** que **no hace falta en We Listen!** o que **degrada el rendimiento en gama baja** (referencia: **Samsung Galaxy A12**, 360 dp, 3 GB RAM, Android 10–12).

> [!NOTE]
> Este documento sigue las reglas de `AGENTS.md` y `.agents/skills/poda-upstream/SKILL.md`:
> - No modificar `SyncManager.kt` para extenderlo ni borrar entidades de `MusicDatabase.kt` (v16) sin migración.
> - Conservar intactos `LICENSE`, `NOTICE` y `THIRD_PARTY_NOTICES` (GPL-3.0).
> - Módulos `:desktop` y `server/` permanecen congelados fuera de alcance.

---

## Resumen ejecutivo (ordenado por impacto)

| Prioridad | Impacto principal | Hallazgo |
| :---: | :--- | :--- |
| **P0** | Experiencia / Marca / Red | Siguen activos en UI flujos online, telemetría y promoción upstream (`MainActivity`, `MainScreen`, `SettingsScreen`, `HomeScreen`, `AudioOutputPickerSheet`). |
| **P0** | Rendimiento gama baja | APK probado en `debug` sin R8/shrinker/Baseline Profile + animaciones infinitas activas en reposo (`PlayerBackdrop`, `EqualizerVisualizer`) + recomposiciones desde raíz por `album_art`. |
| **P1** | Marca visible | Decenas de cadenas visibles con `"LogaRhythm"` / `"لوگاریتم"`, sin `values-es/strings.xml`, y idioma `"es"` sin soportar en `MainActivity.attachBaseContext`. |
| **P1** | Navegación / Tamaño | Pantallas y funciones ajenas a We Listen! siguen registradas en `MusicNavGraph` y `SettingsScreen` (`DownloadScreen`, `StatsScreen`, `LibraryToolsScreen`, `ThemeScreen`, `EqualizerScreen`, `FloatingLyrics`, `LyricVideoExporter`, `ShareCardGenerator`). |
| **P2** | Tamaño APK / RAM / DEX | Dependencias y recursos pesados innecesarios (`material-icons-extended`, `glance` 3 widgets, `work-runtime` + `hilt-work`, 12 fuentes `.ttf` ~740 KB con `Vazirmatn` por defecto). |

---

## 1. Pantallas y navegación que no pertenecen a We Listen!

Ordenado de mayor a menor impacto en flujo de usuario y superficie de código innecesaria:

### 1.1. Diálogo promocional de LogaRhythm Desktop en el arranque
- **Dónde está**: [MainScreen.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/ui/MainScreen.kt#L307-L368) (`hideDesktopPromo` / `AlertDialog` con enlace a `https://github.com/Yasinjahantigh/LogaRhythm-Android/releases/latest`).
- **Qué se tira o desactiva**: Eliminar el `AlertDialog` completo de `MainScreen.kt` y el estado `hideDesktopPromoDialog` en `PlayerViewModel`.
- **Riesgo**: Bajo (UI aislada).
- **Prioridad**: **P0**.

### 1.2. Pantallas y hojas de telemetría/actualización en el arranque (`MainActivity`)
- **Dónde está**: [MainActivity.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/MainActivity.kt#L153-L184) y [MainActivity.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/MainActivity.kt#L262-L314):
  - `UpdateDialogHost` (auto-updater desactivado en build pero montado en composición).
  - `PrivacyConsentSheet` (pide consentimiento de crash upload y estadísticas semanales).
  - `ShakeDetector` + `ShakeBugReportSheet` + `DiagnosticLogViewerSheet` (escucha acelerómetro en cada `ON_RESUME` y envía reportes vía `installReporter.sendUserReport`).
- **Qué se tira o desactiva**: Desconectar y eliminar `UpdateDialogHost`, `PrivacyConsentSheet`, `ShakeDetector` y `ShakeBugReportSheet` de `MainActivity.kt` (y sus inyecciones `updateManager`, `installReporter` si no se usan en UI).
- **Riesgo**: Bajo (solo desconecta listeners y modales de arranque).
- **Prioridad**: **P0**.

### 1.3. Ruta y pantalla de descargas online (`ROUTE_DOWNLOAD`)
- **Dónde está**:
  - [NavDestination.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/ui/navigation/NavDestination.kt#L76-L81) (`ROUTE_DOWNLOAD`, `ROUTE_DOWNLOAD_WITH_ARGS`, `createDownloadRoute`).
  - [MusicNavGraph.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/ui/navigation/MusicNavGraph.kt#L70-L72), [#L98-L100](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/ui/navigation/MusicNavGraph.kt#L98-L100), [#L153-L155](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/ui/navigation/MusicNavGraph.kt#L153-L155), [#L161-L177](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/ui/navigation/MusicNavGraph.kt#L161-L177).
  - [MainScreen.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/ui/MainScreen.kt#L73-L79) (`shareEventSeq` navega a `ROUTE_DOWNLOAD`).
  - [SettingsScreen.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/settings/SettingsScreen.kt#L1707-L1715) (`SettingsQuickShortcutsGrid` muestra botón `settings_download_title` cuando `onDownload != null`).
  - Carpeta completa [feature/download/](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/download).
- **Qué se tira o desactiva**: Quitar `ROUTE_DOWNLOAD` de `MusicNavGraph` y quitar el acceso `onDownload` de `SettingsScreen`, `HomeScreen` y `SearchScreen`.
- **Riesgo**: Bajo (ya está deshabilitado por flag en `build.gradle.kts`, solo falta limpiar rutas y accesos).
- **Prioridad**: **P1**.

### 1.4. Sección de dispositivos Live Jam online en `AudioOutputPickerSheet` y `MainScreen`
- **Dónde está**:
  - [AudioOutputPickerSheet.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/player/AudioOutputPickerSheet.kt#L277-L310) (`sync_tab_devices`, `player_devices_not_paired`, `player_devices_no_peers`).
  - [MainScreen.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/ui/MainScreen.kt#L83-L108) (`remotePeers`, `controlledRemoteId`, `passiveRemotePeer`, `sendRemoteCommand`).
- **Qué se tira o desactiva**: Ocultar el bloque de dispositivos remotos de `SyncManager` en `AudioOutputPickerSheet` y dejar de observar `remotePeers` en `MainScreen` (para que no se confunda con la sala local We Listen! que irá en su propia UI en Fases 5–7).
- **Riesgo**: Bajo-Medio (desconectar el binding de UI sin tocar `SyncManager.kt`).
- **Prioridad**: **P0**.

### 1.5. Onboarding y Guía de funciones (`FeatureGuideSheet`) de LogaRhythm
- **Dónde está**:
  - [OnboardingScreen.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/onboarding/OnboardingScreen.kt#L95-L120) ("Welcome to LogaRhythm" y features del reproductor).
  - [HomeScreen.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/home/HomeScreen.kt#L275-L279) (`FeatureSpotlightBanner` → `FeatureGuideSheet`).
  - [FeatureGuideSheet.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/ui/components/FeatureGuideSheet.kt#L78-L120) (lista Live Jam, Account, Release Radar, Downloader, Desktop, AI, etc.).
- **Qué se tira o desactiva**: Ocultar `FeatureSpotlightBanner` en `HomeScreen` y `SettingsScreen`, y simplificar `OnboardingScreen` a permisos de audio + bienvenida de We Listen! (cuando toque en Fase 6/7).
- **Riesgo**: Bajo.
- **Prioridad**: **P1**.

### 1.6. Pantallas secundarias y extras pesados del reproductor sin uso en We Listen!
- **Dónde está**:
  - [MusicNavGraph.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/ui/navigation/MusicNavGraph.kt#L158-L204): `ROUTE_THEME` (`ThemeScreen`), `ROUTE_LIBRARY_TOOLS` (`LibraryToolsScreen`), `ROUTE_EQUALIZER` (`EqualizerScreen`), `ROUTE_STATS` (`StatsScreen`), `ROUTE_TAG_EDITOR` (`TagEditorScreen`).
  - [FullPlayerScreen.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/player/FullPlayerScreen.kt#L523) (`CarModeOverlay`), [#L779](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/player/FullPlayerScreen.kt#L779) (`ShareCardStudio`), y [LyricVideoExporter.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/core/utils/LyricVideoExporter.kt) / [ShareCardGenerator.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/core/utils/ShareCardGenerator.kt).
  - [feature/floating/](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/floating) (`FloatingLyricsManager`, `FloatingOrbOverlayUi`, `FloatingLyricsOverlayUi`) + permiso `SYSTEM_ALERT_WINDOW` en [AndroidManifest.xml](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/AndroidManifest.xml#L20).
- **Qué se tira o desactiva**:
  - Desactivar/quitar `FloatingLyricsManager` (y `SYSTEM_ALERT_WINDOW`), `LyricVideoExporter`, `ShareCardGenerator`, `CarModeOverlay`.
  - Evaluar con Manuel cuáles pantallas locales secundarias conservar (`EqualizerScreen` es útil localmente; `StatsScreen`, `LibraryToolsScreen`, `ThemeScreen` y `SmartMixDetailScreen` se pueden ocultar de `HomeScreen`/`SettingsScreen` si se busca una app más liviana).
- **Riesgo**: Medio (revisar inyecciones en `PlayerViewModel` y `PlaybackService` al desconectar `FloatingLyricsManager`).
- **Prioridad**: **P1** (Floating Lyrics / Video Export / Share Card) — **P2** (Stats / LibraryTools / ThemeStudio).

---

## 2. Ajustes y funciones online

Aunque en Fase 1 se desactivaron flags en `app/build.gradle.kts` y llamadas de arranque en `LogaRhythmApp.kt`, **la UI y parte del runtime siguen expuestos**:

### 2.1. `PlaybackService` sigue arrancando `SyncManager`
- **Dónde está**: [PlaybackService.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/playback/PlaybackService.kt#L101), [#L273](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/playback/PlaybackService.kt#L273), [#L390](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/playback/PlaybackService.kt#L390) (`syncManager.onPlaybackServiceStarted()` / `onPlaybackServiceDestroyed()`), que invoca `startForegroundLoops()` en [SyncManager.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/data/sync/SyncManager.kt#L293-L309).
- **Qué se tira o desactiva**: Eliminar las llamadas a `syncManager` en `PlaybackService.kt` para que la reproducción local nunca dispare bucles ni `SyncKeepAliveService` del upstream.
- **Riesgo**: Bajo (solo quita 2 llamadas en `PlaybackService.kt` sin modificar `SyncManager.kt`).
- **Prioridad**: **P0**.

### 2.2. Categoría `PRIVACY_FEEDBACK` visible en Ajustes
- **Dónde está**: [SettingsScreen.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/settings/SettingsScreen.kt#L140), [#L1335-L1356](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/settings/SettingsScreen.kt#L1335-L1356) y [SettingsPrivacyFeedbackSection.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/settings/SettingsPrivacyFeedbackSection.kt#L24-L88).
- **Qué se tira o desactiva**: Ocultar `SettingsCategory.PRIVACY_FEEDBACK` en `SettingsScreen.kt` (switches de crash upload, weekly stats, lyrics crowdsource, sugerencias y reporte de bugs online).
- **Riesgo**: Bajo.
- **Prioridad**: **P0**.

### 2.3. Categoría `ABOUT` con enlaces, donaciones y auto-updater upstream
- **Dónde está**: [SettingsScreen.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/settings/SettingsScreen.kt#L1400-L1430) y [SettingsAboutSection.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/settings/SettingsAboutSection.kt#L52-L160):
  - Botón "Buscar actualizaciones" (`settings_check_update_myket_title` / `viewModel::checkForUpdates`).
  - Enlace directo a `https://github.com/Yasinjahantigh/LogaRhythm-Android` presentado como repo principal.
  - Donaciones personales a Yasin (`https://daramet.com/yasinjahantigh` y dirección TON `UQD-le1G...`).
- **Qué se tira o desactiva**: Quitar los ítems de actualización y donaciones personales; conservar la versión de We Listen!, la pantalla de **Licencias** (obligatoria por GPL-3.0) y una atribución clara a LogaRhythm como obra upstream.
- **Riesgo**: Bajo.
- **Prioridad**: **P0**.

### 2.4. Categoría `LYRICS` con fuentes online y aviso de VPN
- **Dónde está**: [SettingsLyricsSection.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/settings/SettingsLyricsSection.kt#L70-L160) (aviso `vpn_proactive_lyrics_hint` y toggles de `LRCLIB`, `Genius`, `NetEase`, `KuGou`, `Lyrics.ovh`, servidor custom y test de fuentes online).
- **Qué se tira o desactiva**: Ocultar la configuración de fuentes online de letras y el aviso de VPN; conservar solo lectura de letras locales/embebidas (`.lrc` / ID3) si se mantienen letras.
- **Riesgo**: Bajo.
- **Prioridad**: **P1**.

### 2.5. Código muerto de workers y servicios online aún compilados
- **Dónde está**:
  - [data/radar/](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/data/radar) (`ReleaseRadarWorker`, `ReleaseRadarService` con URL `logarhythm-installs.yasinjahantigh.workers.dev/hit` e `itunes.apple.com`).
  - [data/reco/](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/data/reco) (`RecoUploadWorker`).
  - [data/analytics/](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/data/analytics) (`InstallReporter`, `CrashUploadWorker`, `WeeklyListeningStatsWorker`).
  - [data/update/](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/data/update) (`UpdateManager`).
  - [data/ai/](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/data/ai) (`AiKeyStore`) y [AiPlaylistRepositoryImpl.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/data/repository/AiPlaylistRepositoryImpl.kt).
  - [ArtistInternetPhotoSearch.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/data/repository/ArtistInternetPhotoSearch.kt) (consultas a Bing Images, Wikipedia y Wikimedia).
  - [HomeViewModel.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/home/HomeViewModel.kt#L66-L100) (sigue inyectando `SyncManager`, `ReleaseRadarNotifications` y construyendo `SyncTrackMatcher.buildIndex`).
- **Qué se tira o desactiva**: En `HomeViewModel` y `SettingsViewModel`, dejar de inyectar `SyncManager`, `UpdateManager`, `InstallReporter` y `ReleaseRadar*`. Las clases en `data/` pueden vaciarse/eliminarse progresivamente salvo las entidades Room (`ArtistReleaseEntity`, `FollowedArtistEntity`, `DownloadEntity`) que deben quedar intactas para no romper `MusicDatabase` v16.
- **Riesgo**: Medio (revisar bindings Hilt en `AppModule` / `RepositoryModule`).
- **Prioridad**: **P1**.

---

## 3. Nombres «LogaRhythm» visibles

Aunque `app_name` en `values/strings.xml` ya es `We Listen!`, quedan abundantes referencias visibles al usuario:

### 3.1. Falta de traducción al español (`values-es`) y soporte de idioma `"es"`
- **Dónde está**:
  - Solo existen [values/strings.xml](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/res/values/strings.xml) (inglés) y `values-fa/strings.xml` (persa). No existe `app/src/main/res/values-es/strings.xml`.
  - [MainActivity.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/MainActivity.kt#L95-L99): `attachBaseContext` solo reconoce `"fa"` y `"en"`, ignorando `"es"`.
- **Qué se tira o desactiva**: Crear `values-es/strings.xml` para los textos de We Listen! (y soporte `"es"` en `MainActivity` si se mantiene selector de idioma); considerar excluir `"fa"` o dejar solo `"en"` y `"es"` en `localeFilters` de `app/build.gradle.kts` si no se requiere persa.
- **Riesgo**: Bajo.
- **Prioridad**: **P1**.

### 3.2. Cadenas `strings.xml` y `widget_strings.xml` con `"LogaRhythm"`
- **Dónde está**:
  - [strings.xml](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/res/values/strings.xml#L18): `permission_audio_desc` ("LogaRhythm needs access to audio files...").
  - [strings.xml](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/res/values/strings.xml#L249): `theme_preset_default_desc` ("The original warm LogaRhythm palette").
  - [strings.xml](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/res/values/strings.xml#L299): `onboarding_welcome_title` ("Welcome to LogaRhythm").
  - [strings.xml](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/res/values/strings.xml#L416): `home_right_now_mood` ("...while LogaRhythm learns your rhythm").
  - [strings.xml](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/res/values/strings.xml#L998), [#L1002](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/res/values/strings.xml#L1002), [#L1061-L1065](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/res/values/strings.xml#L1061-L1065): `feature_guide_*` y `desktop_promo_*`.
  - [strings.xml](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/res/values/strings.xml#L374-L493), [#L648-L688](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/res/values/strings.xml#L648-L688): cadenas de letras y descargador.
  - [widget_strings.xml](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/res/values/widget_strings.xml#L3-L14): `widget_open`, `widget_small_label`, `widget_strip_label`, `widget_medium_label`, `widget_large_label`, `widget_player_label`, `widget_queue_label` ("Open LogaRhythm", "LogaRhythm Player", etc.).
- **Qué se tira o desactiva**: Reemplazar `"LogaRhythm"` por `"We Listen!"` en cadenas activas y eliminar las cadenas de features podadas (descargador, desktop promo, feature guide).
- **Riesgo**: Bajo.
- **Prioridad**: **P0**.

### 3.3. Textos y rutas de archivo hardcodeadas en Kotlin
- **Dónde está**:
  - [LyricVideoExporter.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/core/utils/LyricVideoExporter.kt#L1066), [#L1150](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/core/utils/LyricVideoExporter.kt#L1150) (`"لوگاریتم  ·  LogaRhythm"`), [#L1285-L1310](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/core/utils/LyricVideoExporter.kt#L1285-L1310) (`Movies/LogaRhythm`).
  - [ShareCardGenerator.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/core/utils/ShareCardGenerator.kt#L980) (`"LOGARHYTHM · لوگاریتم"`).
  - [AudioTrimmerEngine.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/data/audio/AudioTrimmerEngine.kt#L320) (`Music/LogaRhythm`).
  - [MediaStoreSaver.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/data/download/MediaStoreSaver.kt#L266) (`FOLDER = "LogaRhythm"`).
  - [AppLogBuffer.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/data/analytics/AppLogBuffer.kt#L242-L302) (`"LogaRhythm Diagnostic Log Report"`, `"logarhythm-diagnostics-..."`).
- **Qué se tira o desactiva**: Eliminar `LyricVideoExporter` y `ShareCardGenerator` (o cambiar marca si se conserva alguno); actualizar `AppLogBuffer` y carpetas de salida si aplica. (Nota: `namespace = "com.yasinjahantigh.logarhythm"` y `LogaRhythmTheme` interno NO son visibles al usuario y conviene mantenerlos por estabilidad según `poda-upstream`).
- **Riesgo**: Bajo.
- **Prioridad**: **P1**.

---

## 4. Dependencias pesadas y recursos innecesarios

Revisado en [app/build.gradle.kts](file:///home/hatch/workspace/we-listen/wt-escaneo/app/build.gradle.kts#L253-L300) y [gradle/libs.versions.toml](file:///home/hatch/workspace/we-listen/wt-escaneo/gradle/libs.versions.toml#L40-L88):

| Dependencia / Recurso | Dónde está | Qué aporta / Problema en Galaxy A12 | Qué se tira o desactiva | Riesgo | Prioridad |
| :--- | :--- | :--- | :--- | :---: | :---: |
| **`material-icons-extended`** | [app/build.gradle.kts](file:///home/hatch/workspace/we-listen/wt-escaneo/app/build.gradle.kts#L257) | Miles de iconos vectoriales en DEX/APK; en builds `debug` (sin R8) infla muchísimo el tamaño del APK, el tiempo de verificación DEX (ART) y la RAM de arranque. | Migrar a `material-icons-core` + los 15–25 iconos concretos necesarios (o vectores XML propios). | Medio (requiere reemplazar imports o copiar vectores usados) | **P1** |
| **`androidx.glance` + `glance-appwidget`** + 3 widgets | [app/build.gradle.kts](file:///home/hatch/workspace/we-listen/wt-escaneo/app/build.gradle.kts#L284-L285), [AndroidManifest.xml](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/AndroidManifest.xml#L56-L85), [PlaybackService.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/playback/PlaybackService.kt#L215-L272) | Añade runtime Glance + 3 `AppWidgetProvider` que ejecutan `MusicWidgetUpdater.requestUpdate()` en cada cambio de pista/play/pause/favorito. | Si We Listen! no necesita widgets de escritorio en v0.1, quitar `glance`, los 3 `<receiver>` y llamadas a `MusicWidgetUpdater`. | Bajo | **P1** |
| **`work-runtime` + `hilt-work`** | [app/build.gradle.kts](file:///home/hatch/workspace/we-listen/wt-escaneo/app/build.gradle.kts#L287-L289), [LogaRhythmApp.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/LogaRhythmApp.kt#L26-L39) | Solo lo usan workers online podados (`ReleaseRadarWorker`, `CrashUploadWorker`, `WeeklyListeningStatsWorker`, `RecoUploadWorker`, `DownloadWorker`). | Si se eliminan esos 5 workers, quitar `work-runtime`, `hilt-work` y `Configuration.Provider` de `LogaRhythmApp`. | Bajo-Medio | **P2** |
| **12 archivos de fuente `.ttf` (~740 KB)** | [app/src/main/res/font/](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/res/font) (`vazirmatn_*` 612 KB, `lalezar.ttf`, `noto_kufi_arabic.ttf`, `noto_naskh_arabic.ttf`, etc.) | `AppFonts.Vazirmatn` es la fuente por defecto en [Typography.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/ui/theme/Typography.kt#L24-L49), cargando 5 pesos de `.ttf` en memoria incluso en español/inglés. | Usar fuente del sistema (`FontFamily.Default`) o 1 sola familia ligera latina; eliminar fuentes persas/árabes no usadas en We Listen!. | Bajo | **P2** |
| **`values-fa/`** | [app/src/main/res/values-fa/](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/res/values-fa) | Recursos de idioma persa no requeridos para Cuba/We Listen!. | Quitar `"fa"` de `localeFilters` en `app/build.gradle.kts` y dejar `"en"` + `"es"`. | Bajo | **P2** |

---

## 5. Causas de lentitud en gama baja (Samsung Galaxy A12)

Ordenadas de **mayor a menor impacto percibido** en un dispositivo con Helio P35 / 3 GB RAM / Android 10–12 / 360 dp:

### 5.1. Build `debug` sin R8 ni Baseline Profile (`v0.1.0-debug`)
- **Dónde está**: [app/build.gradle.kts](file:///home/hatch/workspace/we-listen/wt-escaneo/app/build.gradle.kts#L137-L150) y tag `v0.1.0-debug`.
- **Causa**: El APK `debug` tiene `isMinifyEnabled = false`, `isShrinkResources = false`, sin `profileinstaller` efectivo (requiere build `release` / AOT) y con código Compose en modo debug + `material-icons-extended` completo sin tree-shaking. En un Galaxy A12 (Helio P35), Compose sin R8 es **2×–4× más lento** en scroll y transiciones de pantalla.
- **Qué hacer**: Medir y probar siempre un build `release` (o un buildType `benchmark`/`staging` con `isMinifyEnabled = true`, `isShrinkResources = true` y firma debug) para validar rendimiento real en el A12.
- **Riesgo**: Nulo.
- **Prioridad**: **P0**.

### 5.2. Animaciones infinitas siempre activas en el reproductor (`rememberInfiniteTransition`)
- **Dónde está**:
  - [FullPlayerScreen.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/player/FullPlayerScreen.kt#L1347-L1394) (`PlayerBackdrop`: `rememberInfiniteTransition("backdrop_silence_breath")` y `rememberInfiniteTransition("artwork_silence_halo")` en línea 1495).
  - [PlayerVisuals.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/player/PlayerVisuals.kt#L111) (`EqualizerVisualizer`: `rememberInfiniteTransition("eq_anim")`).
- **Causa**: `PlayerBackdrop` ejecuta `rememberInfiniteTransition` de forma incondicional aunque `silencePulseActive` sea `false`, y crea objetos `Brush.radialGradient(...)` dentro de `drawBehind` en cada frame. `EqualizerVisualizer` además se dibuja dentro de filas de `TrackListItem` y `QueueItem` mientras hay reproducción.
- **Qué se tira o desactiva**: Eliminar `breathTransition` / `haloTransition` en `PlayerBackdrop`, cachear los `Brush` con `remember(size, tint)` en vez de instanciarlos en `drawBehind`, y sustituir `EqualizerVisualizer` animado por un icono estático en listas de gama baja.
- **Riesgo**: Bajo.
- **Prioridad**: **P0**.

### 5.3. Extracción de color dominante + recomposición desde la raíz (`MainActivity`)
- **Dónde está**: [MainActivity.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/MainActivity.kt#L188-L213) y [Theme.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/ui/theme/Theme.kt#L23), [#L82-L90](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/ui/theme/Theme.kt#L82-L90).
- **Causa**: El estilo por defecto es `"album_art"`. En cada cambio de canción, `ArtworkColorExtractor.extractDominantColor` decodifica la portada y actualiza `seedArtworkColor` en la raíz de `MainActivity`, lo que regenera el `ColorScheme` completo de `LogaRhythmTheme` y fuerza a recomponer todo el árbol de Compose + ejecutar el `SideEffect` de `WindowCompat.getInsetsController`.
- **Qué se tira o desactiva**: Usar `"preset"` (tema fijo *Ink & Ember*) como estilo por defecto en lugar de `"album_art"`, y mover el `SideEffect` de barras del sistema a un `LaunchedEffect(effectiveDark)` para no ejecutarlo en cada recomposición.
- **Riesgo**: Bajo.
- **Prioridad**: **P0**.

### 5.4. Barra flotante `MusicDock` con sombra grande y múltiples animaciones simultáneas
- **Dónde está**: [MusicBottomBar.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/ui/navigation/MusicBottomBar.kt#L75-L195).
- **Causa**: `MusicDock` aplica `.shadow(elevation = 16.dp, ...)` + `.animateContentSize(spring(...))` en el contenedor y en cada `DockItem`, más 4 animaciones por tab (`animateColorAsState`, `animateFloatAsState`, `animateDpAsState`, `AnimatedVisibility` + `expandHorizontally`). Además, usa forma píldora expansiva (contraria a la regla de no usar pestañas píldora en We Listen!).
- **Qué se tira o desactiva**: Reemplazar `MusicDock` por una barra inferior Material 3 limpia (sin `shadow(16.dp)` ni `animateContentSize` en cada cambio de tab).
- **Riesgo**: Bajo (se alinea con el diseño de Fase 5).
- **Prioridad**: **P1**.

### 5.5. Trabajo pesado en `HomeScreen` / `HomeViewModel` al iniciar
- **Dónde está**: [HomeViewModel.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/home/HomeViewModel.kt#L81), [HomeScreen.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/home/HomeScreen.kt#L271-L530).
- **Causa**:
  - `HomeViewModel` reconstruye `SyncTrackMatcher.buildIndex(...)` al recibir cambios de `localTracks` o `SyncManager`, y calcula `DailyMix`, `QuickPicks`, `RightNow` y `ReleaseRadar`.
  - `HomeScreen` aplica `Modifier.staggeredEntrance(i)` y anima entrada de tarjetas pesadas.
- **Qué se tira o desactiva**: Desconectar `SyncManager` y `ReleaseRadar` de `HomeViewModel`; evaluar simplificar `HomeScreen` en Fase 5/6 para priorizar la biblioteca local y el acceso rápido a salas We Listen!.
- **Riesgo**: Bajo-Medio.
- **Prioridad**: **P1**.

### 5.6. Sombras grandes (`shadow(24.dp..32.dp)`) y `animateContentSize` en listas
- **Dónde está**:
  - [FullPlayerScreen.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/player/FullPlayerScreen.kt#L1776) (`.shadow(32.dp, ...)`).
  - [DetailHero.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/ui/components/DetailHero.kt#L123) (`.shadow(24.dp, ...)`).
  - [MiniPlayer.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/player/MiniPlayer.kt#L329) (`.shadow(10.dp, ...)`).
  - [LibraryToolsScreen.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/tools/LibraryToolsScreen.kt#L440), [ReleaseRadarHomeSection.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/feature/home/ReleaseRadarHomeSection.kt#L139).
- **Causa**: En GPUs móviles de gama baja (PowerVR GE8320 en Galaxy A12), las sombras elevadas con `spotColor`/`ambientColor` añaden pasadas de render costosas.
- **Qué se tira o desactiva**: Reducir o sustituir sombras grandes por bordes finos (`BorderStroke` con `outlineVariant`, como indica `.agents/skills/frontend-compose-logarhythm/SKILL.md`).
- **Riesgo**: Bajo.
- **Prioridad**: **P2**.

### 5.7. Actualizaciones de 3 AppWidgets en cada evento de reproducción
- **Dónde está**: [PlaybackService.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/playback/PlaybackService.kt#L215-L272) y [PlayerControllerImpl.kt](file:///home/hatch/workspace/we-listen/wt-escaneo/app/src/main/java/com/yasinjahantigh/logarhythm/playback/PlayerControllerImpl.kt#L175-L774).
- **Causa**: Cada play/pause/next/seek/metadata disparan `MusicWidgetUpdater.requestUpdate(context)` que serializa bitmaps/estado para Glance incluso si el usuario no tiene widgets añadidos.
- **Qué se tira o desactiva**: Eliminar widgets Glance y llamadas a `MusicWidgetUpdater` (o como mínimo comprobar si existen `appWidgetIds` activos antes de preparar datos).
- **Riesgo**: Bajo.
- **Prioridad**: **P1**.
