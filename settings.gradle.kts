pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
    plugins {
        id("com.android.application") version "8.13.0"
        id("org.jetbrains.kotlin.android") version "2.2.21"
        id("org.jetbrains.kotlin.jvm") version "2.2.21"
        id("org.jetbrains.kotlin.plugin.compose") version "2.2.21"
        id("org.jetbrains.compose") version "1.9.3"
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "SmartConvo"

// The document engine is plain Kotlin/JVM so it can be built and unit tested
// without the Android SDK. The Android app is included whenever an SDK is
// available (local.properties sdk.dir, ANDROID_HOME or ANDROID_SDK_ROOT).
include(":engine")
// Windows desktop app (Compose Multiplatform Desktop). Plain JVM, so it builds without the Android SDK.
include(":desktop")

val localProps = file("local.properties")
val hasSdk = System.getenv("ANDROID_HOME") != null ||
    System.getenv("ANDROID_SDK_ROOT") != null ||
    (localProps.exists() && localProps.readText().contains("sdk.dir"))
if (hasSdk || providers.gradleProperty("smartconvo.forceApp").isPresent) {
    include(":app")
    // Admin DORE v1: a separate staff-only app (app.smartconvo.admin) for the DoRe Console API.
    include(":admin")
}
