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
        versionCode = 310
        versionName = "3.1.0"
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
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
