plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.localplayer"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.localplayer.legacy" // Beside the other copies, not over them.
        minSdk = 15
        targetSdk = 36
        versionCode = 2
        versionName = "1.1"
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // shortcut: every computer has its own debug key; updates to a shared app need one fixed key.
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}

kotlin { jvmToolchain(17) }

dependencies {
    // For the queue's drag support.
    implementation("androidx.recyclerview:recyclerview:1.3.0")
    testImplementation("junit:junit:4.13.2")
}
