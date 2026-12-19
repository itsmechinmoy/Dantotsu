# Dantotsu: guide for coding agents

The shared instructions for every coding agent working in this repository. `CLAUDE.md` only points here, so edit this file. Read [`CONSISTENCY.md`](CONSISTENCY.md) too before writing code: it lists the helpers to reuse and the mistakes not to repeat.

## What this is

Dantotsu is a native Android Kotlin app (`ani.dantotsu`) for tracking and streaming/reading **AniList / MyAnimeList / Kitsu / Comick / MangaBaka** anime, manga, and light novels. Content sources are loaded dynamically from third-party Aniyomi/Mihon anime, manga, and novel extensions rather than baked into the app.

The UI is Jetpack Compose (Material 3) hosted inside the existing Activities and Fragments. It is built on `is.xyz.mpv` (`MpvVideoView`), custom manga/novel readers (`MangaReaderActivity`, `NovelReaderActivity`), `libtorrent4j` + `TorrentHttpServer`, SAF `DocumentFile` downloads, and Discord Rich Presence.

## Rules for every change

- **Branches**: work on a feature branch. Do not commit or push to `main` unless the maintainer asks.
- **Commits**: one change per commit, with a `type(scope): what it does` subject (`fix(player): ...`). Commit under the contributor's own name, without AI co-author or "generated with" lines.
- **Keep features**: a refactor or UI port must not drop behaviour, settings or layouts users already have.
- **UI**: new UI is Jetpack Compose. A port matches the look and behaviour of what it replaces; it is not a redesign.
- **Verify**: compile before calling a change done, and say what was not tried on a device.
- **Credits**: keep the license notices and credit comments of code adapted from other projects.

## Build & Verification Commands

Run from repo root (`gradle/libs.versions.toml`: Kotlin `2.5.0`, AGP `9.5.3`, KSP `2.3.15`, Metro `1.6.1`; `app/build.gradle.kts`: `compileSdk = 37`, `minSdk = 26`, `targetSdk = 36`; CI `.github/workflows/beta.yml` uses JDK 25):

```powershell
# Fast Kotlin compile check (default Google flavor)
.\gradlew.bat compileGoogleDebugKotlin --no-daemon

# Full debug APK + lintVital check
.\gradlew.bat assembleGoogleDebug --no-daemon

# F-Droid flavor debug APK
.\gradlew.bat assembleFdroidDebug --no-daemon
```

- **Flavors**: `google` (default; applies `google-services` + Crashlytics plugins when Gradle task name contains `google`) and `fdroid`.
- **Build types**: `alpha` (default, `.beta` suffix, debuggable), `debug`, `release` (R8 enabled — check `app/proguard-rules.pro` when touching reflection/JNI/NanoHTTPD/`libtorrent4j`).
- **Line endings**: LF (`.gitattributes` has `text=auto`).
- **Tests**: there are no unit test sources; a compile and a manual check are the verification.

## Architecture & Entry Flow

- **`App.kt`** (`Application`, implements `GraphProvider<AppGraph>`):
  1. `PrefManager.init(this)`
  2. `graph` (`createGraphFactory<AppGraph.Factory>().create(context = this)`) -> `graph.inject(this)` -> `Injekt.importModule(interopModule)`
  3. `CrashlyticsFactory.createCrashlytics()`, `Logger.init(this)`, `FinalExceptionHandler`
  4. Dynamic Material colors (`PrefName.UseMaterialYou`), `registerActivityLifecycleCallbacks(FTActivityLifecycleCallbacks)` (tracks active `Activity` and updates browsing Discord RPC)
  5. `initializeNetwork()`, notification channels, background workers, and extension/torrent/download managers
- **Dependency Injection (`di/`)**: Hybrid **Metro** (`AppGraph`, `AppBindings`, `@SingleIn(AppScope::class)`) and **Injekt** (`MetroInteropModule` bridges Metro singletons for `Injekt.get<T>()` call sites).

## UI (Jetpack Compose)

- **Theme (`ui/theme/`)**: `DantotsuTheme` reads its colours from the Activity's XML theme, so Material You, custom colours and OLED apply to Compose too. It also applies the app font (`PoppinsFamily`) and the bounce effect setting. Spacing comes from `MaterialTheme.padding`.
- **Shared parts (`ui/components/`)**: `ComposeBottomSheetFragment`, `SheetSurface`, `sheetScroller`, `ReaderSheetKit`, `ListSheet`, `ScreenTopBar`, the player/reader control kit (`ViewHandles`, `HandleViews`, and `ui/reader/ReaderParts`), and the bridges `ComposeItemHolder` (RecyclerView), `ComposeGroupieItem` (Groupie) and `observeAsState` (LiveData).
- **Settings**: rows and screens under `settings/rows/`.
- **State**: screens that load data keep it in a `ViewModel`, not in the composable or the Fragment.
- **Still XML**: the splash screen, the home screen widgets (`RemoteViews` cannot use Compose) and the empty Compose host item. `viewBinding` stays on for these.
- **Player and readers**: their controls are Compose overlays drawn from handle state (`ViewHandle`, `IconHandle`, `TextHandle`, `SliderHandle`, `SpinnerHandle` in `ui/components/ViewHandles.kt`). The handles keep the old view API names (`visibility`, `alpha`, `setOnClickListener`, `animate()`), so the activities drive them as they drove the views. mpv, subtitles, the touch areas, the cast button and the page views stay Android views under the overlay.
- **TV remote and D-pad (`ui/tv/`)**: `FocusHighlight` outlines the focused item in every window, `FloatingBarFocus` and `keepFocusOnCurrentPage()` steer focus, and `KeyEvent.isFromRemote` tells a remote from a full keyboard. See the rules in `CONSISTENCY.md`.

## Core Modules

### Trackers, Connections & Offline Index (`connections/`, `others/`)
- **AniList (`connections/anilist/`)**: `Anilist`, `AnilistQueries`, `AnilistMutations`, `MediaIndexClient`.
  - When AniList GraphQL fails or `Anilist.anilistDisabledSignal` is set, `AnilistQueries` falls back to `MediaIndexClient` (`https://raw.githubusercontent.com/itsmechinmoy/dartotsu-media-index/main`), which fetches ID-bucketed shards `data/{anime|manga}/{id/5000}.json` and title search arrays `search/{anime|manga}_titles.json` with a 7-day local cache (`cacheDir/media_index/`).
- **Other trackers**: `connections/mal/`, `connections/comick/`, `connections/mangabaka/`, `others/Kitsu.kt`.
- **ID mapping**: `others/IdMappers.kt`, `connections/mapping/IdMapper.kt`, `media/EpisodeMapper.kt`.
- **Discord RPC (`connections/discord/`)**: `Discord`, `DiscordGatewayClient`, `DiscordRpcClientCoordinator`, `RPCManager`, `DiscordTaskCleanupService`, and `media/anime/player/PlayerDiscordManager.kt`.

### Video Playback (`media/anime/`, `media/anime/mpv/`, `media/anime/player/`, `media/MediaDetailsActivity.kt`)
- **Fullscreen player**: `MpvPlayerActivity` + `DantotsuPlayerView` + `MpvVideoView`. Controls: `PlayerControls` (state, under the old `exo_*` names), `PlayerControlsUi` (`PlayerControlsOverlay`), `DantotsuTimeBar` (`PlayerTimeBar`), `PlayerLayout` (the Android views under them).
- **Next-episode preload (`player/NextEpisodePreloader.kt`)**: once playback passes `PrefName.WatchPercentage`, `PlayerProgressManager` loads the next episode's links and its first 60s, served from a local NanoHTTPD server. `DantotsuPlayerManager` plays the local copy and the activity switches to it without the server picker (`PrefName.PreloadNextEpisode`, on by default).
- **Compact player**: Hosted inside `MediaDetailsActivity` (`startCompactPlayback`, `DantotsuPlayerManager`, `PlayerSubtitleManager`, `PlayerDiscordManager`); `MediaDetailsActivity.isCompactPlayerActive` prevents `App.updateDiscordPresence` from overwriting episode RPC with browsing state.
- **MPV engine (`MpvVideoView.kt`, `MpvModels.kt`)**: Wraps `is.xyz.mpv.MPV`, emits `StateFlow`s (`currentPosition`, `duration`, `playbackState`, `subtitleTracks`, `audioTracks`, `videoTracks`), parses `track-list` JSON via `TrackParser` (including `rawTitle` and `external-filename`), and supports `aniyomi.lua` script hooks (`user-data/aniyomi/*` / `user-data/dantotsu/*`).
- **Subtitles (`PlayerSubtitleManager.kt`, `SubtitleDialogFragment.kt`)**: Handles server, embedded, local SAF, Wyzie, SubSource, and Stremio/OpenSubtitles tracks. Prefer exact URL (`externalFilename`) / exact title matches and deprioritize forced/signs/songs tracks unless explicitly selected.

### Manga & Novel Readers (`media/manga/`, `media/novel/`)
- `MangaReaderActivity`, `NovelReaderActivity`, `MangaCache`, offline fragments (`OfflineAnimeFragment`, `OfflineMangaFragment`).

### Downloads & Extensions (`download/`, `addons/`, `parsers/`)
- **`DownloadsManager`** (`download/DownloadsManager.kt`): Resolves user-selected SAF root (`PrefName.DownloadsKeys`, `getBaseDirectory`, `getSubDirectory`).
- **Services**: `AnimeDownloaderService`, `MangaDownloaderService`, `NovelDownloaderService`. Use `mediaInfoMutex` around `saveMediaInfo()` so concurrent episode/chapter completions do not delete `media.json` out from under another task before writing.
- **Fast video remuxing**: `FastVideoDownloader` (`download/video/`) + `NativeVideoDownloader` (`addons/download/`) using `network.downloadClient` and `ffmpeg-kit-next`.
- **Extensions**: `AniyomiAdapter` (`parsers/`), `AnimeExtensionManager`, `MangaExtensionManager`, `NovelExtensionManager`. `AniyomiAdapter.ensureHttpServerStarted` manages extension `HttpServer` (`fi.iki.elonen.NanoHTTPD`, kept in `app/proguard-rules.pro`).

### Preferences & Settings (`settings/`)
- `PrefManager` + `PrefName` (`settings/saving/`) for typed app preferences (`PrefManager.getVal`, `PrefManager.setVal`) and per-media/per-episode values (`getCustomVal` / `setCustomVal` / `getNullableCustomVal`).
- Declarative settings screens live under `settings/` via `SettingsScreen`, `SettingsScreenActivity`, and `settings/rows/` (e.g., `PlayerSettingsActivity`).
