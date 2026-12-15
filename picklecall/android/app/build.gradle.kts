plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.siwhan.picklecall"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.siwhan.picklecall"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        // 휴대폰용 CPU만 넣어 APK 크기를 줄인다
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    // 음성 모델(zip)은 압축하지 않고 넣어 첫 실행 때 빠르게 푼다
    androidResources { noCompress += listOf("zip") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.webkit:webkit:1.11.0")
    // Vosk: 무료·오프라인 음성 인식 + 화자(목소리) 벡터
    implementation("com.alphacephei:vosk-android:0.3.47@aar")
    implementation("net.java.dev.jna:jna:5.13.0@aar")
}
