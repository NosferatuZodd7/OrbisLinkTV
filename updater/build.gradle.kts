plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "io.github.nosferatuzodd7.orbislinktv.updater"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        minSdk = 28
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // org.json is only real under Robolectric.
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    api(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric) {
        // Same as :app: the 165 MB native runtime only serves NATIVE graphics/SQLite modes, unused here.
        exclude(group = "org.robolectric", module = "nativeruntime-dist-compat")
    }
    testImplementation(libs.kotlinx.coroutines.test)
}
