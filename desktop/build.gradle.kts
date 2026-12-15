import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.compose")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}


dependencies {
    implementation(project(":engine"))
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("org.jetbrains.compose.material:material-icons-core:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
    // Same PDFBox code line as PDFBox-Android on the phone, so PDFs read the same way.
    implementation("org.apache.pdfbox:pdfbox:2.0.27")
    implementation("org.xerial:sqlite-jdbc:3.50.3.0")
    // Windows DPAPI (CryptProtectData) for the vault key.
    implementation("net.java.dev.jna:jna-platform:5.17.0")
    implementation("org.json:json:20250517")

    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// Shared with Android: the bundled fonts and the platform-neutral design tokens and analytics list.
val sharedResources by tasks.registering(Sync::class) {
    from(rootProject.file("app/src/main/res/font")) { into("font") }
    from(rootProject.file("design")) { into("design"); include("*.json") }
    into(layout.buildDirectory.dir("generated/shared-resources"))
}
sourceSets["main"].resources.srcDir(sharedResources)

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    systemProperty("dore.shotsDir", providers.gradleProperty("dore.shotsDir").getOrElse(""))
    testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

// One version for every dore app: design/version.json. Windows installers take the numeric part ("0.8.0").
val sharedVersion = groovy.json.JsonSlurper().parse(rootProject.file("design/version.json")) as Map<*, *>
val appVersion = providers.gradleProperty("dore.desktopVersion").getOrElse(sharedVersion["version"].toString())

compose.desktop {
    application {
        mainClass = "app.dore.desktop.MainKt"
        jvmArgs += listOf("-Xmx2g", "-Dfile.encoding=UTF-8")
        // Sign-in settings come from Gradle properties or the environment at build time; none are secrets.
        fun prop(name: String, env: String) = providers.gradleProperty(name).orElse(providers.environmentVariable(env)).getOrElse("")
        jvmArgs += listOf(
            "-Ddore.googleClientId=${prop("dore.googleClientId", "DORE_DESKTOP_CLIENT_ID")}",
            "-Ddore.googleClientSecret=${prop("dore.googleClientSecret", "DORE_DESKTOP_CLIENT_SECRET")}",
            "-Ddore.firebaseApiKey=${prop("dore.firebaseApiKey", "DORE_FIREBASE_API_KEY")}",
            "-Ddore.apiUrl=${prop("dore.apiUrl", "DORE_API_URL")}",
            "-Ddore.version=${sharedVersion["versionName"]}",
        )
        // Local runs only: ./gradlew :desktop:run -Pdore.devSkipSignIn=true opens without sign-in. Never in packages.
        if (providers.gradleProperty("dore.devSkipSignIn").isPresent) jvmArgs += "-Ddore.devSkipSignIn=true"
        providers.gradleProperty("dore.dataDir").orNull?.let { jvmArgs += "-Ddore.dataDir=$it" }
        nativeDistributions {
            targetFormats(TargetFormat.Msi, TargetFormat.Exe)
            packageName = "DoRe"
            packageVersion = appVersion
            description = "DoRe: answers from your own documents, on your PC"
            vendor = "DoRe"
            copyright = "DoRe"
            modules("java.sql", "java.naming", "jdk.crypto.ec", "jdk.unsupported", "java.net.http", "jdk.httpserver")
            windows {
                menuGroup = "DoRe"
                perUserInstall = true
                dirChooser = true
                shortcut = true
                menu = true
                // Fixed forever, so new versions upgrade the installed app instead of installing beside it.
                upgradeUuid = "6f1c2b9e-4d3a-4f7e-9b0a-2d5e8c7a1f43"
            }
        }
    }
}

// Tests read the same made-up sample documents as the engine and Android tests.
sourceSets["test"].resources.srcDir(rootProject.file("testdata"))
