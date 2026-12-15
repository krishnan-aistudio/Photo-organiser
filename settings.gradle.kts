/*
  FILE OVERVIEW
  Gradle settings: where Gradle downloads plugins and libraries from (Google's Maven, Google's mirror of
  Maven Central, Maven Central, Gradle Plugin Portal), the project name, and the single module ":app".
*/

// Repositories for Gradle plugins (Android, Kotlin, KSP).
pluginManagement {
    repositories {
        google()
        // Google's mirror of Maven Central first: CI runners often get HTTP 429 from Central itself.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}
// Repositories for libraries; modules may not declare their own.
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}
// Project name shown in Android Studio.
rootProject.name = "GalleryOrganiser"
// The app module (folder app/).
include(":app")
