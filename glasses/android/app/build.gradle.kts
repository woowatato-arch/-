plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.siwhan.glasses"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.siwhan.glasses"
        minSdk = 26
        targetSdk = 34
        versionCode = 10
        versionName = "0.10"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.core:core:1.13.1")
    // libopus를 자바로 옮긴 Opus 디코더 (BSD)
    implementation("io.github.jaredmdobson:concentus:1.0.2")
}
