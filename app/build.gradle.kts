import com.android.build.api.variant.BuildConfigField
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// The database's schema is written out at each version, so an upgrade can be checked against the one before it.
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}

android {
    namespace = "com.ikko.aura"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.ikko.aura"
        minSdk = 31
        // ONNX Runtime ships a ~30MB native library per ABI, and it carries four: filtering to
        // the one this app is for takes the APK from 138MB to about 42MB. The Mind One Pro is
        // arm64 (MediaTek MT6789), as is every device this is built for. Add "armeabi-v7a" or
        // "x86_64" here if it ever has to run on a 32-bit phone or an emulator.
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild {
            cmake { arguments += "-DANDROID_STL=c++_shared" }
        }
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
        // False and empty everywhere but in the QA variant (see androidComponents below), where Réglages shows the text.
        // A constant `false` lets the compiler drop the whole branch that reads them: the other builds do not contain it.
        buildConfigField("boolean", "IS_QA", "false")
        // The app's Last.fm key and secret (last.fm/api/account/create), kept out of git in local.properties:
        //   lastfm.apiKey=...   lastfm.secret=...
        // With them the connection is just the page on Last.fm; without, the settings ask for them once.
        val localProps = Properties().apply {
            rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
        }
        buildConfigField("String", "LASTFM_KEY", "\"${localProps.getProperty("lastfm.apiKey", "").trim()}\"")
        buildConfigField("String", "LASTFM_SECRET", "\"${localProps.getProperty("lastfm.secret", "").trim()}\"")
        buildConfigField("String", "FREQBLOG_KEY", "\"${localProps.getProperty("freqblog.apiKey", "").trim()}\"")
        buildConfigField("String", "QA_INFO", "\"\"")

        vectorDrawables { useSupportLibrary = true }
    }

    buildTypes {
        release {
            applicationIdSuffix = ".debug"
            // Signed with the debug key so a release build can simply be installed on the device
            // for testing — performance can only be judged here (the debug build's Compose
            // instrumentation makes it 5-6x slower and no build flag closes that gap).
            // Replace with a real keystore before distributing anything.
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            applicationIdSuffix = ".debug"
            isMinifyEnabled = false
        }
        // QA: exactly the release build (R8, shrunk, not debuggable, same code), under its own application id so it installs
        // beside the daily app and shares nothing with it: the id decides the app's private storage (queue, history,
        // favourites, downloads, settings and databases), and nothing here writes outside it. Built with
        // `./gradlew :app:assembleQa`; its name on the launcher is "Aura QA" (src/qa/res).
        create("qa") {
            initWith(getByName("release"))
            applicationIdSuffix = ".qa"
            versionNameSuffix = "-qa"
            matchingFallbacks += "release"
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    // Debug Compose builds carry instrumentation that release does not; source information is
    // the part we can drop without losing debuggability, and it is pure overhead on device.
    composeCompiler {
        includeSourceInformation = false
        // Read-only collections and Uri treated as stable: see the file for why.
        stabilityConfigurationFiles.add(project.layout.projectDirectory.file("compose-stability.conf"))
        // What the compiler made skippable and stable, for checking a change: `./gradlew assembleRelease -PcomposeReports`, then
        // app/build/compose_compiler. Off by default (it slows the build).
        if (project.hasProperty("composeReports")) {
            reportsDestination.set(layout.buildDirectory.dir("compose_compiler"))
            metricsDestination.set(layout.buildDirectory.dir("compose_compiler"))
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
    // The Automix analyser's DSP front end — mel spectrogram, STFT, tempo and structure — is
    // C++, as it is in BitChord. The Kotlin side degrades to "no evidence" (a plain crossfade)
    // if the library is missing, so a build without the NDK still runs; it just never
    // beat-matches.
    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }
    ndkVersion = "27.0.12077973"

    androidResources {
        // The two Automix models are already int8-quantised and compress by almost nothing;
        // deflating them only costs time inflating them again at first inference.
        noCompress += listOf("onnx")
        // Ships only the two languages the app is actually written in, instead of every locale
        // AndroidX and Material carry. `resourceConfigurations` said the same thing and is on its
        // way out.
        localeFilters += listOf("fr", "en")
    }
    packaging {
        resources.excludes += setOf(
            "/META-INF/{AL2.0,LGPL2.1}",
            "/META-INF/DEPENDENCIES",
            "/META-INF/LICENSE*",
            "/META-INF/NOTICE*"
        )
    }
}

// The QA variant says what it is on Réglages: "Version de test • QA • <short HEAD>", with a "+" after the hash when tracked
// files differ from that commit (a build made from uncommitted changes must not pass for the commit). Read through
// providers.exec so Gradle runs git again on each build and a new commit is never served from the configuration cache.
androidComponents {
    onVariants(selector().withBuildType("qa")) { variant ->
        fun git(vararg args: String) = providers.exec {
            commandLine("git", *args)
            isIgnoreExitValue = true
        }.standardOutput.asText.map { it.trim() }
        val info = git("rev-parse", "--short", "HEAD").zip(git("status", "--porcelain", "--untracked-files=no")) { head, changes ->
            val hash = head.ifEmpty { "inconnu" }
            "Version de test \u2022 QA \u2022 $hash${if (changes.isNotEmpty()) "+" else ""}"
        }
        variant.buildConfigFields?.put("IS_QA", BuildConfigField("boolean", "true", "this is the QA build"))
        variant.buildConfigFields?.put("QA_INFO", info.map { BuildConfigField("String", "\"$it\"", "what the QA build is") })
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.palette)
    implementation(libs.androidx.datastore.preferences)
    // Background work the system runs when its constraints hold (a network, an unmetered one, a battery not low):
    // pending scrobbles and the library's Last.fm enrichment, instead of the app polling for those conditions.
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.profileinstaller)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
    compileOnly(libs.errorprone.annotations)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.session)
    implementation(libs.media3.common)
    implementation(libs.media3.datasource)
    implementation(libs.media3.extractor)
    implementation(libs.media3.inspector)
    // FFmpeg audio decoders for what the phone's own codecs do not play (AC3, DTS, ALAC, WMA, APE…), used as a fallback.
    implementation(libs.nextlib.media3ext)
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.26.5")

    implementation(libs.kotlinx.coroutines.android)

    // The full android artifact, not onnxruntime-mobile: mobile only loads .ort models and the
    // two Automix models are plain .onnx. Same choice BitChord makes, for the same reason.
    implementation(libs.onnxruntime.android)
    // One file's worth: the Automix analysis store, whose on-disk records are
    // @Serializable DTOs in BitChord and stay that way here.
    implementation(libs.kotlinx.serialization.json)


    // JVM unit tests only: nothing here ships in the app. The first tests of the project, for the
    // pure logic that decides what gets played (see source/ and playback/).
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation("org.json:json:20240303")
    // A real SQLite (with FTS4 and unicode61, as on Android) for the database tests: the migration, the search
    // index's triggers and its queries are run against the engine, not mocked.
    testImplementation("org.xerial:sqlite-jdbc:3.46.1.3")
}
