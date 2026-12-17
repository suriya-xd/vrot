plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

// Copied from Cents (dev.suriya.synccore). Keep it app-agnostic: set SyncCore.userAgent and
// SyncCore.appName in Application.onCreate. AGP 9 compiles Kotlin itself, so no kotlin-android plugin.
android {
    namespace = "dev.suriya.synccore"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    api(libs.okhttp)
    implementation(libs.okhttp.doh)
    api(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.jgit)
}
