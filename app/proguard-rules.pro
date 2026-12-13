# Keep the background scan worker (WorkManager creates it by name).
-keep class com.promptphotos.app.work.ScanWorker { <init>(...); }
-keep class com.promptphotos.app.work.AutoScanWorker { <init>(...); }
-keep class com.promptphotos.app.smartcat.SmartCategoryWorker { <init>(...); }
