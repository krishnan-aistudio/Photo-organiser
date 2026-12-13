/*
  FILE OVERVIEW
  Gradle settings: where Gradle downloads plugins and libraries from (Google's Maven, Maven Central,
  Gradle Plugin Portal), the project name, and the single module ":app".
*/

// Repositories for Gradle plugins (Android, Kotlin, KSP).
pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
// Repositories for libraries; modules may not declare their own.
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
// Project name shown in Android Studio.
rootProject.name = "PromptPhotoOrganiser"
// The app module (folder app/).
include(":app")
