# R8/ProGuard rules for the release build (code shrinking and obfuscation). WorkManager creates
# workers by class name, so their constructors must be kept.

# Keep the background scan worker (WorkManager creates it by name).
-keep class com.promptphotos.app.work.ScanWorker { <init>(...); }
-keep class com.promptphotos.app.work.AutoScanWorker { <init>(...); }
-keep class com.promptphotos.app.smartcat.SmartCategoryWorker { <init>(...); }
-keep class com.promptphotos.app.faces.FaceWorker { <init>(...); }
-keep class com.promptphotos.app.backup.BackupWorker { <init>(...); }
