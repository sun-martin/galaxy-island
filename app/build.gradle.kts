import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing key comes from the environment (GitHub Secrets in CI) or from a local
// keystore.properties file that is never committed. Without either, release builds fall back to
// the debug key so the project still builds in Android Studio.
val localProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
fun secret(env: String, prop: String): String? =
    System.getenv(env)?.takeIf { it.isNotBlank() } ?: localProps.getProperty(prop)?.takeIf { it.isNotBlank() }
val storePath = secret("SIGNING_STORE_FILE", "storeFile")
val hasReleaseKey = storePath?.let { file(it).exists() } == true

val buildNumber = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1

android {
    namespace = "com.galaxyisland"
    compileSdk = 35

    defaultConfig {
        // Release APKs are signed with the new private key plus a key-rotation proof signed by the
        // old (leaked) key, so they install as updates over existing copies, and Android refuses any
        // later "update" signed only with the old key.
        applicationId = "com.galaxyisland"
        minSdk = 30
        targetSdk = 35
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = file(storePath!!)
                storePassword = secret("SIGNING_STORE_PASSWORD", "storePassword")
                keyAlias = secret("SIGNING_KEY_ALIAS", "keyAlias")
                keyPassword = secret("SIGNING_KEY_PASSWORD", "keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (hasReleaseKey) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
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
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.04.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.savedstate:savedstate-ktx:1.2.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
    // Mini map in the navigation island (OpenStreetMap tiles, no API key).
    implementation("org.osmdroid:osmdroid-android:6.1.20")
    // On-device AI: Gemini Nano through ML Kit (runs in AICore on the phone, no cloud) and
    // ML Kit Smart Reply as the fallback for reply suggestions.
    implementation("com.google.mlkit:genai-prompt:1.0.0")
    implementation("com.google.mlkit:smart-reply:17.0.4")
    // Reads text from photos on the phone. Uses the model shared through Google Play services, so the app stays small.
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")
    // "Remind me when I leave work": geofences, evaluated by the phone.
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.1")
}
