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
        // Op GitHub is het versienummer gelijk aan het buildnummer (zie de workflow), zodat de app zelf kan vergelijken.
        versionCode = (project.findProperty("buildNumber") as String?)?.toIntOrNull() ?: 8
        versionName = "0.20.0"
    }

    // Code die de telefoon-app en de TV-app delen.
    sourceSets["main"].java.srcDir("../shared/src/main/java")
    sourceSets["main"].res.srcDir("../shared/src/main/res")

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
    implementation("androidx.window:window:1.3.0")
    implementation("androidx.window:window-java:1.3.0")
}
