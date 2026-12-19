plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.localplayer"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.localplayer.legacyspotify" // Beside the other copies, not over them.
        minSdk = 15
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
        // Conscrypt's native part: phones like the Xperia mini, and newer ARM phones.
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // shortcut: every computer has its own debug key; updates to a shared app need one fixed key.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}

kotlin { jvmToolchain(17) }

dependencies {
    // For the queue's drag support.
    implementation("androidx.recyclerview:recyclerview:1.3.0")
    // TLS 1.2 and 1.3 for Spotify on Android 4, which has neither.
    implementation("org.conscrypt:conscrypt-android:2.5.3")
    testImplementation("junit:junit:4.13.2")
}
