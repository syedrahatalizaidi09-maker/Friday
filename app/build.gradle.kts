plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.friday.tutor"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.friday.tutor"
        minSdk = 26
        targetSdk = 35
        versionCode = 10
        versionName = "3.0.5"
    }

    signingConfigs {
        create("friday") {
            storeFile = file("friday.keystore")
            storePassword = "friday123"
            keyAlias = "friday"
            keyPassword = "friday123"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("friday")
        }
        debug {
            signingConfig = signingConfigs.getByName("friday")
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
        compose = true
    }
    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    // WebSocket + HTTP for Gemini
    implementation("com.squareup.okhttp3:okhttp:4.12.0")

    // background tasks (Friday works on assigned tasks by herself)
    implementation("androidx.work:work-runtime-ktx:2.10.0")

    // Camera for video calls
    val camerax = "1.4.1"
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")
}
