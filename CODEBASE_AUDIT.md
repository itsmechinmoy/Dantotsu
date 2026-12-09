# Dantotsu codebase audit

Scope: structure, reuse, hand-rolled code, compiler warnings. Method: static scans over all 659 Kotlin files
(`app/src/main/java`), a duplicate-block detector (8-line normalised windows), pattern counts, a full
`compileGoogleDebugKotlin --rerun-tasks` for compiler warnings, and a layout comparison with Mihon,
Animiru, AniSequel (local copies) and saikou-neo (GitHub tree).

What this is not: I did not read every file line by line, and the comparison with the other apps is at
module/package level, not feature by feature. Everything below is measured, not guessed, but it is a map
for choosing refactors, not a finished refactor.

## 1. Where Dantotsu stands

| | Dantotsu | Mihon | Animiru | AniSequel | saikou-neo |
|---|---|---|---|---|---|
| Gradle modules | 1 (`:app`) | ~12 (app, core/*, domain, data, presentation-core, source-api, source-local ...) | ~16 (app, core, data, domain, presentation-core, source-api, i18n ...) | 1, but layered `ui/ domain/ data/` | app, shared, ui-phone, ui-tv, extension-api |
| Kotlin files | 659 | 944 | 1113 | ~900 | 692 |
| UI toolkit | Views + ViewBinding (0 `@Composable`) | Compose | Compose | Compose | Compose |
| Layer rule | none enforced | domain/data/ui split by module | same | documented layer isolation (domain has zero `android.*`) | shared logic vs per-form-factor UI |

Biggest structural gap: no module or layer boundaries. UI, network, persistence and domain logic live in the
same packages (`media/` 49 files, `settings/` 47, `others/` 29 grab-bag, `util/`, plus a 1809-line
top-level `Functions.kt`). Nothing stops a data class importing a Fragment.

God files (lines): `AnilistQueries` 2549, `MpvPlayerActivity` 2427, `SourceRowClassifier` 2366,
`MangaReaderActivity` 2099, `Functions.kt` 1809, `AnilistViewModel` 1794, `MediaDetailsViewModel` 1760,
`NovelReaderActivity` 1715, `NativeVideoDownloader` 1695, `MediaInfoFragment` 1508.

## 2. Duplication (candidates for shared components)

From the duplicate-block scan, strongest clusters first (window = 8 matching lines):

| Dup windows | Files | Proposed shared piece |
|---|---|---|
| 42 | `OfflineAnimeFragment` (425 lines) / `OfflineMangaFragment` (423) | one `OfflineEntryListFragment<T>`; also overlaps `offline/LocalFragment` (765) |
| 28 | `AnimePageAdapter` (284) / `MangaPageAdapter` (298) | one `MediaPageAdapter` parameterised by media type |
| 26 + 8 | `InstalledAnime/Manga/NovelExtensionsFragment` (249/249/277) | push the rest into the existing `BaseInstalledExtensionsFragment`; same for `Anime/Manga/NovelExtensionsFragment` (102/104/129) |
| 24 + 11 | `AnimeWatchFragment` (1146) / `MangaReadFragment` (875) / `NovelReadFragment` (751) | `MediaSourceFragment` base: source picker, wrong-title flow, chapter list, subscribe |
| 20 | `MediaListDialogFragment` (419) / `MediaListDialogSmallFragment` (292) | one fragment, two layouts |
| 18 + 10 | `AnimeDownloaderService` (767) / `MangaDownloaderService` (617) / `NovelDownloaderService` (560) | `BaseDownloaderService` (queue, notification, progress broadcast) |
| 19, 12, 10 | extension api/model/manager, anime vs manga | these mirror Aniyomi/Mihon; extract only if you keep tracking those upstreams, otherwise a generic `ExtensionManager<T>` |
| 14 | `Comick` / `MangaBaka` | shared tracker service base (login, token prefs, user data) |
| 10 | `MangaReaderAutoScroll` / `NovelReaderAutoScroll` | one `AutoScroller` |
| 12 | `AuthorActivity` / `CharacterDetailsActivity` | shared detail-screen scaffold |

Boilerplate repeated across the whole app: 60 fragments carry the same `_binding` / `onDestroyView` pair
(a `ViewBindingFragment<B>` base or `by viewBinding()` delegate removes ~4 lines x 60); 627
`setOnClickListener` plus 80 `setSafeOnClickListener`; 46 hand-written `RecyclerView.Adapter`s vs 7
`ListAdapter` and 18 `DiffUtil` uses; 28 `notifyDataSetChanged`.

"React-like components": Dantotsu has no Compose, so the realistic routes are (a) shared base
classes/adapters/custom Views with ViewBinding, which fixes most of the table above with no UI rewrite,
or (b) new screens written in Compose and hosted with `ComposeView`. A full Compose migration is a rewrite,
not a refactor, and is not recommended as step one.

## 3. Hand-rolled code that platform/Kotlin already covers

minSdk is 26, so all pre-23/26 branches are dead.

| Custom code | Where | Replace with |
|---|---|---|
| `isOnline` / `isWifiConnected` with an `API < 23` branch and `activeNetworkInfo` | `Functions.kt:551-603` | `ConnectivityManager.getNetworkCapabilities` + `NET_CAPABILITY_INTERNET/VALIDATED`; drop the legacy branch |
| `getLanguageName` / `getLanguageCode` loop over `Locale.getAvailableLocales()` | `Functions.kt:1778-1800` | `Locale.forLanguageTag(code).displayLanguage` |
| `SizeFormatter.formatBytes` | `util/SizeFormatter.kt` | `android.text.format.Formatter.formatShortFileSize` (locale-aware) |
| `ResettableTimer` (Handler + Runnable) | `others/ResettableTimer.kt` | a coroutine `Job` with `delay` (debounce) |
| 28 `Handler(Looper.getMainLooper())` uses | `Discord`, `MainActivity`, player, adapters ... | `lifecycleScope.launch { delay(..) }` / `postDelayed` on the View |
| `FastCollections` (`fastForEach`, `fastMap` ...) | `util/FastCollections.kt` | stdlib `forEach`/`map` (ART optimises list iteration; Compose-internal trick, no measured need here) |
| 41 `SimpleDateFormat`, 27 `Date`/`Calendar` | player, comments, ... | `java.time` (`DateTimeFormatter`, `Instant`) - available at minSdk 26 |
| 34 files use Gson while 398 places use `kotlinx.serialization` | downloads, prefs packager, widgets, AniList mutations | migrate to `kotlinx.serialization`, then drop the Gson dependency |
| 32 RxJava imports | mostly extension-API compatibility (`source`, `animesource`), also `settings/`, `addons/` | keep only where the Aniyomi/Mihon ABI requires it; move `settings/` and `addons/` usages to coroutines/Flow |
| `DatePickerFragment`, `InputFilterMinMax` | `Functions.kt` | Material `MaterialDatePicker`, `Slider`/`NumberPicker` or a plain validator |
| three dp/px helpers (`Int.dp`, `Int.px`, `Int.toPx`, `Float.px`, `Double.px`) | `Functions.kt:170-212` | one `TypedValue.applyDimension` helper |
| 243 `findViewById` | across the app | ViewBinding (already used elsewhere) |
| `levenshtein` | `Functions.kt:753` | fine to keep (no stdlib equivalent); move to a text-utils file |
| 458 `!!`, 138 swallowed `catch (_: Exception)` | across the app | `?.`/`requireNotNull` with messages; log or rethrow |

`Functions.kt` (1809 lines) is a grab-bag of ~80 unrelated top-level declarations (system bars, fonts,
networking, image loading, sharing, toasts, brightness, markdown, custom views). It should be split by
concern (`ui/Insets.kt`, `ui/Fonts.kt`, `net/Connectivity.kt`, `io/Share.kt`, `view/CustomViews.kt`, ...).

## 4. What the compiler already flags (517 warnings)

| Count | Warning | Action |
|---|---|---|
| 132 | deprecated Java API | per-API migration; group by API first |
| 76 | declaration needs opt-in | add the proper `@OptIn`, or propagate |
| 65 + 13 | unused return value | check each: some are ignored `Boolean` results that hide errors |
| 63 | unnecessary safe call (`?.` on non-null) | mechanical removal |
| 22 | unnecessary `!!` | mechanical removal |
| 21 | elvis on non-null | mechanical removal |
| 22 | external storage deprecated (use SAF) | migrate remaining `File`-based paths |
| 18 | overrides deprecated member, not marked | mark or migrate |
| 12 + 12 | deprecated `SManga.genres`; non-RxJava API available | move to the new API |
| 9 + 7 + 7 | unchecked casts, always-true conditions, redundant casts | review, then remove |

About 190 of these (safe-call, `!!`, elvis, redundant cast, always-true) are mechanical and compiler-verified.
One file, `ExtensionStoreModels.kt`, accounts for 73 warnings alone. Other hot spots: `MediaInfoFragment` 15,
`MediaDetailsViewModel` 14, `AnimeWatchFragment` 14, `AniyomiAdapter` 13, `ExtensionLoader` 12.

## 5. Suggested order

1. Compiler-driven cleanup (~190 mechanical warnings + opt-ins). Low risk, verified by the build.
2. Split `Functions.kt` and `others/` by concern; no behaviour change.
3. Replace the stdlib/platform-covered helpers in section 3 (connectivity, locale, size, timers, `java.time`).
4. Shared bases, one pair at a time, with the build green after each: Offline fragments, Page adapters,
   Installed/Available extension fragments, downloader services, auto-scrollers, tracker services.
5. `ViewBindingFragment` base for the 60 boilerplate fragments.
6. Gson -> `kotlinx.serialization`, then drop Gson.
7. Layering: package by feature with `data/`, `domain/`, `ui/` split; later extract `:core`/`:source-api`
   modules (as Mihon and Animiru do) once the packages are clean.

Items 1-3 and 6 are mechanical. Items 4, 5 and 7 change structure and need on-device checks, which this
audit did not do.
