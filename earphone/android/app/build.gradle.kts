plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.siwhan.earphone"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.siwhan.earphone"
        minSdk = 26
        targetSdk = 34
        versionCode = 39
        versionName = "1.5"
    }
    // 고정 서명 (v1.5~): 빌드 서버에 EARPHONE_KS(열쇠 파일)가 있으면 늘 같은 열쇠로 서명 → 지우지 않고 덮어 설치
    signingConfigs {
        val ks = System.getenv("EARPHONE_KS")
        if (ks != null && File(ks).exists()) create("fixed") {
            storeFile = File(ks)
            storePassword = System.getenv("EARPHONE_KS_PASS")
            keyAlias = "earphone"
            keyPassword = System.getenv("EARPHONE_KS_PASS")
        }
    }
    buildTypes {
        getByName("debug") { signingConfigs.findByName("fixed")?.let { signingConfig = it } }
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
    testImplementation("junit:junit:4.13.2")
}
tasks.withType<Test> {
    testLogging { events("passed", "failed"); showStandardStreams = false }
}
