plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.igram.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.igram.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
    // The chat screen is still a custom View drawn on Canvas. These two libraries replace
    // hand-written code paths that were only ever approximations:
    //
    // core-ktx      WindowInsetsCompat: the only correct way to read the IME inset below
    //               API 30 (the platform window-inset API starts at 30, minSdk is 26).
    // dynamicanimation  SpringAnimation: UIKit animates with springs (UISpringTimingParameters),
    //               and a hand-rolled curve never overshoots the way a real spring does.
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.dynamicanimation:dynamicanimation:1.0.0")
}
