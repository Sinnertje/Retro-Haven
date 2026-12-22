plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "nl.ourhaven.retrohaven.tv"
    compileSdk = 35

    defaultConfig {
        applicationId = "nl.ourhaven.retrohaven.tv"
        minSdk = 26
        targetSdk = 34
        versionCode = (project.findProperty("buildNumber") as String?)?.toIntOrNull() ?: 1
        versionName = "0.10.0"
    }

    // Code die de telefoon-app en de TV-app delen.
    sourceSets["main"].java.srcDir("../shared/src/main/java")
    sourceSets["main"].res.srcDir("../shared/src/main/res")

    // Zelfde vaste sleutel als de telefoon-app.
    signingConfigs {
        create("fixed") {
            storeFile = file("../app/retro-haven.keystore")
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
