# R8/ProGuard rules for the release build (code shrinking and obfuscation). WorkManager creates
# workers by class name, so their constructors must be kept.

# Keep the background scan worker (WorkManager creates it by name).
-keep class com.promptphotos.app.work.ScanWorker { <init>(...); }
-keep class com.promptphotos.app.work.AutoScanWorker { <init>(...); }
-keep class com.promptphotos.app.smartcat.SmartCategoryWorker { <init>(...); }
-keep class com.promptphotos.app.backup.BackupWorker { <init>(...); }

# Tesseract4Android: its native code reads and calls these classes' fields and methods by name.
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
