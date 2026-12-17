plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.localplayer"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.localplayer"
        minSdk = 22
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }
    // One app per design. They share src/main and install side by side.
    flavorDimensions += "design"
    productFlavors {
        create("crate") { applicationIdSuffix = ".crate" }
        create("dial") { applicationIdSuffix = ".dial" }
        create("bigtype") { applicationIdSuffix = ".bigtype" }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            // shortcut: the debug key is fine for your own phone; the Play Store needs a real one.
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
