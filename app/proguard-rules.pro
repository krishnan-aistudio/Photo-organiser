# Keep the background scan worker (WorkManager creates it by name).
-keep class com.promptphotos.app.ScanWorker { <init>(...); }
