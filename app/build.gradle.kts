plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The root LICENSE stays the only copy in the repo; the About screen reads this build-time copy from assets.
// Not a Copy task: the Variant API needs the output as a DirectoryProperty.
abstract class CopyLicenseAsset : DefaultTask() {
    @get:InputFile abstract val license: RegularFileProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        license.get().asFile.copyTo(outputDir.file("LICENSE").get().asFile, overwrite = true)
    }
}

val copyLicenseAsset = tasks.register<CopyLicenseAsset>("copyLicenseAsset") {
    license = rootProject.layout.projectDirectory.file("LICENSE")
}

androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(copyLicenseAsset, CopyLicenseAsset::outputDir)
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
        // ADR-0004: the ABIs :remoteplay builds; without this, AndroidX ships x86 libraries and the app crashes on x86 without libchiakijni.
        ndk { abiFilters += providers.gradleProperty("abis").orNull?.split(',') ?: listOf("armeabi-v7a", "arm64-v8a", "x86_64") }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // shortcut: test builds only, signed with this machine's debug key until there is a release key (D9c);
            // switching keys later means uninstalling the test build first.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Robolectric needs the merged resources and assets.
    testOptions.unitTests.isIncludeAndroidResources = true
}

dependencies {
    implementation(project(":remoteplay"))
    implementation(platform(libs.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.tv.material)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    // Registers the empty ComponentActivity that createComposeRule hosts screens in.
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric) {
        // shortcut: the 165 MB native runtime (Maven Central rate-limits it per IP) only serves GraphicsMode/SQLiteMode
        // NATIVE, which these tests do not use; drop this exclusion when Roborazzi screenshots (NATIVE graphics) are added.
        exclude(group = "org.robolectric", module = "nativeruntime-dist-compat")
    }
}
