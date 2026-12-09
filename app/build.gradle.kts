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

    // Signeringsnøkkelen ligger som hemmelighet i GitHub (KEYSTORE_B64 / KEYSTORE_PASSWORD),
    // aldri i repoet. Uten den bygges appen med vanlig debug-nøkkel (bare for lokal testing).
    val nokkelFil = System.getenv("KEYSTORE_FILE")
    val nokkelPassord = System.getenv("KEYSTORE_PASSWORD")
    val harNokkel = !nokkelFil.isNullOrBlank() && !nokkelPassord.isNullOrBlank()

    signingConfigs {
        if (harNokkel) {
            create("tidsbruk") {
                storeFile = file(nokkelFil!!)
                storePassword = nokkelPassord
                keyAlias = "tidsbruk"
                keyPassword = nokkelPassord
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = if (harNokkel) signingConfigs.getByName("tidsbruk") else signingConfigs.getByName("debug")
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
