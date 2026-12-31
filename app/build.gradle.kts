plugins {
    id("com.android.application")
}

val keystorePath: String? = System.getenv("KEYSTORE_FILE")

android {
    namespace = "io.github.exulansis404.callrecorder"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.exulansis404.callrecorder"
        minSdk = 26
        targetSdk = 36
        versionCode = 32
        versionName = "1.7.2"

        buildConfigField("String", "SERVER", "\"https://callshed.pages.dev\"")
        // The public half of the key the server signs with. It can only check signatures.
        buildConfigField("String", "LICENSE_KEY", "\"MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE0WyB7t4J58S3GobSDdJbp6HcexLClntvGWylfjAfpraC74yafYjHF+nHXZliVyHDi6vEYehtqgOaoEWboWx1/A==\"")
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    signingConfigs {
        if (keystorePath != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = "kothon"
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (keystorePath != null) "release" else "debug")
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    buildFeatures {
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf("kotlin/**", "META-INF/*.version", "META-INF/**/*.kotlin_module", "DebugProbesKt.bin")
    }
}

dependencies {
    // In-app ADB client for the optional "Clear sound" mode: it connects to this phone's own
    // Wireless debugging over the loopback address and never to anything outside the phone.
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    implementation("org.bouncycastle:bcpkix-jdk15to18:1.81")
    implementation("org.conscrypt:conscrypt-android:2.5.3")

    // Clear sound through Shizuku, for people who set it up instead of using Wireless debugging.
    implementation("dev.rikka.shizuku:api:13.1.5")
    implementation("dev.rikka.shizuku:provider:13.1.5")
}
