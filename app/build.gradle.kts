plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The root LICENSE and the third-party licences stay the only copies in the repo; the About screen reads these
// build-time copies from assets: LICENSE, and notices/<name> for each licence the APK carries. The names are the ones
// ui/about/Credits.kt gives (CreditsTest checks each exists). Not a Copy task: the Variant API needs the output as a
// DirectoryProperty.
abstract class CopyLicenseAsset : DefaultTask() {
    @get:InputFile abstract val license: RegularFileProperty
    /** Asset name under notices/ → the licence text, relative to the repository root. */
    @get:Input abstract val noticePaths: MapProperty<String, String>
    @get:InputFiles abstract val noticeFiles: ConfigurableFileCollection
    @get:Internal abstract val root: DirectoryProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        outputDir.get().asFile.deleteRecursively() // a licence no longer listed must not stay in the APK
        license.get().asFile.copyTo(outputDir.file("LICENSE").get().asFile, overwrite = true)
        noticePaths.get().forEach { (name, path) ->
            root.file(path).get().asFile.copyTo(outputDir.file("notices/$name").get().asFile, overwrite = true)
        }
    }
}

// What the APK carries, besides its own AGPL code (docs/licenses.md): chiaki-ng and the libraries it is built with,
// OpenSSL and the AndroidX and Kotlin libraries (Apache-2.0), the fonts and the icons.
val bundledNotices = mapOf(
    "chiaki-ng.txt" to "third-party/chiaki-ng/LICENSES/AGPL-3.0-only-OpenSSL.txt",
    "curl.txt" to "third-party/chiaki-ng/third-party/curl/COPYING",
    "nanopb.txt" to "third-party/chiaki-ng/third-party/nanopb/LICENSE.txt",
    "jerasure.txt" to "third-party/chiaki-ng/third-party/jerasure/License.txt",
    "gf-complete.txt" to "third-party/chiaki-ng/third-party/gf-complete/License.txt",
    "json-c.txt" to "third-party/json-c/COPYING",
    "miniupnpc.txt" to "third-party/miniupnp/LICENSE",
    // From the Opus 1.5.2 release tarball, likewise checked (the microphone's encoder).
    "opus.txt" to "third-party/notices/Opus-1.5.2-COPYING.txt",
    "apache-2.0.txt" to "third-party/notices/Apache-2.0.txt",
    "archivo.txt" to "app/third-party-notices/Archivo-OFL.txt",
    "figtree.txt" to "third-party/fonts/Figtree-OFL.txt",
    "jetbrains-mono.txt" to "third-party/fonts/JetBrainsMono-OFL.txt",
    "barlow-condensed.txt" to "app/third-party-notices/BarlowCondensed-OFL.txt",
    "eb-garamond.txt" to "app/third-party-notices/EBGaramond-OFL.txt",
    "share-tech-mono.txt" to "app/third-party-notices/ShareTechMono-OFL.txt",
    "shippori-mincho.txt" to "app/third-party-notices/ShipporiMinchoB1-OFL.txt",
    "lucide.txt" to "third-party/icons/Lucide-LICENSE.txt",
)

val copyLicenseAsset = tasks.register<CopyLicenseAsset>("copyLicenseAsset") {
    license = rootProject.layout.projectDirectory.file("LICENSE")
    noticePaths = bundledNotices
    noticeFiles.from(bundledNotices.values.map { rootProject.file(it) })
    root = rootProject.layout.projectDirectory
}

androidComponents.onVariants { variant ->
    variant.sources.assets?.addGeneratedSourceDirectory(copyLicenseAsset, CopyLicenseAsset::outputDir)
}

// ADR-0003 §5: the release workflow passes its tag (-PreleaseTag=vX.Y.Z[-dev.N]); other builds stay at versionCode 1.
// scripts/release-manifest.py checks the built APK against the same tag.
val releaseTag = providers.gradleProperty("releaseTag").orNull
val releaseVersionCode = releaseTag?.let { tag ->
    val m = Regex("""v(\d{1,3})\.(\d{1,3})\.(\d{1,3})(?:-dev\.(\d{1,5}))?""").matchEntire(tag)
        ?: error("releaseTag $tag is not vX.Y.Z or vX.Y.Z-dev.N")
    val (major, minor, patch) = m.groupValues.subList(1, 4).map(String::toInt)
    val dev = m.groupValues[4].toIntOrNull()
    require(major <= 20 && minor <= 99 && patch <= 99 && (dev == null || dev <= 9998)) { "releaseTag $tag is outside the versionCode range" }
    major * 100_000_000 + minor * 1_000_000 + patch * 10_000 + (dev ?: 9999)
}
// The release key (docs/release-process.md): only the Release workflow has it.
val releaseKeystore = providers.environmentVariable("ORBISLINKTV_KEYSTORE_FILE").orNull
// A tagged build is a release: it is signed with the release key or not built at all.
check(releaseTag == null || releaseKeystore != null) { "-PreleaseTag needs ORBISLINKTV_KEYSTORE_FILE (docs/release-process.md)" }

// Receiving a registration from a PC (orbislink-transfer/1) is experimental until it has been tested on a real TV and
// console and an independent review has no open points. The debug build type reads -PexperimentalTransfer=true, which a
// tagged build refuses outright; the release build type only -PtransferInPrerelease=true, below. The experimental NOVA
// page (which can put NOVA on the console) and the Trophy Vault's PS5 reader (docs/design.md: test builds only until tried on a PS5) are
// switched by the same two properties: one owner switch for the -dev.N experiments.
val experimentalTransfer = providers.gradleProperty("experimentalTransfer").orNull.toBoolean()
check(releaseTag == null || !experimentalTransfer) { "-PexperimentalTransfer is for local debug builds only, never a release" }
// The owner's decision: a -dev.N pre-release (the beta channel) may carry the receiver, still experimental, so it can
// be tried from an update. A stable release never does: the build refuses the flag on any other tag, or none.
val transferInPrerelease = providers.gradleProperty("transferInPrerelease").orNull.toBoolean()
check(!transferInPrerelease || releaseTag?.let { Regex("""v\d+\.\d+\.\d+-dev\.\d+""").matches(it) } == true) {
    "-PtransferInPrerelease is only for a vX.Y.Z-dev.N pre-release, never a stable one"
}

// The Store's official tools (docs/design.md "Scope"): test builds only. A debug build has them; of the release builds,
// only a -dev.N pre-release that asks with -PofficialToolsInPrerelease=true, never a stable one.
val officialToolsInPrerelease = providers.gradleProperty("officialToolsInPrerelease").orNull.toBoolean()
check(!officialToolsInPrerelease || releaseTag?.let { Regex("""v\d+\.\d+\.\d+-dev\.\d+""").matches(it) } == true) {
    "-PofficialToolsInPrerelease is only for a vX.Y.Z-dev.N pre-release, never a stable one"
}

// The release certificate the updater accepts (ADR-0003 §3): the file the Release workflow checks against.
val releaseCertSha256 = rootProject.file(".github/release-cert-sha256.txt").readLines()
    .map { it.substringBefore('#').trim().replace(":", "").lowercase() }.filter { it.isNotEmpty() }
check(releaseCertSha256.isNotEmpty() && releaseCertSha256.all { Regex("[0-9a-f]{64}").matches(it) }) { "bad .github/release-cert-sha256.txt" }
// Screenshots (docs/testing.md): local runs only, with -PscreenshotRuntime=<the jar of
// org.robolectric:nativeruntime-dist-compat:1.0.20> -PscreenshotDir=<repo>/docs/screenshots. CI sets neither, so there
// ScreenshotTest is skipped and every other test keeps Robolectric's legacy graphics.
val screenshotRuntime = providers.gradleProperty("screenshotRuntime").orNull
val screenshotDir = providers.gradleProperty("screenshotDir").orNull
// The themes' scenes drawn by this machine: -PscreenshotScenes=<libscenes.so built from remoteplay/src/main/cpp/scenes>.
val screenshotScenes = providers.gradleProperty("screenshotScenes").orNull
// CI test builds: signed with a key made for that one run and deleted with it, never the debug key (docs/testing.md).
val testKeystore = providers.environmentVariable("ORBISLINKTV_TEST_KEYSTORE_FILE").orNull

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
        versionCode = releaseVersionCode ?: 1
        versionName = releaseTag?.removePrefix("v") ?: providers.gradleProperty("VERSION_NAME").get()
        // ADR-0004: the ABIs :remoteplay builds; without this, AndroidX ships x86 libraries and the app crashes on x86 without libchiakijni.
        // ADR-0003: the only repository the updater reads. Only an official release build updates itself: it has the
        // release tag (its versionCode) and the release key (the certificate the next release is checked against).
        buildConfigField("String", "UPDATER_REPOSITORY", "\"NosferatuZodd7/OrbisLinkTV\"")
        buildConfigField("boolean", "UPDATER_ENABLED", "false")
        buildConfigField("String", "RELEASE_CERT_SHA256", "\"${releaseCertSha256.joinToString(",")}\"")
        ndk { abiFilters += providers.gradleProperty("abis").orNull?.split(',') ?: listOf("armeabi-v7a", "arm64-v8a", "x86_64") }
    }

    signingConfigs {
        if (releaseKeystore != null) create("release") {
            storeFile = file(releaseKeystore)
            storePassword = providers.environmentVariable("ORBISLINKTV_KEYSTORE_PASSWORD").get()
            keyAlias = "orbislinktv"
            keyPassword = storePassword // PKCS12: one password
        }
        if (testKeystore != null) create("ciTest") {
            storeFile = file(testKeystore)
            storePassword = providers.environmentVariable("ORBISLINKTV_TEST_KEYSTORE_PASSWORD").get()
            keyAlias = "test"
            keyPassword = storePassword
        }
    }

    buildTypes {
        // A test build is its own app ("OrbisLink TV (teste)"): it installs beside a release and never replaces one.
        debug {
            applicationIdSuffix = ".test"
            versionNameSuffix = "-test"
            // en-XA and ar-XB, for checking long and mirrored text (ScreenshotTest).
            isPseudoLocalesEnabled = true
            buildConfigField("boolean", "STORE_OFFICIAL_TOOLS", "true")
            signingConfigs.findByName("ciTest")?.let { signingConfig = it }
            buildConfigField("boolean", "TRANSFER_ENABLED", experimentalTransfer.toString())
            buildConfigField("boolean", "NOVA_ENABLED", experimentalTransfer.toString())
            buildConfigField("boolean", "PS5_TROPHIES_ENABLED", experimentalTransfer.toString())
            manifestPlaceholders["novaCleartext"] = experimentalTransfer.toString()
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // Never the debug key: without the release key this builds app-release-unsigned.apk, which installs nowhere.
            signingConfig = signingConfigs.findByName("release")
            buildConfigField("boolean", "STORE_OFFICIAL_TOOLS", officialToolsInPrerelease.toString())
            buildConfigField("boolean", "UPDATER_ENABLED", (releaseTag != null && releaseKeystore != null).toString())
            // Only a -dev.N pre-release built with -PtransferInPrerelease=true (checked above); never a stable release.
            buildConfigField("boolean", "TRANSFER_ENABLED", transferInPrerelease.toString())
            // The NOVA page rides the same switch: experimental, -dev.N only, never in a stable release.
            buildConfigField("boolean", "NOVA_ENABLED", transferInPrerelease.toString())
            buildConfigField("boolean", "PS5_TROPHIES_ENABLED", transferInPrerelease.toString())
            // NOVA Bridge v1 is ws:// with no TLS (PROTOCOL.md §1); only a build with the NOVA page allows cleartext.
            manifestPlaceholders["novaCleartext"] = transferInPrerelease.toString()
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
    testOptions.unitTests.all { test ->
        // Native graphics cannot even start without the runtime jar, so the test is not run at all unless asked for.
        if (screenshotDir == null) test.exclude("**/ScreenshotTest*") else test.systemProperty("orbislinktv.screenshots", screenshotDir)
        if (screenshotScenes != null) test.systemProperty("orbislinktv.scenes", screenshotScenes)
    }
}

dependencies {
    implementation(project(":remoteplay"))
    implementation(project(":updater"))
    implementation(project(":nova"))
    implementation(project(":trophies"))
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
        // NATIVE, which only the opt-in ScreenshotTest uses (it gets the jar from -PscreenshotRuntime, below).
        exclude(group = "org.robolectric", module = "nativeruntime-dist-compat")
    }
    if (screenshotRuntime != null) testImplementation(files(screenshotRuntime))
}
