plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "no.tidsbruk"
    compileSdk = 35

    defaultConfig {
        applicationId = "no.tidsbruk"
        minSdk = 26
        targetSdk = 34
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
    }

    signingConfigs {
        // Fast nøkkel i repoet, slik at nye versjoner kan installeres oppå gamle.
        getByName("debug") {
            storeFile = rootProject.file("signing/tidsbruk.keystore")
            storePassword = "tidsbruk"
            keyAlias = "tidsbruk"
            keyPassword = "tidsbruk"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("debug")
        }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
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
