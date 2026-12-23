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
        // 빌드할 때마다 번호가 올라가야 휴대폰이 '업데이트'로 받아 준다
        versionCode = (System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1)
        versionName = "1.0." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
        // 휴대폰용 CPU만 넣어 APK 크기를 줄인다
        ndk { abiFilters += listOf("arm64-v8a") }
    }
    // 고정 서명 키 (저장소 비밀 값에서 빌드 때만 꺼내 씀). 키가 같아야 설치된 앱 위에 업데이트된다
    val ks = file("fixed.jks")
    signingConfigs {
        if (ks.exists()) create("fixed") {
            storeFile = ks
            storePassword = System.getenv("PICKLECALL_KEY_PASS") ?: "android"
            keyAlias = "picklecall"
            keyPassword = System.getenv("PICKLECALL_KEY_PASS") ?: "android"
        }
    }
    buildTypes {
        getByName("debug") { if (ks.exists()) signingConfig = signingConfigs.getByName("fixed") }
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
    implementation("com.kakao.sdk:v2-navi:2.20.6")   // 카카오내비 길 안내 (카카오 공식)
    // sherpa-onnx(무료·오프라인): Kotlin 코드와 네이티브 라이브러리는 빌드 때 받아 넣는다 (워크플로 참고)
}
