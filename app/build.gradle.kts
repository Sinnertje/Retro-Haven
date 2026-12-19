plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "nl.ourhaven.retrohaven"
    compileSdk = 35

    defaultConfig {
        applicationId = "nl.ourhaven.retrohaven"
        minSdk = 26
        targetSdk = 34
        versionCode = 5
        versionName = "0.4.0"
    }

    // Vaste (openbare) sleutel, zodat nieuwe builds over de oude heen te installeren zijn.
    signingConfigs {
        create("fixed") {
            storeFile = file("retro-haven.keystore")
            storePassword = "android"
            keyAlias = "retrohaven"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("fixed")
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
}
