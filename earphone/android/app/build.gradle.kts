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
        versionCode = 16
        versionName = "0.7.6"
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
