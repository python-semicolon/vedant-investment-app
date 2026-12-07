import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

val apiBaseUrl = (project.findProperty("VEDANT_API_BASE_URL") as String?)?.trimEnd('/')
    ?: "https://vedant-investment.vercel.app"

// The release signing key is private and never kept in this repository. It comes from:
//   - environment variables (the release workflow sets them from repository secrets):
//     VEDANT_KEYSTORE_PATH, VEDANT_KEYSTORE_PASSWORD, VEDANT_KEY_ALIAS, VEDANT_KEY_PASSWORD
//   - or, on a developer's PC, a keystore.properties file outside the repository
//     (storeFile, storePassword, keyAlias, keyPassword), by default
//     ~/.vedant-signing/keystore.properties, or the path in VEDANT_SIGNING_PROPERTIES.
// Without either, release builds are left unsigned; debug builds are unaffected.
data class ReleaseKey(val file: File, val storePassword: String, val alias: String, val keyPassword: String)

val releaseKey: ReleaseKey? = run {
    val envFile = System.getenv("VEDANT_KEYSTORE_PATH")?.let { file(it) }?.takeIf { it.exists() }
    if (envFile != null) {
        return@run ReleaseKey(
            envFile,
            System.getenv("VEDANT_KEYSTORE_PASSWORD").orEmpty(),
            System.getenv("VEDANT_KEY_ALIAS").orEmpty(),
            System.getenv("VEDANT_KEY_PASSWORD").orEmpty(),
        )
    }
    val propsFile = (System.getenv("VEDANT_SIGNING_PROPERTIES") ?: "${System.getProperty("user.home")}/.vedant-signing/keystore.properties")
        .let { File(it) }.takeIf { it.exists() } ?: return@run null
    val props = Properties()
    propsFile.inputStream().use { props.load(it) }
    val keystore = props.getProperty("storeFile")?.let { File(it) }?.takeIf { it.exists() } ?: return@run null
    ReleaseKey(keystore, props.getProperty("storePassword").orEmpty(), props.getProperty("keyAlias").orEmpty(), props.getProperty("keyPassword").orEmpty())
}

android {
    namespace = "com.vedantinvest.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.vedantinvest.app"
        // Android 9+: release APKs carry a key rotation proof (signing/rotation.lineage), which
        // Android 9 and newer use to accept them as updates over APKs signed with the old key
        minSdk = 28
        targetSdk = 35
        // Each release build gets a higher number (the workflow passes its run number) so a
        // newer APK installs over an older one
        versionCode = System.getenv("VEDANT_VERSION_CODE")?.toIntOrNull() ?: 1
        versionName = System.getenv("VEDANT_VERSION_NAME") ?: "1.0.0"
        buildConfigField("String", "API_BASE_URL", "\"$apiBaseUrl\"")
    }

    signingConfigs {
        releaseKey?.let { key ->
            create("release") {
                storeFile = key.file
                storePassword = key.storePassword
                keyAlias = key.alias
                keyPassword = key.keyPassword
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
