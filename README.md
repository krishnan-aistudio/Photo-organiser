# FrameSort – Gallery Organizer

*Find, Clean, Organise Your Photos Easily.*

An Android app that organises your photos automatically (categories, smart albums,
screenshot and receipt intelligence, text search) and finds duplicate, similar, large and
blurred photos, and shows where your storage goes. Everything is analysed **on the phone**:
photos are never uploaded, and nothing is deleted until you review your choice and confirm
in Android's own dialog.

Kotlin · Jetpack Compose (Material 3) · MVVM + repository · Room · WorkManager · MediaStore ·
Android 10 (API 29) and newer.

## Documentation

- [docs/APPLICATION_FLOW.md](docs/APPLICATION_FLOW.md): how the app works end to end (architecture,
  start-up, scan pipeline, Smart Categories, storage, deletion, search, background jobs).
- [docs/GOOGLE_DRIVE_BACKUP.md](docs/GOOGLE_DRIVE_BACKUP.md): the optional Google Drive backup and the
  Google Cloud setup it needs before release.
- [docs/files/](docs/files/): one plain-text note per repository file, explaining its purpose.
- Every source file starts with a `FILE OVERVIEW` comment, and classes, functions and important
  steps carry doc comments.

## Features

| Area | What it does |
|---|---|
| Splash, onboarding, permission | Brand splash, 3 onboarding pages (Next / Skip / Get Started), a clear explanation of what is read. Handles Android 13+ granular permissions, Android 14+ *selected photos only*, denial, "don't ask again" (opens Settings) and revocation (re-checked every time the app returns). |
| Home | Storage summary (used / total / free from the system, photo and video counts), **Smart Organisation** progress, smart album cards, recent photos, **cleanup recommendations** with the space they could free (each file counted once), and scan status. |
| Smart categorisation | Every photo is sorted into one or more of: People & family, Nature, Food, Cars & vehicles, Pets & animals, Travel, Screenshots, Documents, Receipts & bills, Possible memes, Products, Social media, Other. Built from on-device ML Kit labels, text in the picture and file details, each with a confidence. Guesses below 60 % are hidden; 60–75 % are shown as "possibly". Categories are saved in Room and can be changed on any photo; your changes survive rescans. No face recognition. |
| **Smart Categories** (v2.2) | A separate section (Albums → Smart Categories) that sorts images into 16 categories with ~100 subcategories: Politics, AI Generated, News & Current Affairs, Memes & Entertainment, Ads & Marketing, Educational, Religious, Festivals & Celebrations (Onam, Vishu, Christmas, Eid, Diwali, New Year, birthdays, anniversaries), Finance & Business, Technology, Travel & Places, Food & Recipes, Sports, Documents, Social Media and Wallpapers, plus **Unclassified**. Multi-label, with confidence, method and model version per result; rules in English, Malayalam script and romanised Malayalam. **AI Generated** comes only from the file's provenance (IPTC digital source type, C2PA manifest, generator settings, known AI tools), labelled *Confirmed AI provenance*, *Likely AI-generated*, *Possibly edited* or *Unknown origin*. Category grid with counts, thumbnails and a "New" badge; per category: date sort, subcategory filter, multi-select, change categories, share, add to album. Manage screen: turn built-in categories off, create / rename / delete your own (with optional keywords). Background `SmartCategoryWorker` after each scan, batched and resumable. See [Smart Categories](#smart-categories). |
| **Smart Gallery** (v2.3) | **Videos everywhere.** Smart Video Categories: Camera, WhatsApp, Screen Recordings, Downloaded, Movies, AI Generated (from provenance), Social Media, Large, Long and Recently Added, plus your own video categories and manual changes. A built-in **Media3 player**: play/pause, seek, ±10 s, previous/next, speed, volume and brightness swipes, rotate, fullscreen, resume where you left off, video details. **Video Review Centre** (Clean tab): large, old, very long, exact copies, possible duplicates, similar and unreadable videos, previewable, with a suggested keeper; deletion only through the review screen and Android's dialog. **Gallery** (Albums tab): All / Photos / Videos / Albums with date, category and sort (date, size, length, name) filters and search. See [Smart Gallery](#smart-gallery). |
| **Gallery Organiser** (v2.4) | **Five tabs: Photos, Videos, Albums, Organise, Clean-up** in a floating rounded bottom bar (outlined icons over labels; the open tab is tinted and bold). Sort and filter is a round button in the Photos and Videos headers. Large titles with round Search and Settings buttons; photos grouped under day headers (Today, 12 Dec…) in an edge-to-edge grid; standard Material icons on the tabs and glossy 3D icon badges in lists. Organise holds the scan status, organisation progress, Smart Categories and Organise with a prompt; Clean up starts with the storage overview. **Photos** and **Videos** tabs with search, sort, category and album filters and a Large videos filter. **Albums** tab with phone folders (Camera, Screenshots, WhatsApp, Downloads…), your albums and smart albums, with photo/video counts. **Delete from anywhere:** long-press to select (count, size, Select all, Share, Delete, Cancel), or Delete on the photo screen and in the video player. One central `MediaDeletionManager`: re-checks files, removes the app's own files directly, asks Android for everything else, reports what was really deleted (partial failures and cancel included), and removes deleted files from categories, albums, search and video data. Only the copy on this phone is deleted. |
| Screenshot intelligence | Screenshots found from folder/file name (or, as "possibly", a screen-shaped PNG full of text) and sorted into payments, shopping, travel & bookings, chats, social media and other information, from their file name and OCR text. |
| Documents & receipts | Bills, shopping invoices, travel tickets, identity & other documents and general scanned documents. Merchant, date, total, currency and invoice/reference number are read from the text with simple rules and shown for **review and correction**; corrections are never overwritten. No numbers are read from identity documents. |
| Select text on a photo | Full screen → **Select text**: the words on the photo are marked; hold one and drag (or tap, or move the handles) to select, then Copy, Select all or Share. Uses the same on-device readers as "Read text", including the language packs turned on; nothing is saved. |
| Search | Search tab: type everyday phrases ("car photos", "photos from December", "screenshots containing payment details", "train ticket", "large videos"), with filters for date, media type and category, suggestions and recent searches. It matches categories, labels, OCR text, dates and names, and with Smart sorting also what the photos show: "red car", "kids on a beach" ([docs/PHOTO_SEARCH.md](docs/PHOTO_SEARCH.md)). |
| More like this | Under every open photo: the photos that look like it, from the same picture model. |
| Best photo | Quality score from sharpness, brightness/exposure and resolution. Similar groups recommend one photo with a reason ("Recommended because this photo is sharper and better exposed."). A Best Photos album. Nothing is deleted automatically. |
| Duplicates | Files with the same byte size are hashed with SHA-256 (streamed in 64 KB chunks). Only matching hashes count as copies, never names or sizes. Groups show size and date, a suggested keeper with the reason, **Select all except best copy**, and the space you can free. |
| Similar photos | 64-bit difference hash from a thumbnail, compared only for photos taken within 30 min of each other with the same shape. Each group is labelled **Very similar** or **Possibly similar**. With Smart sorting, shots taken within 5 min of the same scene from another angle or in other light are grouped as **Same scene**; these are never part of "Select all except best". A **Compare** screen shows full previews, sharpness and % similarity, with **Keep this one**. Nothing is pre-selected. |
| Large files | Sort by size or date, filter photos or videos, threshold 5–100 MB, with dimensions and video length shown. |
| Blurred photos | Laplacian-variance sharpness estimate on a 360 px grey copy: *Potentially blurred*, *Low sharpness*, *Clear*. Clearly labelled as estimates. |
| Safe deletion | Review screen (thumbnails, count, size), an extra confirmation if every copy in a group is selected, then Android's dialog (`createTrashRequest` / `createDeleteRequest` on 11+, per-item consent on 10). Files are checked again before and after: the **receipt** reports deleted, already gone and not deleted. The database and storage figures refresh afterwards. Recycle bin with restore on Android 11+. |
| Albums | Automatically maintained smart albums: Recently Added, Recently Viewed (photos opened in this app), Screenshots, Documents, Receipts, Travel, Food, Family, Videos, Large Files, Favourites (gallery favourites on Android 11+ plus ones marked here), Blurry, Similar and Best Photos, plus category albums, document collections and screenshot types. Each card shows count, thumbnail and total size; every album sorts by date, size or name. They are database queries over MediaStore references. **Your own albums**: create, rename, delete, add and remove photos. They are virtual (references only) and files never move. **Organise with a prompt** (from v1) is kept and can save results as albums. |
| Storage insights | Donut chart (photos, videos, screenshots, apps & other, free), storage by type (photos, videos, screenshots, duplicate copies, similar photos, large files, documents & receipts), recommendations (review duplicates, large videos, old screenshots, blurry and similar photos) with an estimate of recoverable space that counts each file once, plus scan and clean-up history. Opened from Home or Clean. |
| Background scan | WorkManager with a progress notification. Three stages: copies (SHA-256), analysis (labels, fingerprint, sharpness, brightness), organise (categories, screenshot type, document details). **Text in pictures (OCR)** is read during the scan only for screenshots and pictures likely to carry text (ML Kit labels such as Paper, Receipt, Poster, Newspaper, or chat/download/scan folders and document-like file names; `IndexPolicy.needsScanText`, Settings switch "Read text while scanning"); any other photo on request: "Read text" on a photo, "Read text (OCR)" on a selection, or Settings → Text in photos → "Read text in all photos" (`TextReadWorker`, a 1600 px read on the phone), after which receipts, screenshot types, text search and Smart Categories use it. Incremental: only new, changed or older-method items are processed. Results are written to Room in batches, so a stopped or killed scan resumes. **New photos** are noticed with a WorkManager content-URI trigger even when the app is closed (on by default after the first scan), plus the optional daily **Auto-scan** while charging. |
| Organisation screen | Scanned, categorised and pending counts, status, last scan, counts per category, and privacy controls: re-sort everything, clear labels/text/categories (keeps your edits), clear view history. |
| Settings (tab) | Theme, smart organisation (organise new photos automatically, organisation status), scan preferences (videos, folders, large-file size, auto-scan, scan now, clear scan data), recycle-bin choice, text in photos (OCR on request), privacy policy, ad privacy choices, photo access, help & support, version. |
| Storage screen | *Clear storage* in the phone's Settings opens this screen (`ManageSpaceActivity`) instead of erasing the app. Albums, categories and settings are kept; only temporary files can be cleared. Uninstalling still removes everything. |
| **Google Drive backup** | Optional. Settings → Google Drive backup → *Sign in with Google*, then pick Smart Categories and your albums. Their photos are uploaded to **FrameSort/<category>** in your own Drive (one folder per category or album), once a day and on *Back up now*, Wi-Fi only by default, optionally only while charging. New and edited photos only; the app asks only for the `drive.file` permission (it sees only what it creates). Photos only: category lists are not uploaded. *Sign out* stops it and removes access. Needs a Google Cloud OAuth setup, see [docs/GOOGLE_DRIVE_BACKUP.md](docs/GOOGLE_DRIVE_BACKUP.md). |
| Ads | AdMob banners on Albums and Insights only, after the UMP consent check. Never on clean-up, review, deletion or photo previews. No feature is behind an ad. |

## Project structure

```
app/src/main/java/com/promptphotos/app/
  App.kt                      Coil image loader with bounded memory + disk thumbnail cache
  MainActivity.kt             Compose host; re-checks permissions on every resume
  AppViewModel.kt             UI state, navigation stack, analysis, albums, search, deletion flow
  data/
    Library.kt                In-memory index backed by Room; resume / prune / change detection
    LegacyImport.kt           One-time import of v1 JSON scan files into Room
    MediaRepo.kt              MediaStore queries (read-only), recycle bin, existence checks
    Prefs.kt                  Settings; DeviceInfo (StatFs, app data size)
    LabelCodec.kt             Label text format stored in Room
    db/Entities.kt            MediaItem, Album, AlbumMedia, ScanHistory, CleanupEvent,
                              MediaCategory, DocInfo, View, Favourite
    db/AppDatabase.kt         DAOs, the Room database and migrations (v1 → v2 → v3)
  domain/
    Model.kt                  MediaItem, Photo, IndexInfo, Scope, formatting
    Detection.kt              Exact groups (SHA-256), similar groups (dHash), keep suggestion
    ImageQuality.kt           Sharpness, brightness/exposure, quality score, best-photo reasons
    Insights.kt               Analysis, storage breakdown, storage insights, delete guard
    Categories.kt             Categories, confidence and the categoriser          (categorisation)
    ScreenshotIntel.kt        Screenshot detection and types                      (screenshots)
    DocumentIntel.kt          Document types, collections and field extraction    (OCR)
    SmartAlbums.kt            Automatic albums as queries, album sorting          (albums)
    SmartSearch.kt            Query parser, keyword searcher, PhotoSearcher API   (search)
    IndexPolicy.kt            Incremental scanning rules                          (scanner)
  smartcat/                   Smart Categories (v2.2), separate from the code above
    SmartCatalog.kt           The built-in categories and subcategories (add new ones here)
    SmartClassifier.kt        Rules: words/phrases (EN, Malayalam, romanised), labels, existing results
    SmartRules.kt             Which categories are shown; manual add/remove rules
    OriginAnalyser.kt         Origin from metadata only: confirmed / likely AI, possibly edited, unknown
    ProvenanceParser.kt       Walks JPEG/PNG/WebP metadata blocks (XMP, C2PA, PNG text), skips pixels
    MetadataReader.kt         EXIF + parser on the phone
    TextLanguage.kt           Script of the text (Malayalam, Devanagari, Tamil, Arabic, Latin)
    SmartCategoryStore.kt     Room-backed shared store, manual choices, custom categories
    SmartCategoryWorker.kt    Batched, resumable WorkManager job + scheduler
    SmartCategoriesModel.kt   Screen state
    data/SmartEntities.kt     image_category, image_classification, image_tag,
                              image_origin_analysis, image_processing_state + DAO
  work/
    Analyzer.kt               Thumbnail → ML Kit labels/text, dHash, sharpness, brightness;
                              larger text read; SHA-256 streaming
    ScanWorker.kt             Staged resumable scan, new-photo watcher, auto-scan, scheduler
  permissions/MediaAccess.kt  Permissions per Android version; none / limited / full
  organise/                   Prompt organiser (Planner, Organizer) from v1
  ads/Ads.kt                  AdMob + UMP consent + labelled banner
  pro/                        FrameSort Pro: which features, Google Play payments and free trial
  ui/
    AppRoot.kt                Phases (splash → onboarding → permission → app), tabs, routes
    theme/Theme.kt            Design system (colours, shapes, type)
    components/Components.kt  Cards, storage ring, donut chart, selectable thumbnails, bars
    screens/                  Intro, Albums, Search, Clean Up, Delete, Insights, Photo,
                              Organisation and document review (SmartScreens), Settings,
                              Smart Categories grid / category / assign / manage (SmartCategoryScreens)
app/src/test/                 JVM unit tests (categoriser, screenshots, OCR fields, search,
                              albums, storage, incremental scanning, quality)
app/src/androidTest/          Room + migration, Library, WorkManager, end-to-end pipeline on
                              real MediaStore files, Compose UI and screenshot walkthrough
```

## Metadata the app uses

File name, size, date taken and modified, width and height, MIME type, folder (relative
path), video length, and Android-made thumbnails (720 px for analysis, tile-sized for the UI).
From the thumbnails it derives labels, readable text, a look-alike fingerprint, sharpness and
brightness values; screenshots and photos with text are read once more at 1600 px so small print
is legible. From those it works out categories with confidence, a screenshot type, and document
details (type, merchant, date, total, reference). It also keeps which photos you opened in the
app (for Recently Viewed), favourites you mark here, and your last 10 searches. A SHA-256 hash is computed only for files that share a byte size with another file.
Everything is stored in the app's private database. See [PRIVACY_POLICY.md](PRIVACY_POLICY.md).

## Build

**From GitHub (no setup):** every push builds the app with GitHub Actions. Pushes to `main`
publish `FrameSort.apk` (arm64) to
**Releases → latest**. Other branches attach the APKs to the run as an artifact.

**Locally:**

1. Install Android Studio (Meerkat Feature Drop or newer) with JDK 17 and Android SDK 36.
2. Open this folder and let Gradle sync.
3. Run the `app` configuration on a phone or emulator with Android 10+.

Command line (Gradle 8.11.1+):

```bash
gradle testDebugUnitTest          # unit tests
gradle assembleDebug              # debug APKs in app/build/outputs/apk/debug/
gradle connectedDebugAndroidTest  # on-device tests (use an emulator, see below)
```

## Generate a release APK

```bash
gradle assembleRelease
# app/build/outputs/apk/release/app-arm64-v8a-release.apk   most phones
# app/build/outputs/apk/release/app-armeabi-v7a-release.apk older 32-bit phones
```

Release builds are shrunk with R8 and signed with your private release key, which is never
committed: GitHub Actions reads it from repository secrets, and your computer from
`keystore.properties`. Without a key the release APKs are unsigned. Setup steps are in
[docs/RELEASE_SIGNING.md](docs/RELEASE_SIGNING.md). For Google Play, build an App Bundle with
`gradle bundleRelease` and use Play App Signing.

## Ads configuration

All ad settings are at the top of `app/build.gradle.kts`:

```kotlin
val adsEnabled = true
val admobAppId = "ca-app-pub-2027833420442132~9940231787"     // the app's AdMob app id (release)
val bannerAdUnitId = "ca-app-pub-2027833420442132/6578058500" // the app's banner (release)
val testAdmobAppId = "ca-app-pub-3940256099942544~3347511713"     // Google TEST ids (debug)
val testBannerAdUnitId = "ca-app-pub-3940256099942544/9214589741"
```

Release builds show real ads; debug builds and the emulator tests show Google's test ads. Set
`adsEnabled = false` to ship without ads. The banner shows until Pro is bought. Set up the
consent message in AdMob → *Privacy & messaging*. The Play *Data safety*
form must declare the AdMob SDK.

## FrameSort Pro (payments)

The app is free to install. Pro features need a subscription bought through Google Play, which starts
with a 7-day free trial and also removes the ads. Google allows one trial per account, also after a
reinstall. Prices and the trial are set in Play Console, never in the code. Product
names, setup and testing: [docs/PRO_PAYMENTS.md](docs/PRO_PAYMENTS.md).

## Tests

- **Unit (JVM, run in CI):** exact-duplicate rules (hash match required; same size, same name
  or missing hash are not enough), similar grouping (time window, shape, distance, confidence,
  exclusions), keep suggestions, dHash, Laplacian sharpness on synthetic sharp and blurred
  images, storage maths, analysis on empty, one-photo and mixed libraries, the delete guard,
  smart albums, scope filtering, the label codec and formatting.
- **Instrumented:** Room operations (upsert, delete, albums with cascade, interrupted scans),
  resume after interruption and change detection, prune protection with limited access,
  `ScanWorker` without permission, permission sets per API level, onboarding navigation and
  the delete review's extra confirmation.
  Run with **Actions → Instrumented tests (emulator) → Run workflow** (API 29 and 34), or
  `gradle connectedDebugAndroidTest` on an emulator. Don't run them on your own phone, because
  they share the app's database.

## Development checklist

**Done**
- [x] Gradle (minSdk 29, target 36), Room via KSP, BuildConfig, R8, per-chip APKs
- [x] Design system in the FrameSort blue style, new launcher icon, Android 12+ splash
- [x] Splash, onboarding (3 pages), permission screen with limited / denied / revoked states
- [x] Bottom navigation: Home, Albums, Clean Up, Insights
- [x] Home dashboard with real device storage and scan-derived counts
- [x] Duplicate finder (size → SHA-256), Select all except best copy, reclaimable space
- [x] Similar photos with confidence, compare view, keep preferred, no pre-selection
- [x] Large files (sort, filter, threshold, dimensions, duration)
- [x] Blurred photos (Laplacian variance, three classes, labelled as estimates)
- [x] Storage analysis donut, breakdown and clean-up summary
- [x] Smart albums and user albums (create, rename, delete, add, remove, sort)
- [x] Safe deletion: review, whole-group guard, Android consent, verified receipt, recycle bin
- [x] Room database with indexes; one-time import of v1 scans
- [x] Resumable staged WorkManager scan, progress notification, scan history, auto-scan
- [x] AdMob banners with UMP consent and test ids, kept separate from app logic
- [x] Settings, privacy policy (in app and in this repo), help, version
- [x] Unit tests in CI; instrumented tests compiled in CI and runnable on emulators

**Pending or deliberately different (see Limitations)**
- [ ] Your own AdMob ids and consent message; Play Console listing and Data safety form
- [ ] Your own release signing key
- [ ] Hand-tuning the blur thresholds and similarity distance against a labelled set of your photos
- [ ] Real-device testing on several Android versions and a 50,000-photo library

## Limitations and choices

- **Places album:** not included. It would need `ACCESS_MEDIA_LOCATION` and reverse
  geocoding (usually a network service). It is listed under Ideas instead of being faked.
- **People album:** uses labels such as selfie, smile and crowd. There is no face recognition,
  as the brief asked.
- **Blur detection** is a heuristic. Plain scenes (sky, night, white walls) can be flagged, so the
  UI says "estimate" everywhere and never pre-selects.
- **Similar photos** are compared only within 30 minutes of each other. This keeps 50,000-photo
  libraries fast and avoids false matches across years. Photos edited much later may be missed.
- **Duplicate groups are not stored in the database.** Hashes and fingerprints are stored, and
  groups are rebuilt from them in well under a second. A stored group would go stale the moment
  a file is deleted elsewhere. Scan history keeps the counts.
- **Dependency injection:** a small manual setup (singletons for the database and library),
  which the SnapSort plan allows for an MVP. Hilt can be added later without changing the
  screens.
- **Navigation:** a typed back stack in the view model rather than Navigation Compose. Screens
  take real objects (an album, a group) instead of string routes, and the stack survives rotation.
- **Rewarded ad:** not added. No feature is held back, so there is nothing honest to reward;
  the brief marked it optional.
- **Organise with a prompt** works on the phone by keywords; nothing is sent anywhere. The
  optional Claude API key setting was removed, and a key saved by an older version is cleared.

## Smart Categories

**Pipeline.** New image → the existing scan reads ML Kit labels and text (nothing is analysed
twice) → `SmartCategoryWorker` reads the file's metadata blocks (EXIF, XMP, C2PA, PNG text;
never pixels) → checks the saved processing status → classifies → saves classifications, tags
and origin in one transaction per batch of 100 → the screens update. It runs after every
completed scan and when the Smart Categories screen opens, waits while the battery is low, and
skips any image whose file, scan results, rules and metadata version are unchanged. A stopped or
killed run resumes from the last saved batch; unreadable files are retried up to 3 times.

**Confidence.** Each word, phrase or label adds weighted evidence, combined as 1 − Π(1 − w). One
ordinary word (0.45) is never enough; results under 0.60 are stored but not shown (so a future
threshold change needs no rescan), 0.60–0.75 is "possibly", above is "likely". Images with
nothing confident go to a broad category or to where they came from (Camera photos, WhatsApp photos...),
and to **Unclassified** only if Settings → New categories is off.

**AI provenance.** *Confirmed* needs an IPTC/C2PA "trainedAlgorithmicMedia" declaration or
embedded generator settings (Stable Diffusion, ComfyUI, NovelAI, InvokeAI). *Likely* is a known AI
tool named in the metadata or in the file name/folder (e.g. `DALL·E …`, `Gemini_Generated_Image_…`).
Camera EXIF downgrades weak hints to *Possibly edited*, as does editing software or an AI
composite declaration. C2PA signatures are detected but **not cryptographically verified**.

**Database v3.** Migration 2 → 3 only creates five tables and their indexes; nothing existing is
changed. `image_category` (unique key, parent id, system flag, enabled flag, keywords),
`image_classification` (unique per image + category, cascade on category delete, confidence,
source, model version, time), `image_tag` (content type, language, matched words),
`image_origin_analysis` (one per image), `image_processing_state` (resume and change detection).
Built-in categories are seeded by key on first use.

**Adding a category later.** Add a `CategoryDef` to `SmartCatalog.TOP` or `SUBS` (new key, never
reuse one), add its words to `TERMS` or labels to `LABELS` in `SmartClassifier`, bump
`SmartClassifier.VERSION`, and add a unit test. On the next run the category is seeded and every
image is re-sorted from saved results (no image is re-read). No schema change is needed. Users can
also create their own categories with keywords in the app.

**Limits.** ML Kit's on-device text recogniser reads Latin script only here (ML Kit has no
Malayalam model), so Malayalam rules fire only when Malayalam text reaches the app; romanised
Malayalam works. Faces are not recognised, so political leaders, sports players and celebrities
are found from text, not faces. HEIC C2PA manifests are not analysed (videos are, see Smart Gallery). Rules are
keyword-based and will make mistakes; every result can be corrected and corrections are kept.

## Smart Gallery

**Indexing.** `VideoWorker` runs after each completed scan and when the Gallery or Review Centre
opens (battery not low). One MediaStore query per run; only new or changed videos are read, with
`MediaMetadataRetriever` (length, resolution, bitrate, frame rate, audio, three 64 px frames for
fingerprints; never full-size frames) and `BmffParser` for XMP/C2PA boxes (at most 2 MB of
metadata, the media data is skipped). Damaged or unsupported files are marked unreadable. Results
are saved in batches of 20 and a stopped run resumes. Deleted videos are forgotten, but never on an
empty result or limited photo access.

**Database v4.** Migration 3 → 4 only creates `video_info` and `video_playback`. Video categories
use the Smart Categories tables with keys starting `vid_` (built-in) or `custom_vid_` (yours).

**Duplicates.** Exact copies come from the scan's SHA-256. *Possible duplicates* (same length within
0.5 s, same shape, near-identical frame fingerprints) and *Similar videos* are suggestions to review.

**Dependencies and permissions.** Adds `androidx.media3:media3-exoplayer` and `media3-ui` 1.4.1. No
new permissions: `READ_MEDIA_VIDEO` was already declared, brightness uses the window, volume uses
`AudioManager` and the screen stays on with `keepScreenOn`.

**Cloud.** Optional Google Drive backup of chosen categories and albums was added later; see
[docs/GOOGLE_DRIVE_BACKUP.md](docs/GOOGLE_DRIVE_BACKUP.md).

## Ideas for later

Places album (opt-in location), a TensorFlow Lite classifier and Malayalam OCR for Smart Categories, cryptographic C2PA verification, a one-time ad-free
purchase, export or backup of albums, a "keep" list so photos you have reviewed are not
suggested again, a home-screen widget showing free space, and more languages.
