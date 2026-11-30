plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val apiBaseUrl = (project.findProperty("VEDANT_API_BASE_URL") as String?)?.trimEnd('/')
    ?: "https://vedant-investment-xi.vercel.app"

// Release signing comes from environment variables (the GitHub release workflow sets them
// from the repository's secrets), so the keystore and its passwords never go into git.
val releaseKeystore = System.getenv("VEDANT_KEYSTORE_PATH")?.let { file(it) }?.takeIf { it.exists() }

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
        if (releaseKeystore != null) {
            create("release") {
                storeFile = releaseKeystore
                storePassword = System.getenv("VEDANT_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("VEDANT_KEY_ALIAS")
                keyPassword = System.getenv("VEDANT_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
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
