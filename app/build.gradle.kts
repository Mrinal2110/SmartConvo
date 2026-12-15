plugins {
    id("com.google.gms.google-services") version "4.4.2" apply false
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val connected = providers.gradleProperty("dore.communities").orNull == "true"
if (connected) apply(plugin = "com.google.gms.google-services")
val signingFile = System.getenv("DORE_KEYSTORE_FILE")

android {
    namespace = "app.smartconvo"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.smartconvo"
        minSdk = 26
        targetSdk = 36
        versionCode = 3
        versionName = "0.3.0"
        if (connected) {
            val webId = providers.gradleProperty("dore.webClientId").orNull.orEmpty()
            require(webId.matches(Regex("[a-zA-Z0-9.-]*")))
            buildConfigField("String", "WEB_ID", "\"$webId\"")
        }
    }

    sourceSets["main"].java.srcDir(if (connected) "src/communitiesOn/java" else "src/communitiesOff/java")
    if (connected) {
        sourceSets["test"].java.srcDir("src/communitiesTest/java")
        sourceSets["debug"].manifest.srcFile("src/communitiesOn/AndroidManifest.xml")
        sourceSets["release"].manifest.srcFile("src/communitiesOn/AndroidManifest.xml")
        if (signingFile != null) {
            signingConfigs.create("friends") {
                storeFile = file(signingFile)
                storePassword = System.getenv("DORE_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("DORE_KEY_ALIAS").orEmpty().ifBlank { "dore" }
                keyPassword = storePassword
            }
        }
    }

    buildTypes {
        if (connected && signingFile != null) {
            getByName("release").signingConfig = signingConfigs.getByName("friends")
        }
        release {
            isMinifyEnabled = !connected
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    packaging { resources.excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*") }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    implementation(project(":engine"))
    if (connected) {
        implementation(platform("com.google.firebase:firebase-bom:34.0.0"))
        implementation("com.google.firebase:firebase-auth")
        implementation("com.google.firebase:firebase-messaging")
        implementation("com.google.firebase:firebase-analytics")
        implementation("com.google.firebase:firebase-appcheck-playintegrity")
        implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
        implementation("androidx.credentials:credentials:1.5.0")
        implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
        implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    }

    val composeBom = platform("androidx.compose:compose-bom:2025.10.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // Text-PDF extraction on device (Apache 2.0). No OCR in V1.
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
}
