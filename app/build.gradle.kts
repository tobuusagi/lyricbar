plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.github.tobuusagi.lyricbar"
    // Tablet has platforms 35/36/37 (no 34): compile against 35, target stays 34.
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.tobuusagi.lyricbar"
        minSdk = 28
        targetSdk = 34
        versionCode = 12
        versionName = "0.3.4"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    testImplementation("junit:junit:4.13.2")
}
