plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.siwhan.skillmgr"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.siwhan.skillmgr"
        minSdk = 28
        targetSdk = 34
        versionCode = 7
        versionName = "0.6.1"
    }
    // 고정 서명: 비밀값이 있으면 모든 앱 공통 키로, 없으면 디버그 서명
    val ks = System.getenv("SIGN_STORE_FILE")
    signingConfigs {
        if (ks != null) create("fixed") {
            storeFile = file(ks)
            storePassword = System.getenv("SIGN_STORE_PASSWORD")
            keyAlias = System.getenv("SIGN_KEY_ALIAS")
            keyPassword = System.getenv("SIGN_KEY_PASSWORD")
        }
    }
    buildTypes {
        getByName("debug") { if (ks != null) signingConfig = signingConfigs.getByName("fixed") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.webkit:webkit:1.11.0")
}
