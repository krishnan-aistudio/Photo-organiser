# How FrameSort – Gallery Organizer works: application flow

This document explains how the whole app fits together: what happens when it starts, how photos
are scanned and organised, how the screens get their data, and how deleting, searching, prompts
and Smart Categories work. For what each file does, see the per-file notes in
[`docs/files/`](files/) (one `.txt` file for each file in the repository, at the same path).

---

## 1. The big picture

FrameSort is a single-module Android app written in Kotlin with Jetpack Compose.
Everything is analysed **on the phone**. Photos are never uploaded, never moved and never deleted
without the user's confirmation in Android's own dialog.

```mermaid
flowchart TB
    subgraph UI["UI layer (Jetpack Compose)"]
        MA[MainActivity] --> AR[AppRoot<br/>phases, routes, tabs]
        AR --> Screens[Screens<br/>Photos, Videos, Clean up, Albums, Search, Settings,<br/>Photo, Smart Categories...]
    end
    subgraph State["State layer (view models)"]
        VM[AppViewModel]
        SCM[SmartCategoriesModel]
    end
    subgraph Data["Data layer"]
        LIB[Library<br/>in-memory index]
        SCS[SmartCategoryStore]
        DB[(Room database<br/>photo_organiser.db)]
        MR[MediaRepo<br/>MediaStore, read-only]
        PR[Prefs<br/>settings]
    end
    subgraph Work["Background work (WorkManager)"]
        SW[ScanWorker<br/>copies, analysis, organise]
        SCW[SmartCategoryWorker]
        NMW[NewMediaWorker / AutoScanWorker]
    end
    subgraph Domain["Domain logic (pure Kotlin, unit-tested)"]
        DET[Detection, ImageQuality,<br/>Insights, SmartAlbums]
        INT[Categories, ScreenshotIntel,<br/>DocumentIntel, SmartSearch]
        SC[SmartClassifier, OriginAnalyser,<br/>ProvenanceParser, SmartRules]
    end
    Screens --> VM
    Screens --> SCM
    VM --> LIB & MR & PR & DB
    SCM --> SCS
    LIB --> DB
    SCS --> DB
    SW --> LIB & MR
    SW -- "when complete" --> SCW
    SCW --> SCS & LIB
    NMW --> SW
    VM & SW & SCW --> Domain
```

| Layer | Main files | Job |
|---|---|---|
| UI | `MainActivity.kt`, `ui/AppRoot.kt`, `ui/screens/*`, `ui/components/Components.kt`, `ui/theme/Theme.kt` | Draws everything; reads state, calls actions |
| State | `AppViewModel.kt`, `smartcat/SmartCategoriesModel.kt` | Holds UI state, navigation and actions; recomputes derived data in the background |
| Data | `data/Library.kt`, `data/MediaRepo.kt`, `data/Prefs.kt`, `data/db/*`, `smartcat/SmartCategoryStore.kt`, `smartcat/data/*` | MediaStore reading, Room database, settings |
| Work | `work/ScanWorker.kt`, `work/Analyzer.kt`, `smartcat/SmartCategoryWorker.kt`, `smartcat/MetadataReader.kt` | Long-running scans with progress notifications, resumable |
| Domain | `domain/*`, `organise/*`, most of `smartcat/*` | Pure Kotlin rules: detection, quality, categories, documents, search, albums, Smart Categories |

---

## 2. Start-up flow

```mermaid
sequenceDiagram
    participant A as Android
    participant App as App.kt
    participant MA as MainActivity
    participant VM as AppViewModel
    participant R as AppRoot
    A->>App: process starts
    App->>App: arm new-photo watcher (if enabled), set up Coil thumbnail loader
    A->>MA: open the app
    MA->>VM: create (by viewModels)
    VM->>VM: load Library from Room, start recompute & search loops,<br/>observe scan job, views, favourites, albums, history,<br/>watch MediaStore for changes
    MA->>R: setContent { AppTheme { AppRoot } }
    R->>R: Phase.SPLASH -> SplashScreen
    R->>VM: finishSplash()
    VM-->>R: phase = ONBOARDING (first run) / PERMISSION (no access) / APP
    R->>R: Phase.APP -> MainApp -> MainTabs (Photos, Videos, Clean up)
    VM->>VM: refreshMedia(autoScan = true): query MediaStore, prune deleted files,<br/>start an incremental scan if new items exist and a scan ran before
```

1. **`App.kt`** runs when the process starts. It arms the new-photo watcher (a WorkManager job
   triggered by MediaStore changes) and configures the thumbnail loader.
2. **`MainActivity`** creates the `AppViewModel` and shows `AppTheme { AppRoot(vm) }`. Every time
   the user comes back, it re-checks permissions (they can change in system settings).
3. **`AppRoot`** shows the phase: Splash, then Onboarding (first run only), then Permission (if no
   access), then the app. The permission request launcher lives here.
4. **`AppViewModel.init`** loads the `Library` from Room, starts the background loops and watches
   MediaStore so photos added or deleted by other apps appear automatically.

---

## 3. Navigation

Navigation doesn't use a library. `AppViewModel.stack` is a list of `Route` objects (defined in
`AppViewModel.kt`); the last one is on screen.

- `vm.push(route)` opens a screen, `vm.pop()` goes back, `vm.replaceTop(route)` swaps the top screen.
- `Route.Main` shows five tabs in a floating rounded bottom bar, in `Tabs.ORDER`: `Tabs.PHOTOS`,
  `Tabs.VIDEOS`, `Tabs.ALBUMS`, `Tabs.ORGANISE`, `Tabs.CLEANUP`. Each tab has a large title with
  round buttons: Search (`Route.Search`; on Videos it filters the tab in place), the Video Review
  Centre on Videos, sort and filter (`vm.filterSheet`) on Photos and Videos, and Settings
  (`Route.Settings`) on every tab. Chips above the Photos and Videos grids filter in one tap
  (Favourites, Large, each category); a locked category's chip opens its own page instead.
  Photos and Videos are grouped under day headers (Today, Yesterday, 12 Dec…). Albums starts
  with chips for all media (the Gallery), Favourites and Recently Added. Organise holds the scan
  card, the prompt box, a tile for every category in use and organisation progress. The Clean up tab
  holds the storage overview and a tile for each tool: duplicates, similar photos, large files,
  blurred photos, screenshots, video review, recycle bin and storage insights. Smart organisation status is in Settings.
- An open photo (`PhotoScreen`) has a bar that is always in view: share, album, category, read text, open with.
- Press and hold the app icon for Search, Smart Categories, Duplicates and Clean up (`Shortcuts.kt`,
  `vm.openShortcut`).
- `MainApp` in `AppRoot.kt` maps each route to its composable (for example
  `Route.PhotoDetail(uri)` to `PhotoScreen`, or `Route.SmartCategoryDetail(key)` to `SmartCategoryDetailScreen`).
- A photo opened full screen (`vm.viewing`, `FullscreenPhoto`) has a **Select text** button
  (`SelectText.kt`): `vm.wordsOn(uri)` reads the words and their places (`Analyzer.words`), and the user
  selects, copies or shares them. The words are not saved.
- The Back button pops the stack; on the main tabs it first returns to Photos.

The stack lives in the view model, so it survives screen rotation.

---

## 4. How the screens get their data

```mermaid
flowchart LR
    MS[(MediaStore)] -->|MediaRepo.query| media[vm.media]
    media -->|Scope.filter + Library.photo| photos[vm.photos]
    photos --> RL{{recomputeLoop<br/>debounced 250 ms}}
    RL --> analysis[vm.analysis<br/>copies, look-alikes,<br/>large, blurred]
    RL --> albums[vm.smartAlbums]
    RL --> storage[vm.storage<br/>insights & recommendations]
    RL --> stats[vm.orgStats]
    LIBV[Library.version] -->|changes| RL
    analysis & albums & storage & stats --> UI[Compose screens]
```

- `vm.media` is every photo/video from MediaStore. `vm.photos` is the subset in the folders the
  user chose, each joined with its scan results (`Library.photo()` builds a `Photo`).
- Whenever the media list, settings, the Library or views/favourites change, `invalidate()`
  bumps a counter. `recomputeLoop()` then rebuilds everything derived from it in the background
  (`Analysis.compute`, `SmartAlbums.buildAll`, `StorageInsights.compute`, stats). Updates are
  debounced to at most one every 250 ms.
- Compose observes these `mutableStateOf` properties and redraws the screens that use them.

---

## 5. The photo scan (ScanWorker)

**First scan.** The first time the user taps Scan, `vm.startScan()` opens `ScanSetupDialog` instead:
extra text languages (unticked), with sizes. Smart scan is packed in the app and on by default, so it isn't asked. The choices are saved in
`Prefs.pendingDownloads`, and `ScanWorker.downloadChosen()` downloads them before stage 1. Only scans the
user starts do this. A failed download never stops the scan: it stays pending and the scan card offers it again.

The scan is a WorkManager job (`work/ScanWorker.kt`). It runs with a progress notification, so it
keeps going when the app is closed. Only one scan can run at a time (unique work `photo_scan`).

```mermaid
flowchart TD
    S[Start: manual, daily auto-scan,<br/>new-photo trigger, or app start] --> Q[MediaRepo.query<br/>+ prune deleted files]
    Q --> SC[Scope.filter: chosen folders, videos?]
    SC --> S1["Stage 1 – Copies<br/>files sharing a byte size -> SHA-256<br/>(Analyzer.sha256, 64 KB chunks)"]
    S1 --> S2["Stage 2 – Analysis (new/changed items)<br/>720 px thumbnail -> ML Kit labels + text,<br/>dHash fingerprint, sharpness, brightness"]
    S2 --> S3["Stage 3 – Organise<br/>(no text read: OCR is on request, TextReadWorker),<br/>categories (Categoriser), screenshot type,<br/>document details (DocumentIntel)"]
    S3 --> H[Scan history row + Analysis summary]
    H --> N[Queue SmartCategoryWorker]
```

- **Incremental:** `IndexPolicy` decides what each item needs. New or changed files (different
  `dateModified`) are analysed again. Items processed by an older method only get what's
  missing. Unchanged items are skipped, so a re-scan of an unchanged library does almost nothing.
- **Resumable:** results are kept in the `Library` and written to Room in batches (`lib.save()`
  every 25-100 items). A scan that is stopped or killed resumes where it left off.
- **Private:** only Android thumbnails are decoded, never full-size photos. ML Kit runs offline.
- **Triggers:** the Scan button (`vm.startScan()`), `NewMediaWorker` (when photos are added, if
  "Organise new photos automatically" is on), `AutoScanWorker` (daily while charging, if on), and
  app start when new items exist.
- **Battery** (`work/ScanSaver.kt`): a deleted, moved or favourited photo starts no scan; a new-photo
  scan leaves alone what a stopped scan left (until the user scans again) and files that can't be
  read; up to 12 photos use one worker, so the models are opened once. Exact copies are analysed once.
  While the app is away and the phone isn't charging, a longer scan runs at background priority
  (`work/GentleThread.kt`). While the app is away,
  progress is updated every 5 s and the screens are rebuilt once, on return. When an update only
  changes the picture model's word tables, scores come from the kept vectors and no photo is opened.

---

## 6. Smart Categories (version 2.2)

Smart Categories is a separate module (`smartcat/`) built on top of the scan. It sorts images into
16 categories, about 100 subcategories and Unclassified, and records each image's origin
(AI or not) from its metadata.

```mermaid
flowchart TD
    SW[ScanWorker completes] --> Q[SmartCategoryScheduler.runSoon<br/>battery not low, one run at a time]
    OPEN[Smart Categories screen opened] --> Q
    Q --> W[SmartCategoryWorker]
    W --> F["Forget deleted images;<br/>pick images analysed by the scan that are new,<br/>changed, re-scanned or sorted by older rules<br/>(image_processing_state)"]
    F --> B[[Batches of 100]]
    B --> M{"Origin still valid?"}
    M -- no --> MR["MetadataReader: ProvenanceParser (XMP, C2PA, PNG text)<br/>+ ExifInterface -> OriginAnalyser"]
    M -- yes --> C
    MR --> C["SmartClassifier.classify(photo, origin, custom rules)<br/>labels + OCR text + existing categories +<br/>document/screenshot type + folder + shape"]
    C --> SV["SmartCategoryStore.saveBatch: one transaction<br/>image_classification, image_tag,<br/>image_origin_analysis, image_processing_state"]
    SV --> UI[SmartCategoriesModel recomputes -> screens update]
```

**Classification.** Each matching word or phrase (English, Malayalam script, romanised Malayalam),
ML Kit label, existing category, document or screenshot type, or app folder adds weighted
evidence, combined as `1 − Π(1 − w)`.
- One ordinary word (0.45) is never enough on its own.
- Results of 0.40 or more are stored, results of 0.60 or more are shown, and anything under 0.75 is worded "possibly".
- Images with nothing confident go to a home (People, Camera photos...; see New categories below), or to **Unclassified** if Settings → New categories is off.

**AI Generated** comes only from provenance, in this order:
1. **Confirmed AI provenance:** the file declares itself AI-made (IPTC/C2PA "trainedAlgorithmicMedia"), or it carries generator settings (Stable Diffusion, ComfyUI and others).
2. **Likely AI-generated:** a known AI tool is named in the metadata, file name or folder.
3. **Possibly edited:** an editing app, an edit history, or an AI composite declaration.
4. **Unknown origin:** none of the above.

Camera EXIF downgrades weak AI hints, so a camera photo is never called AI.

**User choices win.** Manual additions are always shown. Removed categories never come back,
even after a full rescan. Disabled categories are hidden, not deleted. Deleting a custom
category removes only its assignments; photos are never touched. All of these rules are in
`smartcat/SmartRules.kt`.

**New categories:** before sorting, the worker makes a category for every subject (dogs, cars...) that
at least one photo clearly shows, if Smart scan and Settings → New categories are on (`domain/NewCategories.kt`,
[NEW_CATEGORIES.md](NEW_CATEGORIES.md)). After sorting it makes homes for the photos that fit no category
(`domain/Homes.kt`), with or without Smart scan.

**Screens:** Organise tab → category tile (or View all → `SmartCategoriesScreen`) → category
(`SmartCategoryDetailScreen`: subcategory filter, sort, multi-select, change categories, share,
add to album) → photo (`PhotoScreen` with `SmartCategorySection`). The Tune icon opens
`SmartCategoryManageScreen`.

---

## 6b. Smart Gallery: videos (version 2.3)

Videos get their own module (`video/`) that reuses the scan and the Smart Categories store.

```mermaid
flowchart TD
    SW[ScanWorker completes] --> Q[VideoScheduler.runSoon<br/>battery not low, one run at a time]
    OPEN[Gallery / Review Centre opened] --> Q
    Q --> W[VideoWorker]
    W --> F["One MediaStore query; forget deleted videos<br/>(never on an empty list or limited access)"]
    F --> N{"New or changed?"}
    N -- yes --> R["VideoMetadataReader: MediaMetadataRetriever<br/>(length, resolution, bitrate, fps, audio, 3 x 64 px frames)<br/>+ BmffParser (XMP / C2PA boxes) -> OriginAnalyser"]
    N -- no --> C
    R --> C["VideoClassifier: Camera, WhatsApp, Screen Recordings,<br/>Downloaded, Movies, AI Generated, Social Media, custom"]
    C --> SV["Batches of 20: video_info + Smart Categories tables"]
    SV --> UI["Screens: Smart Video Categories, Gallery,<br/>Video Review Centre (VideoReview.compute)"]
```

- **No guessing.** A category needs evidence from the folder, file name or metadata; without it the video gets none. AI Generated comes from provenance first, then a whole-word AI tool name, and never for camera folders or screen recordings.
- **Live categories.** Large (100 MB+), Long (10 min+) and Recently Added are worked out when shown (`VideoClassifier.dynamicHits`), so they never go stale. Manual removals still apply.
- **Player.** `PlayerModel` (Media3 ExoPlayer in a view model) survives rotation, resumes from `video_playback` (`PlaybackRules`), and is released when the screen closes.
- **Review Centre.** Large, old, very long, exact copies (from the scan's SHA-256), possible duplicates and similar videos (length + three frame fingerprints), and unreadable files. Selections go through the existing review screen and Android's delete dialog (section 8). Nothing is selected or deleted automatically.
- **Gallery.** `GalleryScreen` shows All / Photos / Videos / Albums with date, category and sort filters, and search via `GalleryRules` (the Search tab's query parser). The existing photo screens are unchanged.

---

## 7. Data storage

All data is in the app's private storage. Photos themselves are never copied.

| Where | What |
|---|---|
| Room `media_item` | One row per photo/video: metadata, SHA-256 + stamp, dHash, sharpness, brightness, quality, labels, OCR text, versions |
| Room `media_category`, `doc_info` | Original categories (auto/manual/removed) and document details (with user corrections) |
| Room `album`, `album_media` | User albums (references only) |
| Room `view_history`, `favourite` | Recently Viewed and in-app favourites |
| Room `scan_history`, `cleanup_event` | History shown on Insights/Organisation |
| Room `image_category` … `image_processing_state` | Smart Categories (database version 3), photos and videos |
| Room `video_info`, `video_playback` | Video metadata and frame fingerprints, resume positions (database version 4) |
| SharedPreferences `settings` | All settings, recent searches, saved prompt views |
| Cache folder `thumbs/` | Coil thumbnail cache (150 MB max) |

`Library` and `SmartCategoryStore` keep in-memory copies (metadata and short text only), so
screens are instant even with 50,000 photos. Writes go through batched transactions. Migrations
1→2, 2→3 and 3→4 only add columns and tables, and there is no destructive fallback, so data is never
wiped on upgrade (`data/db/AppDatabase.kt`, checked by `MigrationTest`).

---

## 8. Selection and deletion (version 2.4)

Every screen that shows photos or videos uses the same building blocks (`ui/components/MediaGrid.kt`)
and the same deletion service (`data/MediaDeletionManager.kt`). No screen deletes on its own.

**Selection.** Gallery screens (Photos, Videos, albums, phone folders, Smart Categories, search,
Gallery) call `mediaItems(vm, scope, items)`. Long-press starts selection mode for that screen's
`scope`; tapping then toggles items; the top bar (`SelectionTopBar`) shows the count, the total size
and the photo/video mix, with Select all (of the current filtered list), Share, Delete, Cancel and
screen-specific actions (Add to album, Remove from album, Change categories, Remove from this
category). Selection is kept in `vm.selection` by media URI, so it survives scrolling, sorting and
refreshes. Back, Cancel and switching tabs end selection mode. The clean-up screens (duplicates,
similar, large, blurred, screenshots, Video Review Centre lists) keep their review screen.

```mermaid
sequenceDiagram
    participant U as User
    participant S as Any screen
    participant VM as AppViewModel
    participant D as MediaDeletionManager
    participant A as Android
    U->>S: Delete (selection bar, photo screen, video player)
    S->>VM: askDelete(uris) -> DeleteMediaDialog<br/>(name + type, or count + mix + size; bin; cloud note)
    U->>VM: confirm (clean-up screens: ReviewDeleteScreen -> confirmDelete)
    VM->>D: delete(items, toBin)
    D->>D: MediaRepo.stillPresent(): skip files already gone<br/>MediaRepo.ownedBy(): files this app created
    D->>A: own files: delete / move to bin directly<br/>others: createDeleteRequest / createTrashRequest (11+), per-file consent (10)
    A-->>U: system confirmation dialog (only when needed)
    U-->>A: Allow / Deny
    A-->>D: onConsentResult(ok)
    D->>D: re-check MediaStore -> DeletionResult (deleted, failed, already gone, cancelled)<br/>forget in Library, Smart Categories, video store, album links; cleanup_event row
    D-->>VM: onDeleted(): update lists, counts, storage, selection, snackbar (or receipt)
```

The app never assumes a deletion worked: the result is what MediaStore shows afterwards, so a
cancelled dialog or a partial failure is reported as such. On Android 11+ files go to the system
recycle bin by default (Settings), and the Recycle Bin screen can restore them or empty it. Only the
copy on this phone is removed; copies in the app's optional Google Drive backup stay in Drive, and backups made by other
apps (Google Photos and the like) are never touched. Removing an item from an album or a category
only changes the album or category, never the file.

---

## 9. Search flow

`SearchTab` → `vm.setSearch(text)` / `vm.setFilters(f)` → `searchLoop()` (debounced 200 ms) →
`QueryParser.parse(text)` recognises categories, screenshot types, document collections, videos,
"large", months, years and relative dates. The remaining words become terms.
`KeywordSearcher.search()` then matches the terms against labels, OCR text, file and folder
names and merchants, applies the filter chips, and sorts newest first. The screen shows what was
understood (`SearchQuery.explain()`). If every word describes something the picture model knows, `PictureSearcher`
puts the photos that show it first, best match first, before the keyword results (`docs/PHOTO_SEARCH.md`).

---

## 10. "Organise with a prompt" flow

`OrganiseScreen` → `vm.organize(prompt)`:
1. **Plan.** `Planner.offlinePlan()` builds a keyword plan on the phone. Nothing is sent anywhere
   (the optional Claude API key setting was removed; any saved key is cleared on start).
2. **Apply.** `Organizer.apply()` turns the plan into virtual albums: named rule albums, optional
   grouping by event/month/year/folder/kind/label, and "Everything else".
3. The result can be saved as a view (stored in Prefs) or kept as a real user album.

---

## 11. Background jobs at a glance

| Job | Unique name | Started by | Constraints |
|---|---|---|---|
| `ScanWorker` | `photo_scan` | Scan button, app start (new items), auto-scan, new-photo trigger | none (foreground notification, data sync type on every Android version) |
| `AutoScanWorker` | `photo_scan_auto` | Settings → Auto-scan | charging, battery not low, every 24 h |
| `NewMediaWorker` | `photo_new_media_watch` | App start (if auto-organise on) | MediaStore content trigger (1 – 10 s) |
| `SmartCategoryWorker` | `smart_categories` | Completed scan, Smart Categories screen, rescan | battery not low |
| `VideoWorker` | `video_index` | Completed scan, Gallery, Video Review Centre | battery not low |

---

## 12. Privacy controls

- **Settings → Clear scan data** removes all scan results and automatic Smart Categories.
  The user's own categories and document corrections are kept.
- **Organisation → Clear derived data** removes labels, text, categories, document details and
  automatic Smart Categories. Copy fingerprints are kept.
- **Organisation → Clear viewed history** clears Recently Viewed.
- Network use is limited to ads (after consent).

---

## 13. Tests and builds

- **Unit tests** (`app/src/test`, plain JVM) cover all domain logic: detection, quality, categories,
  documents, screenshots, search, albums, insights, incremental-scan rules, Smart Categories
  classifier, origin analysis and the metadata parser, including 50,000-item performance checks.
- **Instrumented tests** (`app/src/androidTest`, on emulators) cover Room and migrations, the
  Library, WorkManager, the end-to-end scan and Smart Categories pipelines on real MediaStore files,
  Compose UI tests, a screenshot walkthrough (including selection and the delete dialog), and
  `DeletionE2ETest` (single, bulk photo/video/mixed, already-gone and recycle-bin deletions on real
  MediaStore files).
- **GitHub Actions:** `build.yml` runs unit tests and builds APKs on every push (and publishes them
  to Releases from `main`); `instrumented-tests.yml` runs the emulator tests on API 29 and 34.

---

## 14. Where to change things

| To… | Edit |
|---|---|
| Add a Smart Category | `smartcat/SmartCatalog.kt` (definition), `smartcat/SmartClassifier.kt` (rules, bump `VERSION`), a unit test |
| Change the original categories | `domain/Categories.kt` (bump `Categoriser.VERSION`) |
| Add a smart album | `domain/SmartAlbums.kt` |
| Add a screen | a `Route` in `AppViewModel.kt`, a branch in `AppRoot.kt`, the composable in `ui/screens/` |
| Show photos/videos with select and delete | `mediaItems()` + `SelectionTopBar` + `SelectionBackHandler` from `ui/components/MediaGrid.kt` |
| Change how deletion works | `data/MediaDeletionManager.kt` only |
| Change the database | entity + DAO, bump the version in `AppDatabase.kt`, add a migration, extend `MigrationTest` |
| Change colours or fonts | `ui/theme/Theme.kt` |
| Choose which features show the PRO badge | `PRO_FEATURES` in `pro/ProFeature.kt` (a label only, nothing is locked) |
| Configure ads | `app/build.gradle.kts` (ids, `adsEnabled`) |
