plugins {
    alias(libs.plugins.android.library)
}

// The Trophy Vault's logic (docs/design.md, "Trophy Vault"): read-only over the console's FTP, no screens. Its own
// module so that Robolectric's native runtime, which android.database.sqlite needs on the host, is on these tests'
// classpath only (the owner's decision), and the read-only and privacy checks cover exactly its sources.
android {
    namespace = "io.github.nosferatuzodd7.orbislinktv.trophies"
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

    // org.json and android.database.sqlite are only real under Robolectric.
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    // The FTP client the Payloads page uses; only its read operations are reached, through TrophyFtp.
    implementation(project(":remoteplay"))

    testImplementation(libs.junit)
    // Unlike the other modules, with Robolectric's native runtime (nativeruntime-dist-compat): SQLiteMode.NATIVE, the
    // default, runs the real SQLite the trophy_local.db reader uses. Allowed here only (docs/design.md).
    testImplementation(libs.robolectric)
}
