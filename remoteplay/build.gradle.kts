plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "io.github.nosferatuzodd7.orbislinktv.remoteplay"
    compileSdk {
        // Compose 1.13 (BOM 2026.12) requires API 37.1.
        version = release(37) { minorApiLevel = 1 }
    }
    // ADR-0004 toolchain; the same NDK chiaki-ng's Android build uses.
    ndkVersion = "28.2.13676358"

    defaultConfig {
        minSdk = 28
        // Keeps the Kotlin method session-jni.c calls by name through R8 in the app's release build.
        consumerProguardFiles("consumer-rules.pro")

        ndk {
            // ADR-0004: armeabi-v7a is required (32-bit-only TV userspaces); no x86.
            // -Pabis=x86_64 builds one ABI while iterating; releases and CI build all three.
            abiFilters += providers.gradleProperty("abis").orNull?.split(',') ?: listOf("armeabi-v7a", "arm64-v8a", "x86_64")
        }

        externalNativeBuild {
            cmake {
                // 16 KB page size support, as in chiaki-ng's android/app/build.gradle.
                arguments += listOf(
                    "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON",
                    "-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384 -Wl,-z,common-page-size=16384",
                )
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // api: StateFlow is part of the public session and controller API.
    api(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    // MicCapture's test records from Robolectric's AudioRecord; nothing there needs the native runtime.
    testImplementation(libs.robolectric) { exclude(group = "org.robolectric", module = "nativeruntime-dist-compat") }
}
