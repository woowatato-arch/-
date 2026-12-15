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
        ndk { abiFilters += listOf("arm64-v8a") }
    }
    // 음성 모델은 압축하지 않고 넣어 바로 읽는다
    androidResources { noCompress += listOf("onnx") }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.webkit:webkit:1.11.0")
    // sherpa-onnx(무료·오프라인): Kotlin 코드와 네이티브 라이브러리는 빌드 때 받아 넣는다 (워크플로 참고)
}
