plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val apiBaseUrl = (project.findProperty("VEDANT_API_BASE_URL") as String?)?.trimEnd('/')
    ?: "https://vedant-investment-xi.vercel.app"

// Release builds are signed with the key kept in this repository (signing/vedant-release.jks),
// so every new APK installs over the old one. The repository is public, so this key is not
// secret. To use a private key instead, set VEDANT_KEYSTORE_PATH and the passwords below as
// environment variables (the release workflow does this from repository secrets, if added).
val customKeystore = System.getenv("VEDANT_KEYSTORE_PATH")?.let { file(it) }?.takeIf { it.exists() }
val releaseKeystore = customKeystore ?: rootProject.file("signing/vedant-release.jks")

android {
    namespace = "com.vedantinvest.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.vedantinvest.app"
        minSdk = 26
        targetSdk = 35
        // Each release build gets a higher number (the workflow passes its run number) so a
        // newer APK installs over an older one
        versionCode = System.getenv("VEDANT_VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = System.getenv("VEDANT_VERSION_NAME") ?: "1.0.0"
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
    }

    signingConfigs {
        create("release") {
            storeFile = releaseKeystore
            storePassword = if (customKeystore != null) System.getenv("VEDANT_KEYSTORE_PASSWORD") else "vedantapp"
            keyAlias = if (customKeystore != null) System.getenv("VEDANT_KEY_ALIAS") else "vedant"
            keyPassword = if (customKeystore != null) System.getenv("VEDANT_KEY_PASSWORD") else "vedantapp"
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.storage)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.okhttp)
    debugImplementation(libs.androidx.compose.ui.tooling)
    testImplementation(libs.junit)
}
