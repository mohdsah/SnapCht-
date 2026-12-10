import java.io.FileInputStream
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.serialization")
}

// Kunci tandatangan dibaca dari release.properties (dijana oleh GitHub Actions daripada rahsia; TIDAK disimpan dalam repo).
val keystorePropsFile = rootProject.file("release.properties")
val keystoreProps = Properties()
val hasSigning = keystorePropsFile.exists().also { if (it) FileInputStream(keystorePropsFile).use { f -> keystoreProps.load(f) } }
    .let { listOf("storeFile", "storePassword", "keyAlias", "keyPassword").all { k -> keystoreProps.getProperty(k) != null } }

android {
    namespace = "com.snapcht.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.snapcht.app"
        minSdk = 26
        targetSdk = 34
        versionCode = (project.findProperty("vc") as String?)?.toInt() ?: 8
        versionName = (project.findProperty("vn") as String?) ?: "3.5" // CI menetapkan vc/vn

        // ===== TETAPAN (bukan rahsia; anon key selamat kerana RLS aktif) =====
        // Kurangkan saiz APK (Agora ada pustaka native besar): hanya telefon sebenar ARM
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }

        buildConfigField("String", "SB_URL", "\"https://nsoxxhygaklqofrghzwr.supabase.co\"")
        buildConfigField("String", "SB_ANON_KEY", "\"eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6Im5zb3h4aHlnYWtscW9mcmdoendyIiwicm9sZSI6ImFub24iLCJpYXQiOjE3OTM2Njc2NDMsImV4cCI6MjEwOTI0MzY0M30.Prs0kZ8tZdf04iUmKUlbiwkpdFTdfUTxyEnivqD8EaM\"")
        buildConfigField("String", "CLOUD_NAME", "\"dqzcejjon\"")
        buildConfigField("String", "CLOUD_PRESET", "\"snapcht_video\"")
        buildConfigField("String", "RESET_URL", "\"https://snapcht.geminifmr.workers.dev/forgot.html\"")
        buildConfigField("String", "WEB_URL", "\"https://snapcht.geminifmr.workers.dev\"")
    }
    signingConfigs {
        if (hasSigning) create("release") {
            storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
            storePassword = keystoreProps.getProperty("storePassword")
            keyAlias = keystoreProps.getProperty("keyAlias")
            keyPassword = keystoreProps.getProperty("keyPassword")
        }
    }
    lint { checkReleaseBuilds = false; abortOnError = false }
    buildTypes { release { isMinifyEnabled = false; if (hasSigning) signingConfig = signingConfigs.getByName("release") } }
    buildFeatures { compose = true; buildConfig = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_1_8; targetCompatibility = JavaVersion.VERSION_1_8 }
    kotlinOptions { jvmTarget = "1.8" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.2")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.media3:media3-exoplayer:1.3.1")
    implementation("androidx.media3:media3-ui:1.3.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.6.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("io.coil-kt:coil-compose:2.6.0")
    implementation("io.coil-kt:coil-video:2.6.0")
    // Agora RTC: interactive video live + audio rooms
    implementation("io.agora.rtc:full-sdk:4.6.4")
}

configurations.all {
    resolutionStrategy.force("androidx.customview:customview:1.1.0")
}