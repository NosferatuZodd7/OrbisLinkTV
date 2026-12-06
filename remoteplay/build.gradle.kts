plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "io.github.nosferatuzodd7.orbislinktv.remoteplay"
    compileSdk {
        // Compose 1.13 (BOM 2026.12) requires API 37.1.
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        minSdk = 28
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
