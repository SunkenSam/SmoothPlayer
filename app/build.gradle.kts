import java.util.Base64

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Stable signing (v1.3.1): CI runners previously generated a fresh debug key
// per build, so Android refused to install a new APK over the old one
// ("App not installed"). The dedicated keystore is committed base64-encoded
// as keystore.b64 in the repo root and decoded here at configuration time
// if missing, so every build is signed with the same key and updates
// install over the previous version. Personal open-source app; password
// intentionally public (see README). Update continuity, not identity security.
val keystoreFile = rootProject.file("smoothplayer.keystore")
if (!keystoreFile.exists()) {
    val b64 = rootProject.file("keystore.b64")
    if (b64.exists()) {
        keystoreFile.writeBytes(Base64.getMimeDecoder().decode(b64.readText().trim()))
    }
}

android {
    namespace = "com.sunkensam.smoothplayer"
    compileSdk = 35
    signingConfigs {
        create("stable") {
            storeFile = keystoreFile
            storePassword = "smoothplayer"
            keyAlias = "smoothplayer"
            keyPassword = "smoothplayer"
        }
    }
    defaultConfig {
        applicationId = "com.sunkensam.smoothplayer"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "1.3.1"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("stable")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("stable")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}
dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("dev.jdtech.mpv:libmpv:0.5.1")
}
