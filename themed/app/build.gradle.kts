plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.localplayer"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.localplayer.spotify" // Beside the offline Spindle, not over it.
        minSdk = 22
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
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
    // Media3 1.9+ needs Android 6; stay on 1.8.x for the Galaxy J2 (Android 5.1).
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-session:1.8.0")
    implementation("androidx.media3:media3-ui:1.8.0")
    // Already inside media3-ui; named here so the queue can use its drag support.
    implementation("androidx.recyclerview:recyclerview:1.3.0")
    testImplementation("junit:junit:4.13.2")
}
