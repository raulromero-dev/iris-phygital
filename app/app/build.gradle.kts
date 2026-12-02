plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.phygital"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.phygital"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.3"
        ndk { abiFilters += listOf("arm64-v8a") }   // phones and the Apple-silicon emulator; keeps the APK small
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources.excludes += "META-INF/*" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.00"))
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.5")
    // runs the exported thermal models (thermal/export_onnx.py) on the phone
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.19.2")
    // USB-C cable to the board: CDC serial driver (MIT)
    implementation("com.github.mik3y:usb-serial-for-android:3.8.0")
    // IR glint (Draft 3, 2026-12-01): the phone camera with its flash, CameraX (Apache-2.0)
    implementation("androidx.camera:camera-core:1.3.4")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")
    // JVM unit tests for the follow record and the cellular rule (app/src/test, ./gradlew testDebugUnitTest)
    testImplementation("junit:junit:4.13.2")
}
