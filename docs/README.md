# Documentation

- **[APPLICATION_FLOW.md](APPLICATION_FLOW.md)**: how the whole app works. It covers architecture,
  start-up, navigation, data flow, the photo scan, Smart Categories, storage, deletion, search,
  prompts, background jobs, privacy, Indian-language text, the Document Organiser, the ID lock,
  tests and where to change things.
- **[files/](files/)**: one plain-text note per file in the repository, at the same path with
  `.txt` added. Each note explains the file's purpose, what it contains and which files use it.
  For example, `app/src/main/java/com/promptphotos/app/AppViewModel.kt` is explained in
  `docs/files/app/src/main/java/com/promptphotos/app/AppViewModel.kt.txt`.
- **In the code**: every source file starts with a `FILE OVERVIEW` comment, and classes,
  functions, properties and the important steps inside functions carry doc comments.

## Index of file notes

| Area | Files |
|---|---|
| App entry | `App.kt`, `MainActivity.kt`, `AppViewModel.kt` |
| Data | `data/Library.kt`, `data/MediaRepo.kt`, `data/Prefs.kt`, `data/LabelCodec.kt`, `data/LegacyImport.kt`, `data/db/Entities.kt`, `data/db/AppDatabase.kt` |
| Domain logic | `domain/Model.kt`, `Detection.kt`, `ImageQuality.kt`, `Insights.kt`, `Categories.kt`, `ScreenshotIntel.kt`, `DocumentIntel.kt`, `SmartAlbums.kt`, `SmartSearch.kt`, `IndexPolicy.kt`, `DayGroups.kt` |
| Background work | `work/ScanWorker.kt`, `work/Analyzer.kt`, `work/TextReadWorker.kt` |
| Documents (Docs tab) | `docs/DocAccess.kt`, `DocReader.kt`, `DocText.kt`, `DocClassifier.kt`, `DocScanWorker.kt`, `DocsModel.kt`, `docs/data/DocDatabase.kt`, `ui/screens/DocsScreens.kt` |
| Security | `security/IdText.kt`, `security/TextVault.kt`, `security/IdUnlock.kt`, `ui/screens/IdLockScreen.kt` |
| Indian-language text | `domain/IndicText.kt`, `work/IndicOcr.kt`, `smartcat/IndicTerms.kt` |
| Smart Categories | `smartcat/SmartCatalog.kt`, `SmartClassifier.kt`, `SmartRules.kt`, `OriginAnalyser.kt`, `ProvenanceParser.kt`, `MetadataReader.kt`, `TextLanguage.kt`, `SmartCategoryStore.kt`, `SmartCategoryWorker.kt`, `SmartCategoriesModel.kt`, `data/SmartEntities.kt` |
| Prompt organiser | `organise/Planner.kt`, `organise/Organizer.kt` |
| Other | `permissions/MediaAccess.kt`, `ads/Ads.kt` |
| UI | `ui/AppRoot.kt`, `ui/theme/Theme.kt`, `ui/components/Components.kt`, `ui/components/FullscreenPhoto.kt`, `ui/screens/*` |
| Tests | `app/src/test/*` (JVM), `app/src/androidTest/*` (emulator) |
| Build & CI | `settings.gradle.kts`, `build.gradle.kts`, `app/build.gradle.kts`, `gradle.properties`, `app/proguard-rules.pro`, `.github/workflows/*.yml`, `AndroidManifest.xml`, `res/*` |
