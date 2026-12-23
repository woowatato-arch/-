pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositories { google(); mavenCentral()
    // 카카오내비 공식 도구 (카카오 것만 여기서 받는다)
    maven { url = uri("https://devrepo.kakao.com/nexus/content/groups/public/"); content { includeGroup("com.kakao.sdk") } }
} }
rootProject.name = "PickleCall"
include(":app")
