plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "io.github.nosferatuzodd7.orbislinktv"
    compileSdk {
        // Compose 1.13 (BOM 2026.12) requires API 37.1.
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        // ADR-0004: fixed forever once a build is distributed.
        applicationId = "io.github.nosferatuzodd7.orbislinktv"
        minSdk = 28
        targetSdk = 37
        versionCode = 1
        versionName = providers.gradleProperty("VERSION_NAME").get()
    }

    buildFeatures {
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(project(":remoteplay"))
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.tv.material)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
}
