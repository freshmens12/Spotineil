import java.util.Properties

plugins {
    alias(libs.plugins.spotineil.android.application)
    alias(libs.plugins.spotineil.hilt)
    alias(libs.plugins.kotlin.serialization)
}

// Secrets come from local.properties (dev) or environment variables (CI). Never commit them.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun secret(name: String): String? =
    (localProps.getProperty(name) ?: System.getenv(name))?.takeIf { it.isNotBlank() }

android {
    namespace = "com.spotineil.app"

    defaultConfig {
        applicationId = "com.spotineil.app"
        // Releases bump these; -PappVersionName / -PappVersionCode override them (used to test updates).
        versionCode = (findProperty("appVersionCode") as String?)?.toInt() ?: 37
        versionName = (findProperty("appVersionName") as String?) ?: "1.29.0"

        buildConfigField("String", "SPOTIFY_CLIENT_ID", "\"${secret("SPOTIFY_CLIENT_ID") ?: ""}\"")
        buildConfigField("String", "SPOTIFY_REDIRECT_URI", "\"spotineil://callback\"")
        // Where the app looks for new versions: the latest GitHub release of this repository.
        buildConfigField("String", "UPDATE_URL", "\"https://api.github.com/repos/freshmens12/Spotineil/releases/latest\"")
        // Optional free key from https://devportal.jamendo.com — Jamendo is hidden without it.
        buildConfigField("String", "JAMENDO_CLIENT_ID", "\"${secret("JAMENDO_CLIENT_ID") ?: ""}\"")
        buildConfigField("String", "LASTFM_API_KEY", "\"${secret("LASTFM_API_KEY") ?: ""}\"")
        // The panel (the web app with the listeners, users and messages). The key is the same value
        // the panel has in SPOTINEIL_API_KEY; without it the app just skips the panel.
        buildConfigField("String", "PANEL_URL", "\"https://spotineil.vercel.app\"")
        buildConfigField("String", "PANEL_API_KEY", "\"${secret("SPOTINEIL_API_KEY") ?: ""}\"")
        // Listen Party real-time socket, straight to the Render party service (Vercel's rewrite
        // proxy carries no WebSocket upgrades). Blank would leave the app on REST polling only.
        buildConfigField("String", "PARTY_WS_URL", "\"wss://spotineil-party.onrender.com\"")
        // The panel's Google web client id. A client id is public, not a secret. The app uses it so
        // Google's account picker can open inside the app instead of a browser.
        buildConfigField(
            "String",
            "GOOGLE_WEB_CLIENT_ID",
            "\"${secret("GOOGLE_WEB_CLIENT_ID") ?: "967617538763-ea9d41676rc4novj7fv94vpmb61lptkh.apps.googleusercontent.com"}\"",
        )
        // Phones and emulators the app (and the karaoke voice model runtime) is built for. Old 32-bit
        // Intel phones are left out: almost none exist, and each kind adds ~8 MB of AI runtime.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
        // AppAuth's RedirectUriReceiverActivity listens on this scheme.
        manifestPlaceholders["appAuthRedirectScheme"] = "spotineil"
    }

    androidResources {
        // The locale list is the checked-in res/xml/locales_config.xml (referenced from the manifest),
        // so AGP must not generate a second one.
        generateLocaleConfig = false
    }

    signingConfigs {
        create("release") {
            val storePath = secret("SPOTINEIL_KEYSTORE_PATH")
            if (storePath != null) {
                storeFile = file(storePath)
                storePassword = secret("SPOTINEIL_KEYSTORE_PASSWORD")
                keyAlias = secret("SPOTINEIL_KEY_ALIAS")
                keyPassword = secret("SPOTINEIL_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (secret("SPOTINEIL_KEYSTORE_PATH") != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    // The karaoke AI runtime (ONNX Runtime) is large; storing its native libraries compressed keeps
    // the download smaller (they are unpacked once when the app is installed).
    packaging { jniLibs { useLegacyPackaging = true } }

    buildFeatures { buildConfig = true }
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":core:network"))
    implementation(project(":core:data"))
    implementation(project(":core:player"))
    implementation(project(":core:ui"))
    implementation(project(":core:designsystem"))
    implementation(project(":feature:home"))
    implementation(project(":feature:search"))
    implementation(project(":feature:library"))
    implementation(project(":feature:player"))
    implementation(project(":feature:artist"))
    implementation(project(":feature:album"))
    implementation(project(":feature:playlist"))
    implementation(project(":feature:profile"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:discover"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)
    // Applies the baseline profile in app/src/main/baseline-prof.txt when the app is installed.
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.lifecycle.runtime.compose)
    // ProcessLifecycleOwner: Listen Party leaves when the app goes to the background.
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    // Only for Glance's widget sessions; same version Glance already brings in, declared so
    // SpotineilApplication can supply the on-demand WorkManager configuration.
    implementation(libs.androidx.work.runtime)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.coil.compose)
    implementation(libs.appauth)

    testImplementation(libs.junit4)

    // Device smoke tests (run on an emulator in CI before each release).
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
