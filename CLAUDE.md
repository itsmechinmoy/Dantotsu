# CLAUDE.md

This file provides guidance to coding agents when working in this repository.

## What this is

Dantotsu is a native Android Kotlin app (`ani.dantotsu`) for tracking and streaming/reading **AniList / MyAnimeList / Kitsu / Comick / MangaBaka** anime, manga, and light novels. Content sources are loaded dynamically from third-party Aniyomi/Mihon anime, manga, and novel extensions rather than baked into the app.

Built with Android Views + ViewBinding, `is.xyz.mpv` (`MpvVideoView`), custom manga/novel readers (`MangaReaderActivity`, `NovelReaderActivity`), `libtorrent4j` + `TorrentHttpServer`, SAF `DocumentFile` downloads, and Discord Rich Presence.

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
- **Line endings**: `.git` enforces LF (`core.eol = lf`).

## Architecture & Entry Flow

- **`App.kt`** (`Application`, implements `GraphProvider<AppGraph>`):
  1. `PrefManager.init(this)`
  2. `graph` (`createGraphFactory<AppGraph.Factory>().create(context = this)`) -> `graph.inject(this)` -> `Injekt.importModule(interopModule)`
  3. `CrashlyticsFactory.createCrashlytics()`, `Logger.init(this)`, `FinalExceptionHandler`
  4. Dynamic Material colors (`PrefName.UseMaterialYou`), `registerActivityLifecycleCallbacks(FTActivityLifecycleCallbacks)` (tracks active `Activity` and updates browsing Discord RPC)
  5. `initializeNetwork()`, notification channels, background workers, and extension/torrent/download managers
- **Dependency Injection (`di/`)**: Hybrid **Metro** (`AppGraph`, `AppBindings`, `@SingleIn(AppScope::class)`) and **Injekt** (`MetroInteropModule` bridges Metro singletons for `Injekt.get<T>()` call sites).

## Core Modules

### Trackers, Connections & Offline Index (`connections/`, `others/`)
- **AniList (`connections/anilist/`)**: `Anilist`, `AnilistQueries`, `AnilistMutations`, `MediaIndexClient`.
  - When AniList GraphQL fails or `Anilist.anilistDisabledSignal` is set, `AnilistQueries` falls back to `MediaIndexClient` (`https://raw.githubusercontent.com/itsmechinmoy/dartotsu-media-index/main`), which fetches ID-bucketed shards `data/{anime|manga}/{id/5000}.json` and title search arrays `search/{anime|manga}_titles.json` with a 7-day local cache (`cacheDir/media_index/`).
- **Other trackers**: `connections/mal/`, `connections/comick/`, `connections/mangabaka/`, `others/Kitsu.kt`.
- **ID mapping**: `others/IdMappers.kt`, `connections/mapping/IdMapper.kt`, `media/EpisodeMapper.kt`.
- **Discord RPC (`connections/discord/`)**: `Discord`, `DiscordGatewayClient`, `DiscordRpcClientCoordinator`, `RPCManager`, `DiscordTaskCleanupService`, and `media/anime/player/PlayerDiscordManager.kt`.

### Video Playback (`media/anime/`, `media/anime/mpv/`, `media/anime/player/`, `media/MediaDetailsActivity.kt`)
- **Fullscreen player**: `MpvPlayerActivity` + `DantotsuPlayerView` + `MpvVideoView`.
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
