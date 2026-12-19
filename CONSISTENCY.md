# Consistency Rules

Guidelines to avoid duplicate helpers, SAF storage crashes, subtitle selection regressions, and release/CodeFactor issues across Dantotsu. Scan existing helpers before adding new ones.

## Before writing new code

Check `Functions.kt`, `Messages.kt`, `Sharing.kt`, `ui/`, `others/`, `util/`, `di/`, and `settings/` first. Dantotsu already has centralized wrappers for preferences, dialogs, bottom sheets, snackbars, network clients, SAF folders, and subtitle URL resolution.

## Preferences & per-media state

- App settings belong in `PrefName` accessed via `PrefManager.getVal` / `PrefManager.setVal` (`settings/saving/`).
- Per-title or per-episode values belong in `PrefManager.getCustomVal` / `PrefManager.setCustomVal` / `PrefManager.getNullableCustomVal`.
- Do not create standalone `getSharedPreferences(...)` files for app or player state.

## Dependency injection & networking

- Register app-wide singletons in `ani.dantotsu.di.AppBindings` / `AppGraph` (Metro `@SingleIn(AppScope::class)`) or consume via `Injekt.get<T>()` (`MetroInteropModule`).
- Reuse `NetworkHelper` (`Injekt.get<NetworkHelper>().client` or `.downloadClient`) and shared `client` (`Network.kt`) instead of spinning up ad-hoc `OkHttpClient` instances, except where isolated timeouts/no-cookie probing are intentionally required.

## Feedback, dialogs & sheets

- **Snackbars / user notices**: Use `snackString(...)` (`Messages.kt`), never `Toast.makeText` inside Activities/Fragments. (Background `Service` error handlers without UI may fall back to `Toast` on `Dispatchers.Main` if needed.)
- **Bottom sheets**: Extend `ComposeBottomSheetFragment` (`ui/components/Components.kt`) or use `CustomBottomDialog` (`others/CustomBottomDialog.kt`), not raw Material `BottomSheetDialogFragment`, so navigation/system bar padding stays consistent.
- **Lazy list keys**: Server data can repeat an id, and a repeated key crashes the list. Key it with `uniqueKeys` (`ui/components/LazyKeys.kt`), not the id alone.
  - A sheet that opens over the player or a reader overrides `opensOverImmersiveScreen`; otherwise it slides in from the top while the system bars are hidden.
  - A scrolling sheet body uses `sheetScroller`. With a Compose `verticalScroll`, dragging back up drags the whole sheet.
- **Dialogs**: Use `customAlertDialog()` (`util/AlertDialogBuilder.kt`) rather than raw `AlertDialog.Builder`.
- **External links**: Always use `openLinkInBrowser(url)` (`Sharing.kt`).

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
- **End of playback (`MpvVideoView.kt`)**: mpv also sends `end-file` when one load replaces another. Only reason `eof` means the episode was watched; anything else must not save progress or start the next one.
- **Discord RPC (`PlayerDiscordManager.kt`, `App.kt`)**:
  - Sync RPC on state changes (`PLAYING`, `PAUSED`), completed seeks (`onSeekCompleted`), and timeline drift — never with blind periodic polling that flickers presence or wipes cover assets.
  - When adding an embedded/compact player view (`MediaDetailsActivity.isCompactPlayerActive`), guard `App.updateDiscordPresence()` so browsing status does not overwrite active playback, and call `clear()` on teardown.

## Release builds & R8 (`app/proguard-rules.pro`)

- Release APKs minify with R8. Any reflection, JNI callbacks (`is.xyz.mpv.**`), SWIG bindings (`libtorrent4j`), serialization models, or dynamically loaded extension classes (`fi.iki.elonen.**` / `HttpServer`) must remain covered in `app/proguard-rules.pro`.

## Compose UI

- Wrap every `ComposeView` in `DantotsuTheme` and set a `ViewCompositionStrategy`.
- Take colours from `MaterialTheme.colorScheme` and text from `PoppinsFamily`; no hard-coded theme colours, so every app theme works.
- Give popups and dropdowns a theme `containerColor`; the Material 3 default does not match the app's surfaces.
- Make the whole row clickable or toggleable, not only its checkbox or switch.
- Rows in a `RecyclerView` must not keep the previous item's state: key `remember` on the item.
- Respect the user's settings for animations and the bounce effect.
- Use `start`/`end`, never `left`/`right`, in Compose and in the remaining XML.

## Player & reader controls

- Change the controls in the composables (`PlayerControlsUi.kt`, `MangaReaderViews.kt`, `NovelReaderViews.kt`, `ui/reader/ReaderParts.kt`) and their state in the handles; don't add `findViewById` or new Android views for controls.
- Drive a control through its handle (`visibility`, `alpha`, `text`, `setOnClickListener`, `animate()`); the composables read it. `HandleAnimator` starts on the next frame like `View.animate()`, and `ObjectAnimator` reaches the handles' setters by reflection (kept by the `ani.dantotsu.**` proguard rule).
- Handle click listeners get a null `View`: don't use the listener's argument, use the handle.
- An old `ImageButton` drew its icon inside its background's padding (48dp button: 24dp icon); match that size, not the button's.
- Keep mpv, subtitles, the touch areas and the cast button as Android views; the overlay only takes the touches its controls hit.
- **Next-episode preload**: when `PrefName.PreloadNextEpisode` is off nothing preloaded may be played, and a failed preload must leave normal loading (and the server picker) untouched.

## TV remote & D-pad

The app is used with a TV remote as well as by touch, so every new screen and control has to work with arrows, OK, Back and Menu.

- **Reachable**: anything tappable must be focusable and work with OK. A long press or a swipe cannot be the only way to do something.
- **Focus outline**: `FocusHighlight` (`ui/tv/`) draws it in every window. Don't add another, and don't rely on the system's focus shading, which it turns off.
- **Pagers**: call `keepFocusOnCurrentPage()` on every `ViewPager2`, or focus goes to the pages off screen.
- **Bars over a page**: a floating bar over a Compose page is not found by focus search. Use `FloatingBarFocus`.
- **Remote keys**: take over arrows or OK only when `KeyEvent.isFromRemote(context)` is true, so full keyboards keep their shortcuts. In the player this lives in `PlayerRemoteKeys`, and in the readers in `handleRemoteKey`.
- **Back**: with a remote, Back closes visible player or reader controls before it leaves.

## Strings

- Add user-facing text to `res/values/strings.xml`. Translations are managed through Crowdin (`crowdin.yml`), not edited by hand.

## Code complexity
- Keep methods small and focused (split multi-stage orchestration into private helpers) so CodeFactor cyclomatic complexity stays low and logic remains readable.
- Keep comments concise and focused on *why* rather than restating *what*; preserve existing unrelated comments and docstrings.
