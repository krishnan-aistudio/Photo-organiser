/*
  FILE OVERVIEW
  Build configuration of the app module: plugins, ad ids, Android settings (SDK levels, version,
  release signing from secrets, release shrinking, per-CPU APKs), Room schema export, and all library dependencies.
*/

import java.util.Properties

// Plugins applied to this module.
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

// ---------------------------------------------------------------- Ads configuration
// Release builds use the app's own AdMob ids; debug builds (and the emulator tests) use Google's
// public TEST ids so no real ads are loaded or clicked while developing. Set ADS_ENABLED to
// false to ship without ads. Nothing else in the code needs changing.
val adsEnabled = true
val admobAppId = "ca-app-pub-2027833420442132~9940231787"
val bannerAdUnitId = "ca-app-pub-2027833420442132/6578058500"
// The ad watched to open a Pro feature. Empty: release builds open Pro features without an ad.
val rewardedAdUnitId = "ca-app-pub-2027833420442132/4266156716"
val testAdmobAppId = "ca-app-pub-3940256099942544~3347511713"
val testBannerAdUnitId = "ca-app-pub-3940256099942544/9214589741"
val testRewardedAdUnitId = "ca-app-pub-3940256099942544/5224354917"

// -PtestApp: a release build for trying things on a phone. It shows Google's test ads, is called
// "FrameSort Test" and installs beside the real app. Made by starting "Build APK" by hand on a branch.
val testApp = project.hasProperty("testApp")

// True for `gradle bundleRelease`, which makes the .aab file Google Play needs (docs/RELEASE_SIGNING.md).
val buildingBundle = gradle.startParameter.taskNames.any { it.substringAfterLast(":").startsWith("bundle") }

// Android settings.
android {
    // Package of the source code and generated classes (R, BuildConfig). Not visible to users;
    // it stays as it was when the app id below changed.
    namespace = "com.promptphotos.app"
    // Android SDK the app is compiled against.
    compileSdk = 36

    // Values baked into the app.
    defaultConfig {
        // The app's identity on phones and Google Play; it can't change after the first Play upload.
        // Builds before the FrameSort rename used com.promptphotos.app, so Android treats them as another app.
        applicationId = "com.framesort.gallery"
        minSdk = 29
        targetSdk = 36
        // Google Play refuses a version code it has already seen, so CI passes its run number.
        versionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 9
        versionName = "2.5.1"
        testInstrumentationRunner = "com.promptphotos.app.NoRewardedAdsRunner"

        buildConfigField("boolean", "ADS_ENABLED", adsEnabled.toString())

        // The bundle holds the same two chip types as the APKs below; Play sends each phone only its own.
        if (buildingBundle) ndk { abiFilters += setOf("arm64-v8a", "armeabi-v7a") }
    }

    // Release signing key. It is never committed: it comes from GitHub Actions secrets (environment
    // variables, see docs/RELEASE_SIGNING.md) or from keystore.properties in the project root on
    // your own computer. Its SHA-1 is what Google Sign-in / Drive backup recognises.
    // Debug builds use Android's own per-computer debug key.
    signingConfigs {
        val keyProps = rootProject.file("keystore.properties")
        val env = System.getenv()
        when {
            !env["RELEASE_KEYSTORE_FILE"].isNullOrEmpty() -> create("release") {
                storeFile = file(env.getValue("RELEASE_KEYSTORE_FILE"))
                storePassword = env["RELEASE_STORE_PASSWORD"]
                keyAlias = env["RELEASE_KEY_ALIAS"]
                keyPassword = env["RELEASE_KEY_PASSWORD"]
            }
            keyProps.exists() -> {
                val props = Properties().apply { keyProps.inputStream().use { load(it) } }
                create("release") {
                    storeFile = file(props.getProperty("storeFile"))
                    storePassword = props.getProperty("storePassword")
                    keyAlias = props.getProperty("keyAlias")
                    keyPassword = props.getProperty("keyPassword")
                }
            }
        }
    }

    // Release build: R8 shrinking and resource shrinking.
    buildTypes {
        // Debug: Google's test ads.
        debug {
            buildConfigField("String", "BANNER_AD_UNIT_ID", "\"$testBannerAdUnitId\"")
            buildConfigField("String", "REWARDED_AD_UNIT_ID", "\"$testRewardedAdUnitId\"")
            manifestPlaceholders["admobAppId"] = testAdmobAppId
        }
        release {
            // Release: the app's real AdMob ids (Google's test ids in the test app).
            if (testApp) applicationIdSuffix = ".test"
            buildConfigField("String", "BANNER_AD_UNIT_ID", "\"${if (testApp) testBannerAdUnitId else bannerAdUnitId}\"")
            buildConfigField("String", "REWARDED_AD_UNIT_ID", "\"${if (testApp) testRewardedAdUnitId else rewardedAdUnitId}\"")
            manifestPlaceholders["admobAppId"] = if (testApp) testAdmobAppId else admobAppId
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Without a release key the APK is left unsigned (it can't be installed), never signed
            // with a key other people could also have.
            signingConfig = signingConfigs.findByName("release")
        }
    }
    if (testApp) sourceSets.getByName("release").res.srcDir("src/testApp/res")
    // One APK per phone chip type keeps the download small. No universal APK for release.
    // The emulator tests pass -PuniversalApk: the x86_64 Android 10 emulator can't run ARM-only APKs.
    splits {
        abi {
            // Off for the bundle: Play does the splitting itself, and the two don't work together.
            isEnable = !buildingBundle
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = project.hasProperty("universalApk")
        }
    }
    // Java 17 bytecode.
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        // LiteRT 2.x (picture model) ships Kotlin metadata from a newer compiler; only its Java API is used.
        freeCompilerArgs += "-Xskip-metadata-version-check"
    }
    // This lint check crashes on the newer lifecycle library that LiteRT 2.x brings in (a lint bug, not an app error).
    lint { disable += "NullSafeMutableLiveData" }
    // Compose and the generated BuildConfig class.
    buildFeatures {
        compose = true
        buildConfig = true
    }
    // Android calls in JVM unit tests return defaults instead of throwing.
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
    // The picture model stays uncompressed in the APK: the app maps it from there instead of copying it to storage.
    androidResources {
        noCompress += "tflite"
    }
    // Duplicate licence files from libraries are dropped.
    packaging {
        resources.excludes += setOf("META-INF/LICENSE.md", "META-INF/LICENSE-notice.md")
    }
}

// KSP (Room code generator) options.
ksp {
    arg("room.generateKotlin", "true")
    // Schema JSON per database version, used to write and test migrations.
    arg("room.schemaLocation", "$projectDir/schemas")
}

// Libraries used by the app.
dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    // Local database for scan results, albums and history
    val room = "2.6.1"
    implementation("androidx.room:room-runtime:$room")
    implementation("androidx.room:room-ktx:$room")
    ksp("androidx.room:room-compiler:$room")

    // Background jobs.
    implementation("androidx.work:work-runtime-ktx:2.10.5")
    // Thumbnails (images and video frames).
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-video:2.7.0")

    // On-device photo understanding (free, offline)
    implementation("com.google.mlkit:image-labeling:17.0.9")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Indian languages: Tesseract, with language packs downloaded only when turned on in Settings.
    implementation("cz.adaptech.tesseract4android:tesseract4android:4.9.0")
    // "Smart scan": runs the picture model in assets/visual.
    implementation("com.google.ai.edge.litert:litert:2.3.0")
    // Camera / software / XMP tags for the Smart Categories provenance check
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    // Built-in video player
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")

    // Advertising and the consent form required in the EEA/UK
    implementation("com.google.android.gms:play-services-ads:23.6.0")
    implementation("com.google.android.ump:user-messaging-platform:3.1.0")

    // Sign in with Google and Drive access for the optional Google Drive backup
    implementation("com.google.android.gms:play-services-auth:22.0.0")

    // Fingerprint / face / screen-lock prompt before ID numbers are shown (needs a FragmentActivity).
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")

    // Coroutines, including await() for Google Play Services tasks.
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.8.1")

    // ---------------------------------------------------------------- tests
    // JVM unit tests.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")

    // On-device (instrumented) tests.
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.room:room-testing:$room")
    androidTestImplementation("androidx.work:work-testing:2.10.5")
    androidTestImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
