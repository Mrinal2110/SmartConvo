import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

/*
 * folenzo Communities is OFF by default: the normal APK stays offline-only (no INTERNET permission, no
 * Firebase). Build it in with -Pfolenzo.communities=true. Firebase app ids come from app/google-services.json
 * (public ids, no secrets) when present; the API address from -Pfolenzo.apiUrl=https://...
 */
val communities = (findProperty("folenzo.communities") as String?) == "true"
val firebaseIds: Map<String, String> = run {
    val f = file("google-services.json")
    if (!communities || !f.exists()) return@run emptyMap()
    @Suppress("UNCHECKED_CAST")
    val json = groovy.json.JsonSlurper().parse(f) as Map<String, Any?>
    val info = json["project_info"] as Map<String, Any?>
    val clients = json["client"] as List<Map<String, Any?>>
    val client = clients.firstOrNull { ((it["client_info"] as Map<*, *>)["android_client_info"] as Map<*, *>)["package_name"] == "com.folenzo.app" }
        ?: return@run emptyMap()
    val oauth = (client["oauth_client"] as List<Map<String, Any?>>?).orEmpty()
    mapOf(
        "PROJECT_ID" to info["project_id"].toString(),
        "SENDER_ID" to info["project_number"].toString(),
        "BUCKET" to (info["storage_bucket"] ?: "").toString(),
        "APP_ID" to (client["client_info"] as Map<*, *>)["mobilesdk_app_id"].toString(),
        "API_KEY" to ((client["api_key"] as List<Map<*, *>>).first()["current_key"]).toString(),
        // The web client id (public, it ships inside every APK); a file downloaded before Google
        // sign-in was turned on has none, so -Pfolenzo.webClientId can supply it.
        "WEB_CLIENT_ID" to ((oauth.firstOrNull { it["client_type"].toString() == "3" }?.get("client_id") ?: "").toString()
            .ifEmpty { (findProperty("folenzo.webClientId") as String?).orEmpty() }),
    )
}

/*
 * User decision 2026-12-15: the app opens only after Google sign-in, no skip. A release APK must therefore
 * be the Communities build with its Firebase ids and web client id. The offline build stays for the
 * emulator tests and CI's release check only (-Pfolenzo.offlineCheck=true).
 */
val offlineCheck = (findProperty("folenzo.offlineCheck") as String?) == "true"
tasks.matching { it.name in setOf("assembleRelease", "bundleRelease", "packageRelease") }.configureEach {
    doFirst {
        if (!offlineCheck) check(communities && firebaseIds["APP_ID"].orEmpty().isNotEmpty() && firebaseIds["WEB_CLIENT_ID"].orEmpty().isNotEmpty()
            && (findProperty("folenzo.apiUrl") as String?).orEmpty().isNotEmpty()) {
            "A release APK needs Google sign-in: build with -Pfolenzo.communities=true, app/google-services.json, " +
                "-Pfolenzo.webClientId and -Pfolenzo.apiUrl (or -Pfolenzo.offlineCheck=true for CI's offline check)."
        }
    }
}

/** Google Play updates its own copies and refuses an app that does it itself. Only tester builds, installed outside Play, may. */
val sideloaded = (findProperty("folenzo.appCheck") as String?) == "off"

/** The communities build's manifest: the main one with network access and the push service added. */
val communitiesManifest: File = layout.buildDirectory.file("generated/communities/AndroidManifest.xml").get().asFile.also { out ->
    if (!communities) return@also
    val main = file("src/main/AndroidManifest.xml").readText()
    val text = main
        .replace(Regex("""\s*<uses-permission android:name="android.permission.INTERNET" tools:node="remove" />"""), "")
        .replace(Regex("""\s*<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" tools:node="remove" />"""), "")
        .replace(
            "    <queries>",
            "    <uses-permission android:name=\"android.permission.INTERNET\" />\n" +
                "    <uses-permission android:name=\"android.permission.POST_NOTIFICATIONS\" />\n" +
                (if (sideloaded) "    <uses-permission android:name=\"android.permission.REQUEST_INSTALL_PACKAGES\" />\n" else "") +
                "    <uses-permission android:name=\"com.google.android.gms.permission.AD_ID\" tools:node=\"remove\" />\n" +
                "    <uses-permission android:name=\"android.permission.ACCESS_ADSERVICES_AD_ID\" tools:node=\"remove\" />\n" +
                "    <uses-permission android:name=\"android.permission.ACCESS_ADSERVICES_ATTRIBUTION\" tools:node=\"remove\" />\n\n    <queries>",
        )
        .replace(
            "    </application>",
            // Usage analytics are off until the person opts in (beta); no advertising IDs ever.
            "        <meta-data android:name=\"firebase_analytics_collection_enabled\" android:value=\"false\" />\n" +
                "        <meta-data android:name=\"google_analytics_adid_collection_enabled\" android:value=\"false\" />\n" +
                "        <meta-data android:name=\"google_analytics_ssaid_collection_enabled\" android:value=\"false\" />\n" +
                "        <meta-data android:name=\"google_analytics_automatic_screen_reporting_enabled\" android:value=\"false\" />\n" +
                "        <meta-data android:name=\"google_analytics_default_allow_ad_storage\" android:value=\"false\" />\n" +
                "        <meta-data android:name=\"google_analytics_default_allow_ad_user_data\" android:value=\"false\" />\n" +
                "        <meta-data android:name=\"google_analytics_default_allow_ad_personalization_signals\" android:value=\"false\" />\n" +
            // Crash reports wait on the phone until the person says yes (CrashReports.kt).
            "        <meta-data android:name=\"firebase_crashlytics_collection_enabled\" android:value=\"false\" />\n" +
            // Draws other people's PDFs in a process with no rights of its own.
            "        <service android:name=\"com.folenzo.app.communities.PdfDrawing\" android:exported=\"false\" android:isolatedProcess=\"true\" android:process=\":pdf\" />\n" +
            // Deletes what the person deleted, also with the app closed. Only Android itself may start it.
            "        <service android:name=\"com.folenzo.app.communities.RemovalJob\" android:exported=\"false\" android:permission=\"android.permission.BIND_JOB_SERVICE\" />\n" +
            "        <service android:name=\"com.folenzo.app.communities.PushService\" android:exported=\"false\">\n" +
                "            <intent-filter><action android:name=\"com.google.firebase.MESSAGING_EVENT\" /></intent-filter>\n" +
                "        </service>\n    </application>",
        )
        // "Open in folenzo" on a shared post's page (folenzo://post/ID). Only the ID is taken from it.
        .replace(
            "        </activity>",
            """            <intent-filter>
                <action android:name="android.intent.action.VIEW" />
                <category android:name="android.intent.category.DEFAULT" />
                <category android:name="android.intent.category.BROWSABLE" />
                <data android:scheme="folenzo" android:host="post" />
                <data android:scheme="folenzo" android:host="person" />
            </intent-filter>
        </activity>""",
        )
    check(text.contains("android:scheme=\"folenzo\"")) { "the shared link's address is missing from the manifest" }
    check(text.contains("android.permission.INTERNET\" />") && text.contains("PushService")) { "communities manifest not generated" }
    out.parentFile.mkdirs()
    if (!out.exists() || out.readText() != text) out.writeText(text)
}

/**
 * Links this build to its R8 mapping file, so Crashlytics can show real names in a crash report. CI uploads the mapping
 * with this same file (communities-app.yml). Crashlytics refuses to start without the id.
 */
val crashRes: File = layout.buildDirectory.dir("generated/crashRes").get().asFile.also { dir ->
    if (!communities) return@also
    val seed = "folenzo-" + file("../design/version.json").readText().hashCode() + "-" + (findProperty("folenzo.buildNumber") ?: "local")
    val id = MessageDigest.getInstance("MD5").digest(seed.toByteArray()).joinToString("") { "%02x".format(it) }
    val out = File(dir, "values/crash_mapping.xml")
    val text = """<?xml version="1.0" encoding="utf-8"?>
<resources xmlns:tools="http://schemas.android.com/tools">
    <string name="com.google.firebase.crashlytics.mapping_file_id" tools:ignore="UnusedResources,TypographyDashes" translatable="false">$id</string>
</resources>
"""
    out.parentFile.mkdirs()
    if (!out.exists() || out.readText() != text) out.writeText(text)
    val keep = File(dir, "raw/crash_keep.xml")
    keep.parentFile.mkdirs()
    if (!keep.exists()) keep.writeText("""<?xml version="1.0" encoding="utf-8"?>
<resources xmlns:tools="http://schemas.android.com/tools" tools:keep="@string/com_google_firebase_crashlytics_mapping_file_id" />
""")
}

android {
    namespace = "com.folenzo.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.folenzo.app"
        minSdk = 26
        targetSdk = 36
        // One version for every folenzo app: design/version.json ("folenzo beta 0.8.0").
        @Suppress("UNCHECKED_CAST")
        val shared = groovy.json.JsonSlurper().parse(rootProject.file("design/version.json")) as Map<String, Any?>
        versionCode = (shared["versionCode"] as Number).toInt()
        versionName = shared["versionName"].toString()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        fun quoted(v: String?) = "\"" + (v ?: "").replace("\\", "").replace("\"", "") + "\""
        // Beta builds start with "Phone and folenzo cloud" selected. Set folenzo.betaCloudDefault=false before public launch
        // so neither storage choice is preselected (DPDP).
        buildConfigField("boolean", "BETA_CLOUD_DEFAULT", (findProperty("folenzo.betaCloudDefault") as String? ?: "true"))
        // Tester builds: CI passes its run number, so Settings > Check for updates can tell builds of one version apart.
        buildConfigField("int", "BUILD_NUMBER", ((findProperty("folenzo.buildNumber") as String?)?.toIntOrNull() ?: 0).toString())
        // App Check in release builds: "play" (Play Integrity, for copies installed from Google Play) or "off"
        // (sideloaded tester builds, which Play Integrity can't vouch for; the cloud must stay in monitor mode).
        buildConfigField("String", "APP_CHECK", quoted((findProperty("folenzo.appCheck") as String?) ?: "play"))
        // Settings > Check for updates.
        buildConfigField("boolean", "SELF_UPDATE", sideloaded.toString())
        // "plain" in the app behind the QR code, so installs can be counted; empty in a local build. It opens nothing.
        buildConfigField("String", "INSTALL_CODE", quoted((findProperty("folenzo.installCode") as String?)))
        buildConfigField("String", "FOLENZO_API_URL", quoted(findProperty("folenzo.apiUrl") as String?))
        // Where shared links point: the site's own address (-Pfolenzo.publicUrl), else the server's.
        buildConfigField("String", "PUBLIC_URL", quoted((findProperty("folenzo.publicUrl") ?: findProperty("folenzo.apiUrl")) as String?))
        // admin panel (staff only): -Pfolenzo.consoleUrl, else the project's Hosting site <project>-console.web.app.
        buildConfigField("String", "FOLENZO_CONSOLE_URL", quoted((findProperty("folenzo.consoleUrl") as String?)
            ?: firebaseIds["PROJECT_ID"]?.takeIf { it.isNotEmpty() }?.let { "https://$it-console.web.app" }))
        for (k in listOf("PROJECT_ID", "SENDER_ID", "BUCKET", "APP_ID", "API_KEY", "WEB_CLIENT_ID")) {
            buildConfigField("String", "FIREBASE_$k", quoted(firebaseIds[k]))
        }
        // Phones: 64-bit ARM only (ML Kit's native OCR library). Emulator builds pass -Pfolenzo.abis=x86_64.
        val abis = (findProperty("folenzo.abis") as String?) ?: "arm64-v8a"
        ndk { abiFilters += abis.split(',').map { it.trim() } }
    }


    // One fixed key for every APK when CI provides it (GitHub secrets FOLENZO_KEYSTORE_*), so Google sign-in,
    // App Check and updates keep working. Without it, builds use the usual throwaway debug key.
    val folenzoKeystore = System.getenv("FOLENZO_KEYSTORE_FILE")?.let { file(it) }?.takeIf { it.exists() }
    if (folenzoKeystore != null) {
        signingConfigs.create("folenzo") {
            storeFile = folenzoKeystore
            storePassword = System.getenv("FOLENZO_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("FOLENZO_KEY_ALIAS") ?: "folenzo"
            keyPassword = System.getenv("FOLENZO_KEYSTORE_PASSWORD")
        }
    }

    buildTypes {
        debug {
            if (folenzoKeystore != null) signingConfig = signingConfigs.getByName("folenzo")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Installable test build: signed with the debug key until a release key exists.
            signingConfig = signingConfigs.getByName(if (folenzoKeystore != null) "folenzo" else "debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all { it.systemProperty("roborazzi.test.record", "true") }
    }
    sourceSets["main"].java.srcDir(if (communities) "src/communitiesOn/java" else "src/communitiesOff/java")
    // Screenshots of the Community pages (with a fake server) exist only in the Community build.
    if (communities) sourceSets["test"].java.srcDir("src/testCommunitiesOn/java")
    if (communities) sourceSets["androidTest"].java.srcDir("src/androidTestCommunitiesOn/java")
    if (communities) sourceSets["main"].manifest.srcFile(communitiesManifest)
    if (communities) sourceSets["main"].assets.srcDir("src/communitiesOn/assets")
    if (communities) sourceSets["main"].res.srcDir("src/communitiesOn/res")
    if (communities) sourceSets["main"].res.srcDir(crashRes)
    // The sample documents shared with the engine's JVM suite (testdata/).
    sourceSets["androidTest"].assets.srcDir(rootProject.file("testdata"))
    packaging {
        // Post-quantum key tables from Bouncy Castle (pulled in by PDFBox) are never used to read PDFs: ~4 MB.
        resources.excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*", "org/bouncycastle/pqc/**")
        // Store ONNX Runtime compressed in the APK (about half the download); Android unpacks it once at install.
        jniLibs.useLegacyPackaging = true
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":engine"))

    val composeBom = platform("androidx.compose:compose-bom:2025.10.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.activity:activity-compose:1.11.0")
    // Navigation 3 (stable): a real back stack with the predictive-back preview.
    implementation("androidx.navigation3:navigation3-runtime:1.0.0")
    implementation("androidx.navigation3:navigation3-ui:1.0.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // Text-PDF extraction on device (Apache 2.0).
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    // OCR for scanned pages: ML Kit text recognition, bundled Latin model (works offline, no Play services).
    implementation("com.google.mlkit:text-recognition:16.0.1")
    // Hindi (Devanagari) scans: the model is delivered by Google Play services, not built into the APK (~260 KB of code).
    implementation("com.google.android.gms:play-services-mlkit-text-recognition-devanagari:16.0.2")

    if (communities) {
        // BoM 34.0.0: newer Firebase libraries are built with Kotlin 2.4 metadata; this app compiles with Kotlin 2.2.
        implementation(platform("com.google.firebase:firebase-bom:34.0.0"))
        implementation("com.google.firebase:firebase-auth")
        implementation("androidx.webkit:webkit:1.13.0") // the sealed box that posted web pages and code run in
        implementation("com.google.firebase:firebase-messaging")
        implementation("com.google.firebase:firebase-analytics")
        implementation("com.google.firebase:firebase-crashlytics")
        implementation("androidx.lifecycle:lifecycle-process:2.9.4") // send queued usage events when the app leaves the screen
        implementation("com.google.firebase:firebase-appcheck-playintegrity")
        debugImplementation("com.google.firebase:firebase-appcheck-debug")
        implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
        implementation("androidx.credentials:credentials:1.5.0")
        implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
        implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
    }

    // JVM screenshots of the screens (no emulator here): Robolectric renders Compose, Roborazzi saves PNGs.
    testImplementation(composeBom)
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.82.0")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.82.0")
    androidTestImplementation(composeBom)
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
