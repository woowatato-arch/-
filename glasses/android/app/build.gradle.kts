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
        versionCode = 20
        versionName = "0.20"
    }
    // v0.19 고정 서명: GitHub 비밀값 GLASSES_KEYSTORE가 있으면 그 열쇠로 서명 (없으면 예전처럼 임시 서명)
    val ks = file(System.getenv("GLASSES_KEYSTORE_PATH") ?: "none")
    if (ks.exists()) {
        signingConfigs { create("fixed") { storeFile = ks; storePassword = System.getenv("GLASSES_KEYSTORE_PASS"); keyAlias = "glasses"; keyPassword = System.getenv("GLASSES_KEYSTORE_PASS") } }
        buildTypes { getByName("debug") { signingConfig = signingConfigs.getByName("fixed") } }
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
