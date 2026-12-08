plugins {
    id("com.android.application") version "8.7.3" apply false
    id("org.jetbrains.kotlin.android") version "2.0.21" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.0.21" apply false
    // Generates the Room database code at build time.
    id("com.google.devtools.ksp") version "2.0.21-1.0.27" apply false
}
