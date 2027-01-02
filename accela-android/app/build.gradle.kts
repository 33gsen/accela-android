import accela.build.BundleAndroidVersions
import accela.build.BundleProtectedGames
import accela.build.BundleReleaseNotes
import accela.build.StageEngineAssets
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

/**
 * Target SDK. 28 by default — chosen for the AYN Thor MVP and documented in README-BUILD.md:
 *  - allows executing the embedded engine (proot / .NET 9) from the app's data directory
 *    (W^X blocks exec of app-data files for targetSdk >= 29);
 *  - keeps legacy external storage with READ/WRITE_EXTERNAL_STORAGE, so the app (and the
 *    proot child process) can read/write /sdcard/Games/Pc directly;
 *  - Termux and GameNative (both installed on the Thor) use the same targetSdk 28 model.
 * Override without editing this file: `./gradlew assembleDebug -Paccela.targetSdk=37`.
 */
val accelaTargetSdk: Int = providers.gradleProperty("accela.targetSdk").orNull?.toIntOrNull() ?: 28

/**
 * Safe mode: disables the risky second-screen / root paths for controlled Thor tests.
 *  - `./gradlew assembleSafe` builds a debug-signed APK with BuildConfig.SAFE_MODE = true
 *    (app/src/safe/AndroidManifest.xml adds meta-data accela.safe_mode=true).
 *  - `-Paccela.safeMode=true` sets SAFE_MODE = true for any variant (debug/release).
 * Contract for app code: when BuildConfig.SAFE_MODE is true, do NOT auto-open the Palco
 * (Presentation) and do NOT auto-run RootProbe; the stage and root diagnostics are only reachable
 * by explicit user action, and the app must launch straight into MainActivity. The Palco is
 * Presentation-only (no StageActivity/fallback). See README-BUILD.md §"Build seguro" and
 * artifacts/build/INCIDENT-build2-thor.md.
 */
val accelaSafeMode: Boolean = providers.gradleProperty("accela.safeMode").orNull?.toBooleanStrictOrNull() ?: false

/**
 * Optional embedded engine payload (engine-port, see ../engine/dist and engine/INTEGRATION.md).
 *
 * Default OFF so normal UI/QA builds stay lean (~31 MB). When enabled, the payload and its
 * manifest are staged into the APK under `assets/engine/`:
 *   assets/engine/engine-payload.tar.gz
 *   assets/engine/engine-manifest.json
 *
 * Enable with:
 *   ./gradlew assembleDebug -Paccela.withEngine=true            # or ./scripts/build-with-engine.sh
 *   ./gradlew assembleDebug -Paccela.withEngine=true -Paccela.engineDist=../engine/dist
 *   ./gradlew assembleDebug -Paccela.enginePayload=/path/engine-payload.tar.gz
 *
 * Runtime extraction is the app's job (tar -xzf asset to filesDir/engine, see engine/INTEGRATION.md);
 * this task only stages the immutable payload into the APK.
 */
val accelaWithEngine: Boolean = providers.gradleProperty("accela.withEngine").orNull?.toBooleanStrictOrNull() ?: false
val accelaEngineDist: String = providers.gradleProperty("accela.engineDist").orNull ?: "../engine/dist"
val accelaEnginePayloadOverride: String? = providers.gradleProperty("accela.enginePayload").orNull

/**
 * Release signing — the real keystore is never committed. CI decodes the repository secret to a
 * temporary file and exposes these four environment variables to the release build:
 *   ACCELA_KEYSTORE_PATH, ACCELA_KEYSTORE_PASSWORD, ACCELA_KEY_ALIAS, ACCELA_KEY_PASSWORD
 * Local test builds without them keep using the debug key (as before). Pass
 * `-Paccela.requireReleaseSigning=true` (the release workflow does) to make a missing keystore a
 * hard error instead of falling back.
 */
val accelaReleaseKeystorePath: String? = System.getenv("ACCELA_KEYSTORE_PATH")?.takeIf { it.isNotBlank() }
val accelaReleaseKeystorePassword: String? = System.getenv("ACCELA_KEYSTORE_PASSWORD")?.takeIf { it.isNotBlank() }
val accelaReleaseKeyAlias: String? = System.getenv("ACCELA_KEY_ALIAS")?.takeIf { it.isNotBlank() }
val accelaReleaseKeyPassword: String? = System.getenv("ACCELA_KEY_PASSWORD")?.takeIf { it.isNotBlank() }
val accelaReleaseSigningVars = listOf(
    accelaReleaseKeystorePath, accelaReleaseKeystorePassword, accelaReleaseKeyAlias, accelaReleaseKeyPassword,
)
if (accelaReleaseSigningVars.any { it != null } && accelaReleaseSigningVars.any { it == null }) {
    throw org.gradle.api.GradleException(
        "Release signing is partially configured. Set all four: ACCELA_KEYSTORE_PATH, " +
            "ACCELA_KEYSTORE_PASSWORD, ACCELA_KEY_ALIAS, ACCELA_KEY_PASSWORD.",
    )
}
val accelaReleaseSigningReady: Boolean = accelaReleaseSigningVars.all { it != null }
if (accelaReleaseSigningReady && !file(accelaReleaseKeystorePath!!).isFile) {
    throw org.gradle.api.GradleException("ACCELA_KEYSTORE_PATH is not a file: $accelaReleaseKeystorePath")
}
val accelaRequireReleaseSigning: Boolean =
    providers.gradleProperty("accela.requireReleaseSigning").orNull?.toBooleanStrictOrNull() ?: false
if (accelaRequireReleaseSigning && !accelaReleaseSigningReady) {
    throw org.gradle.api.GradleException(
        "This build requires the release keystore. Set ACCELA_KEYSTORE_PATH, ACCELA_KEYSTORE_PASSWORD, " +
            "ACCELA_KEY_ALIAS and ACCELA_KEY_PASSWORD.",
    )
}

val stageEngineAssets = tasks.register<StageEngineAssets>("stageEngineAssets") {
    group = "build"
    description = "Stages the optional ACCELA engine payload (engine/dist) into assets/engine/ when -Paccela.withEngine=true."
    distFiles.from(rootProject.file(accelaEngineDist))
    accelaEnginePayloadOverride?.let { payloadOverride.set(file(it)) }
    outputDir.set(layout.buildDirectory.dir("generated/accelaEngineAssets"))
}

android {
    namespace = "com.tachibanalabs.accela"

    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    signingConfigs {
        if (accelaReleaseSigningReady) {
            create("release") {
                storeFile = file(accelaReleaseKeystorePath!!)
                storePassword = accelaReleaseKeystorePassword
                keyAlias = accelaReleaseKeyAlias
                keyPassword = accelaReleaseKeyPassword
            }
        }
    }

    defaultConfig {
        applicationId = "com.tachibanalabs.accela"
        minSdk = 26
        targetSdk = accelaTargetSdk
        versionCode = 24
        versionName = "1.9.2"
        vectorDrawables.useSupportLibrary = true
        buildConfigField("int", "TARGET_SDK", "$accelaTargetSdk")
        buildConfigField("boolean", "SAFE_MODE", "$accelaSafeMode")

        // The AYN Thor is arm64-v8a only; keep the APK lean and the engine payload single-ABI.
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    buildTypes {
        debug {
            // Keep the same applicationId as release so engine-port/UI tooling and
            // `adb shell run-as com.tachibanalabs.accela` always hit the same package.
            isMinifyEnabled = false
            isDebuggable = true
        }
        // Safe validation variant: same package/signing as debug, but BuildConfig.SAFE_MODE=true
        // (no auto-open Palco, no auto RootProbe, 2nd screen opt-in/OFF). Use `./gradlew assembleSafe`.
        create("safe") {
            initWith(getByName("debug"))
            buildConfigField("boolean", "SAFE_MODE", "true")
            matchingFallbacks += listOf("debug")
        }
        release {
            // Signed with the release key when the ACCELA_* signing environment is present.
            // Without it, a local `assembleRelease` still produces an installable debug-signed APK
            // for testing; the tag workflow passes -Paccela.requireReleaseSigning=true and verifies
            // the certificate before publishing.
            signingConfig = if (accelaReleaseSigningReady) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
            // What makes Compose fast: R8 inlines and removes what nobody calls. Names stay as they are
            // (proguard-rules.pro), so a crash report can be read without a map.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            // android.util.Log and other stubs return defaults instead of throwing "not mocked"
            // in plain JVM tests (DataStore/OkHttp/serialization tests run without Robolectric).
            isReturnDefaultValues = true
        }
    }

    androidResources {
        // Engine payload is already compressed (tar.gz); deflating it again only slows first-run
        // extraction and bloats build time. Also keeps .tar assets raw if ever staged.
        noCompress += listOf("gz", "tar", "tgz")
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/DEPENDENCIES"
            excludes += "/META-INF/INDEX.LIST"
        }
    }
}

/**
 * "What's new" of the version being built, from the same files the release workflow publishes. Not
 * optional: no variant builds until ../release/notes has <versionName>.en.md and .pt-BR.md.
 */
val bundleReleaseNotes = tasks.register<BundleReleaseNotes>("bundleReleaseNotes") {
    group = "build"
    description = "Puts the release notes of the current versionName into assets/release-notes/. Fails when they are missing."
    versionName.set(providers.provider { android.defaultConfig.versionName })
    notesDir.set(rootProject.file("../release/notes"))
    outputDir.set(layout.buildDirectory.dir("generated/accelaReleaseNotes"))
}

/** Games with an Android version: what the app knows before it reads a newer list. */
val bundleAndroidVersions = tasks.register<BundleAndroidVersions>("bundleAndroidVersions") {
    group = "build"
    description = "Puts the lists of recomps/ into assets/. Fails when one is missing."
    list.set(rootProject.file("../recomps/recomps.json"))
    others.set(rootProject.file("../recomps/others.json"))
    outputDir.set(layout.buildDirectory.dir("generated/accelaAndroidVersions"))
}

/** Games with Denuvo or an anti-cheat: what the app warns about without asking anyone. */
val bundleProtectedGames = tasks.register<BundleProtectedGames>("bundleProtectedGames") {
    group = "build"
    description = "Puts protection/games.json into assets/. Fails when it is missing."
    list.set(rootProject.file("../protection/games.json"))
    outputDir.set(layout.buildDirectory.dir("generated/accelaProtectedGames"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(bundleProtectedGames, BundleProtectedGames::outputDir)
        variant.sources.assets?.addGeneratedSourceDirectory(bundleAndroidVersions, BundleAndroidVersions::outputDir)
        variant.sources.assets?.addGeneratedSourceDirectory(bundleReleaseNotes, BundleReleaseNotes::outputDir)
        if (accelaWithEngine || accelaEnginePayloadOverride != null) {
            variant.sources.assets?.addGeneratedSourceDirectory(stageEngineAssets, StageEngineAssets::outputDir)
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

dependencies {
    // AndroidX core / lifecycle / activity
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.navigation.compose)

    // Compose + Material 3 Expressive (versions from the BOM)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.material3)
    implementation(libs.compose.window.size)
    implementation(libs.compose.material.icons.extended)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    // Images (Coil 3: Compose, GIF decoder, OkHttp network fetcher)
    implementation(libs.coil.compose)
    implementation(libs.coil.gif)
    implementation(libs.coil.network.okhttp)

    // Haze (Apache-2.0): frosted translucent blur behind the floating dock. Real blur on API 31+,
    // translucent scrim fallback on Android 8–11 (handled by Haze + our reduce-blur setting).
    implementation(libs.haze)
    implementation(libs.haze.blur)
    implementation(libs.haze.blur.material3)

    // Media3 ExoPlayer: reliable in-app HLS trailers (TextureView render, works inside Presentation)
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.5.1")

    // Hubcap API / JSON / coroutines
    implementation(libs.okhttp)
    // TLS that can hide the site's name (ECH) on Androids before 17: network/HiddenRoute.kt.
    implementation(libs.conscrypt.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.core)

    // JVM unit tests (data layer: Hubcap API, DataStore, library, JSON)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
