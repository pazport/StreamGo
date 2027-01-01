import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    namespace = "app.flixgoplxy"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.flixgoplxy"
        minSdk = 22
        targetSdk = 35
        // CI passes -PappVersionName=1.0.7 -PappVersionCode=1000007 for each release.
        versionName = (findProperty("appVersionName") as String?) ?: "1.0.1"
        versionCode = (findProperty("appVersionCode") as String?)?.toInt() ?: 1_000_001

        // Where the app looks for updates: a small version.json published with each release.
        val updateRepo = (findProperty("updateRepo") as String?) ?: "pazport/StreamGo"
        buildConfigField("String", "UPDATE_URL",
            "\"https://github.com/$updateRepo/releases/latest/download/version.json\"")

        // Which store the build is for: "" for the GitHub release (updates itself, installs
        // player apps), "amazon" for the Amazon Appstore (both left to the store).
        buildConfigField("String", "STORE", "\"\"")

        // Plex, Jellyfin and Emby: asks which to open when it starts, each keeps its sign-in, and
        // Switch servers is in the account menu. (Set to false for a Plex-only build.)
        buildConfigField("Boolean", "MULTI_SERVER", "true")

        // Android TVs, boxes and phones are ARM. Leaving out x86 keeps the FFmpeg and mpv
        // libraries from doubling the APK.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    // "direct": the APK on GitHub and pazport.github.io/StreamGo. "amazon": the Amazon Appstore
    // build (no self-updater, no installing other apps, no install permission).
    flavorDimensions += "store"
    productFlavors {
        create("direct") {
            dimension = "store"
            isDefault = true
        }
        create("amazon") {
            dimension = "store"
            buildConfigField("String", "STORE", "\"amazon\"")
        }
        // "beta": StreamGo Beta, a test build for trying changes before they reach everyone.
        // Installs alongside the normal app, and updates itself from its own version file.
        create("beta") {
            dimension = "store"
            applicationIdSuffix = ".beta"
            versionNameSuffix = "-beta"
            buildConfigField("Boolean", "MULTI_SERVER", "true")
            val updateRepo = (findProperty("updateRepo") as String?) ?: "pazport/StreamGo"
            buildConfigField("String", "UPDATE_URL",
                "\"https://github.com/$updateRepo/releases/latest/download/version-beta.json\"")
        }
    }

    packaging {
        jniLibs {
            // FFmpeg and mpv both bring the C++ runtime.
            pickFirsts += "**/libc++_shared.so"
            // Store the native libraries compressed: a much smaller download.
            useLegacyPackaging = true
        }
    }

    // Release signing. Every release must use the same key, or Android refuses to install
    // updates. Uses the SIGNING_* environment variables if set (GitHub secrets), otherwise
    // app/signing/release.properties.
    val signingProps = Properties().apply {
        val f = file("signing/release.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    fun signingValue(env: String, prop: String): String? =
        System.getenv(env)?.takeIf { it.isNotBlank() } ?: signingProps.getProperty(prop)

    signingConfigs {
        create("release") {
            val store = signingValue("SIGNING_STORE_FILE", "storeFile")
            if (store != null) {
                storeFile = file(store)
                storePassword = signingValue("SIGNING_STORE_PASSWORD", "storePassword")
                keyAlias = signingValue("SIGNING_KEY_ALIAS", "keyAlias")
                keyPassword = signingValue("SIGNING_KEY_PASSWORD", "keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // Optimised: Compose runs far smoother on slower TV sticks with R8 on.
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            val release = signingConfigs.getByName("release")
            signingConfig = if (release.storeFile != null) release else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2/")
            // UI previews are saved here when set: ./gradlew testDebugUnitTest -PpreviewDir=/some/dir
            (project.findProperty("previewDir") as String?)?.let { dir ->
                it.systemProperty("preview.dir", dir)
                (project.findProperty("whatsNewJson") as String?)?.let { f -> it.systemProperty("whatsnew.json", f) }
                it.systemProperty("robolectric.pixelCopyRenderMode", "hardware")
            }
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.04.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.navigation:navigation-compose:2.8.9")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-process:2.8.7")
    implementation("androidx.datastore:datastore-preferences:1.1.4")
    implementation("androidx.work:work-runtime-ktx:2.10.0")

    val media3 = "1.8.0"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-datasource-okhttp:$media3")
    implementation("androidx.media3:media3-database:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    // FFmpeg audio decoders for formats the device can't decode (Jellyfin's build, matches Media3).
    implementation("org.jellyfin.media3:media3-ffmpeg-decoder:1.8.0+1")
    // mpv, the second player for files the main one can't decode.
    implementation("dev.jdtech.mpv:libmpv:1.0.0")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    implementation("io.coil-kt:coil-compose:2.7.0")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.1")
}
