plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.airplaytv"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.airplaytv"
        minSdk = 24          // Philips 32PHG6910/78 roda Android 11+ (API 30+)
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { viewBinding = true }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.activity:activity-ktx:1.9.2")
    implementation("androidx.leanback:leanback:1.0.0")      // tema/banner Google TV
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    // mDNS com controle TOTAL de TXT records.
    // O NsdManager nativo so suporta TXT a partir da API 34 e nao lida bem com
    // o nome de instancia "<ID>@<nome>" do _raop._tcp.
    implementation("org.jmdns:jmdns:3.5.9")

    // X25519 (pk do AirPlay + pair-verify futuro). BouncyCastle roda bem em Android.
    implementation("org.bouncycastle:bcprov-jdk15to18:1.70")
}
