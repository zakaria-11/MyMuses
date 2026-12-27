plugins {
    id("com.android.application")
}

android {
    namespace = "id.jek.museng"
    compileSdk = 35

    defaultConfig {
        applicationId = "id.jek.museng"
        minSdk = 29
        targetSdk = 35
        versionCode = 402
        versionName = "4.0.2"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    // Komponen standar AndroidX + Material 3 (v4.0.0): ukuran APK
    // normal beberapa MB, tidak dipangkas demi kecil.
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.lifecycle:lifecycle-runtime:2.8.7")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
