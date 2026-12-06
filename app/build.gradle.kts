import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("com.google.devtools.ksp")
}

// API keys come from local.properties (local builds) or environment variables (CI builds).
val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use { load(it) }
}

fun secret(name: String): String =
    (localProps.getProperty(name) ?: System.getenv(name) ?: "").trim().replace("\"", "")

android {
    namespace = "com.personal.shelf"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.personal.playnext"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"

        buildConfigField("String", "TMDB_API_KEY", "\"${secret("TMDB_API_KEY")}\"")
        buildConfigField("String", "IGDB_CLIENT_ID", "\"${secret("IGDB_CLIENT_ID")}\"")
        buildConfigField("String", "IGDB_CLIENT_SECRET", "\"${secret("IGDB_CLIENT_SECRET")}\"")
        // Optional: IMDb / Rotten Tomatoes / Metacritic scores on details pages (free key from omdbapi.com).
        buildConfigField("String", "OMDB_API_KEY", "\"${secret("OMDB_API_KEY")}\"")
    }

    // Every build must be signed with the same key, or a new APK can't install over the old one
    // (and uninstalling wipes the library). Locally that's the standard debug keystore
    // (~/.android/debug.keystore). CI restores a copy of it from the SHELF_KEYSTORE_BASE64 secret
    // and points SHELF_KEYSTORE_FILE at it.
    signingConfigs {
        val keystore = secret("SHELF_KEYSTORE_FILE")
        if (keystore.isNotEmpty()) {
            getByName("debug") {
                storeFile = file(keystore)
                storePassword = secret("SHELF_KEYSTORE_PASSWORD").ifEmpty { "android" }
                keyAlias = secret("SHELF_KEY_ALIAS").ifEmpty { "androiddebugkey" }
                keyPassword = secret("SHELF_KEY_PASSWORD").ifEmpty { "android" }
            }
        }
    }

    buildTypes {
        release {
            // R8 optimizes and strips unused code. Compose runs noticeably smoother in an optimized,
            // non-debuggable build than in a debug one, so this is the build to use day to day.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Personal-use build: signed with the same key as debug builds so it installs directly.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

// Room writes each database version's schema to app/schemas so migrations can be checked against it.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.5")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-kotlinx-serialization:2.11.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    implementation("io.coil-kt:coil-compose:2.7.0")

    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.glance:glance-appwidget:1.1.1")
    implementation("androidx.glance:glance-material3:1.1.1")
}
