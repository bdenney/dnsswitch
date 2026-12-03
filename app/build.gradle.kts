plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("com.github.triplet.play")
}

android {
    namespace = "dev.dnsswitch"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.bdenney.dnsswitch"
        minSdk = 29
        targetSdk = 36
        versionCode = 2
        versionName = "1.0"
    }

    signingConfigs {
        // Shares the upload key used by the cryptogram app (secrets in ~/.gradle/gradle.properties).
        create("release") {
            storeFile = file(findProperty("CRYPTOGRAM_STORE_FILE") ?: "../release-keystore.jks")
            storePassword = findProperty("CRYPTOGRAM_STORE_PASSWORD") as String?
            keyAlias = findProperty("CRYPTOGRAM_KEY_ALIAS") as String?
            keyPassword = findProperty("CRYPTOGRAM_KEY_PASSWORD") as String?
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.getByName("release")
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

play {
    serviceAccountCredentials.set(file(findProperty("PLAY_PUBLISHER_KEY") ?: ""))
    track.set("internal")
    defaultToAppBundles.set(true)
}
