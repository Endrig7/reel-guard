plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.reelguard.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.reelguard.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 10
        versionName = "1.0.0"
    }

    // Maintainers: a fixed key in signing/ (git-ignored) lets every build update the previous install.
    // Without it (e.g. a fork) the build falls back to Android's debug key.
    val keystore = rootProject.file("signing/reelguard.keystore")
    if (keystore.exists()) {
        signingConfigs {
            create("reelguard") {
                storeFile = keystore
                storePassword = providers.gradleProperty("RG_STORE_PASSWORD").orElse("android").get()
                keyAlias = "reelguard"
                keyPassword = providers.gradleProperty("RG_KEY_PASSWORD").orElse("android").get()
            }
        }
    }

    buildTypes {
        debug {
            signingConfigs.findByName("reelguard")?.let { signingConfig = it }
        }
        release {
            isMinifyEnabled = false
            signingConfigs.findByName("reelguard")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        viewBinding = true
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
}
