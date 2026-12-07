# Consistency Rules

Guidelines to avoid duplicate helpers, SAF storage crashes, subtitle selection regressions, and release/CodeFactor issues across Dantotsu. Scan existing helpers before adding new ones.

## Before writing new code

Check `Functions.kt`, `others/`, `util/`, `di/`, and `settings/` first. Dantotsu already has centralized wrappers for preferences, dialogs, bottom sheets, snackbars, network clients, SAF folders, and subtitle URL resolution.

## Preferences & per-media state

- App settings belong in `PrefName` accessed via `PrefManager.getVal` / `PrefManager.setVal` (`settings/saving/`).
- Per-title or per-episode values belong in `PrefManager.getCustomVal` / `PrefManager.setCustomVal` / `PrefManager.getNullableCustomVal`.
- Do not create standalone `getSharedPreferences(...)` files for app or player state.

## Dependency injection & networking

- Register app-wide singletons in `ani.dantotsu.di.AppBindings` / `AppGraph` (Metro `@SingleIn(AppScope::class)`) or consume via `Injekt.get<T>()` (`MetroInteropModule`).
- Reuse `NetworkHelper` (`Injekt.get<NetworkHelper>().client` or `.downloadClient`) and shared `client` (`Network.kt`) instead of spinning up ad-hoc `OkHttpClient` instances, except where isolated timeouts/no-cookie probing are intentionally required.

## Feedback, dialogs & sheets

- **Snackbars / user notices**: Use `snackString(...)` (`Functions.kt`), never `Toast.makeText` inside Activities/Fragments. (Background `Service` error handlers without UI may fall back to `Toast` on `Dispatchers.Main` if needed.)
- **Bottom sheets**: Extend `ani.dantotsu.BottomSheetDialogFragment` (`Functions.kt`) or use `CustomBottomDialog` (`others/CustomBottomDialog.kt`), not raw Material `BottomSheetDialogFragment`, so navigation/system bar padding stays consistent.
- **Dialogs**: Use `customAlertDialog()` (`Functions.kt`) rather than raw `AlertDialog.Builder`.
- **External links**: Always use `openLinkInBrowser(url)` (`Functions.kt`).

## SAF / Downloads storage

- Always resolve download directories via `DownloadsManager.getBaseDirectory` / `DownloadsManager.getSubDirectory` (`download/DownloadsManager.kt`).
- Downloads can finish concurrently per series folder (`AnimeDownloaderService`, `MangaDownloaderService`, `NovelDownloaderService`):
  - Guard `saveMediaInfo()` and shared cover/banner image writes (`ensureImage`) with a `Mutex` (`mediaInfoMutex.withLock`).
  - Never delete `media.json` before network image fetches finish; recreate and write `media.json` only after `jsonString` is built.
  - Catch `Exception` (not only `ErrnoException`) around `DocumentFile.openOutputStream`, since Android SAF throws `IllegalArgumentException` / `FileNotFoundException` if a document URI disappears or permissions are revoked.

## Video player, subtitles & RPC

- **Subtitles (`PlayerSubtitleManager.kt`, `MpvPlayerActivity.kt`, `SubtitleDialogFragment.kt`)**:
  - Normalize extension URLs via `PlayerSubtitleManager.resolveSubtitleUrl(...)`.
  - Match tracks by exact resolved URL (`externalFilename`) or exact raw title (`rawTitle` / base title) before fuzzy language matching, and deprioritize `forced` / `signs` / `songs` tracks unless the user explicitly chooses them.
  - When updating `MpvVideoView` / `TrackParser` (`MpvModels.kt`), preserve `rawTitle` and `external-filename` cleanly.
- **Discord RPC (`PlayerDiscordManager.kt`, `App.kt`)**:
  - Sync RPC on state changes (`PLAYING`, `PAUSED`), completed seeks (`onSeekCompleted`), and timeline drift — never with blind periodic polling that flickers presence or wipes cover assets.
  - When adding an embedded/compact player view (`MediaDetailsActivity.isCompactPlayerActive`), guard `App.updateDiscordPresence()` so browsing status does not overwrite active playback, and call `clear()` on teardown.

## Release builds & R8 (`app/proguard-rules.pro`)

- Release APKs minify with R8. Any reflection, JNI callbacks (`is.xyz.mpv.**`), SWIG bindings (`libtorrent4j`), serialization models, or dynamically loaded extension classes (`fi.iki.elonen.**` / `HttpServer`) must remain covered in `app/proguard-rules.pro`.

## Layouts & code complexity

- Use RTL-safe XML attributes (`marginStart`/`marginEnd`, `paddingStart`/`paddingEnd`, `start`/`end` gravities) instead of `left`/`right`.
- Keep methods small and focused (split multi-stage orchestration into private helpers) so CodeFactor cyclomatic complexity stays low and logic remains readable.
- Keep comments concise and focused on *why* rather than restating *what*; preserve existing unrelated comments and docstrings.
