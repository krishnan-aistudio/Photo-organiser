/*
  FILE OVERVIEW
  Root build file: declares the Gradle plugin versions used by the app module
  (Android Gradle Plugin 8.10.1, Kotlin 2.0.21, Compose compiler, KSP) without applying them here.
*/

plugins {
    // Android application plugin.
    id("com.android.application") version "8.10.1" apply false
    // Kotlin for Android.
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    // Jetpack Compose compiler plugin.
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    // Generates the Room database code at build time.
    id("com.google.devtools.ksp") version "2.0.21-1.0.27" apply false
}
