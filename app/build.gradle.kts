import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

/*
 * DoRe Communities is OFF by default: the normal APK stays offline-only (no INTERNET permission, no
 * Firebase). Build it in with -Pdore.communities=true. Firebase app ids come from app/google-services.json
 * (public ids, no secrets) when present; the API address from -Pdore.apiUrl=https://...
 */
val communities = (findProperty("dore.communities") as String?) == "true"
val firebaseIds: Map<String, String> = run {
    val f = file("google-services.json")
    if (!communities || !f.exists()) return@run emptyMap()
    @Suppress("UNCHECKED_CAST")
    val json = groovy.json.JsonSlurper().parse(f) as Map<String, Any?>
    val info = json["project_info"] as Map<String, Any?>
    val clients = json["client"] as List<Map<String, Any?>>
    val client = clients.firstOrNull { ((it["client_info"] as Map<*, *>)["android_client_info"] as Map<*, *>)["package_name"] == "app.smartconvo" }
        ?: return@run emptyMap()
    val oauth = (client["oauth_client"] as List<Map<String, Any?>>?).orEmpty()
    mapOf(
        "PROJECT_ID" to info["project_id"].toString(),
        "SENDER_ID" to info["project_number"].toString(),
        "BUCKET" to (info["storage_bucket"] ?: "").toString(),
        "APP_ID" to (client["client_info"] as Map<*, *>)["mobilesdk_app_id"].toString(),
        "API_KEY" to ((client["api_key"] as List<Map<*, *>>).first()["current_key"]).toString(),
        // The web client id (public, it ships inside every APK); a file downloaded before Google
        // sign-in was turned on has none, so -Pdore.webClientId can supply it.
        "WEB_CLIENT_ID" to ((oauth.firstOrNull { it["client_type"].toString() == "3" }?.get("client_id") ?: "").toString()
            .ifEmpty { (findProperty("dore.webClientId") as String?).orEmpty() }),
    )
}

/*
 * User decision 2026-12-15: the app opens only after Google sign-in, no skip. A release APK must therefore
 * be the Communities build with its Firebase ids and web client id. The offline build stays for the
 * emulator tests and CI's release check only (-Pdore.offlineCheck=true).
 */
val offlineCheck = (findProperty("dore.offlineCheck") as String?) == "true"
tasks.matching { it.name in setOf("assembleRelease", "bundleRelease", "packageRelease") }.configureEach {
    doFirst {
        if (!offlineCheck) check(communities && firebaseIds["APP_ID"].orEmpty().isNotEmpty() && firebaseIds["WEB_CLIENT_ID"].orEmpty().isNotEmpty()
            && (findProperty("dore.apiUrl") as String?).orEmpty().isNotEmpty()) {
            "A release APK needs Google sign-in: build with -Pdore.communities=true, app/google-services.json, " +
                "-Pdore.webClientId and -Pdore.apiUrl (or -Pdore.offlineCheck=true for CI's offline check)."
        }
    }
}

/** The communities build's manifest: the main one with network access and the push service added. */
val communitiesManifest: File = layout.buildDirectory.file("generated/communities/AndroidManifest.xml").get().asFile.also { out ->
    if (!communities) return@also
    val main = file("src/main/AndroidManifest.xml").readText()
    val text = main
        .replace(Regex("""\s*<uses-permission android:name="android.permission.INTERNET" tools:node="remove" />"""), "")
        .replace(Regex("""\s*<uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" tools:node="remove" />"""), "")
        .replace(
            "<uses-permission android:name=\"android.permission.RECORD_AUDIO\" />",
            "<uses-permission android:name=\"android.permission.RECORD_AUDIO\" />\n" +
                "    <uses-permission android:name=\"android.permission.INTERNET\" />\n" +
                "    <uses-permission android:name=\"android.permission.POST_NOTIFICATIONS\" />\n" +
                "    <uses-permission android:name=\"com.google.android.gms.permission.AD_ID\" tools:node=\"remove\" />\n" +
                "    <uses-permission android:name=\"android.permission.ACCESS_ADSERVICES_AD_ID\" tools:node=\"remove\" />\n" +
                "    <uses-permission android:name=\"android.permission.ACCESS_ADSERVICES_ATTRIBUTION\" tools:node=\"remove\" />",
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
            "        <service android:name=\"app.smartconvo.communities.PushService\" android:exported=\"false\">\n" +
                "            <intent-filter><action android:name=\"com.google.firebase.MESSAGING_EVENT\" /></intent-filter>\n" +
                "        </service>\n    </application>",
        )
    check(text.contains("android.permission.INTERNET\" />") && text.contains("PushService")) { "communities manifest not generated" }
    out.parentFile.mkdirs()
    if (!out.exists() || out.readText() != text) out.writeText(text)
}

android {
    namespace = "app.smartconvo"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.smartconvo"
        minSdk = 26
        targetSdk = 36
        // One version for every DoRe app: design/version.json ("dore beta 0.8.0").
        @Suppress("UNCHECKED_CAST")
        val shared = groovy.json.JsonSlurper().parse(rootProject.file("design/version.json")) as Map<String, Any?>
        versionCode = (shared["versionCode"] as Number).toInt()
        versionName = shared["versionName"].toString()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        fun quoted(v: String?) = "\"" + (v ?: "").replace("\\", "").replace("\"", "") + "\""
        // Beta builds start with "Phone and dore cloud" selected. Set dore.betaCloudDefault=false before public launch
        // so neither storage choice is preselected (DPDP).
        buildConfigField("boolean", "BETA_CLOUD_DEFAULT", (findProperty("dore.betaCloudDefault") as String? ?: "true"))
        buildConfigField("String", "DORE_API_URL", quoted(findProperty("dore.apiUrl") as String?))
        for (k in listOf("PROJECT_ID", "SENDER_ID", "BUCKET", "APP_ID", "API_KEY", "WEB_CLIENT_ID")) {
            buildConfigField("String", "FIREBASE_$k", quoted(firebaseIds[k]))
        }
        // Phones: 64-bit ARM only. The x86_64 emulator builds pass -Psmartconvo.abis=x86_64, so the
        // 45 MB x86_64 ONNX Runtime library never ships to users. On other ABIs ONNX Runtime is absent
        // and the app falls back to keyword search (MeaningSearch catches the load failure).
        val abis = (findProperty("smartconvo.abis") as String?) ?: "arm64-v8a"
        ndk { abiFilters += abis.split(',').map { it.trim() } }
    }

    // The MiniLM model is opened by path after a one-time copy; keep it uncompressed in the APK.
    androidResources { noCompress += listOf("onnx") }

    // One fixed key for every APK when CI provides it (GitHub secrets DORE_KEYSTORE_*), so Google sign-in,
    // App Check and updates keep working. Without it, builds use the usual throwaway debug key.
    val doreKeystore = System.getenv("DORE_KEYSTORE_FILE")?.let { file(it) }?.takeIf { it.exists() }
    if (doreKeystore != null) {
        signingConfigs.create("dore") {
            storeFile = doreKeystore
            storePassword = System.getenv("DORE_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("DORE_KEY_ALIAS") ?: "dore"
            keyPassword = System.getenv("DORE_KEYSTORE_PASSWORD")
        }
    }

    buildTypes {
        debug {
            if (doreKeystore != null) signingConfig = signingConfigs.getByName("dore")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Installable test build: signed with the debug key until a release key exists.
            signingConfig = signingConfigs.getByName(if (doreKeystore != null) "dore" else "debug")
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
    if (communities) sourceSets["main"].manifest.srcFile(communitiesManifest)
    // The sample documents and question list shared with the engine's JVM suite (testdata/).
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

    // MiniLM meaning search on device (MIT). Same version as the engine's JVM tests.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:${providers.gradleProperty("onnxruntime.version").get()}")

    if (communities) {
        // BoM 34.0.0: newer Firebase libraries are built with Kotlin 2.4 metadata; this app compiles with Kotlin 2.2.
        implementation(platform("com.google.firebase:firebase-bom:34.0.0"))
        implementation("com.google.firebase:firebase-auth")
        implementation("com.google.firebase:firebase-messaging")
        implementation("com.google.firebase:firebase-analytics")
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

/**
 * Bundles the MiniLM files fetched by scripts/fetch-minilm.sh as assets/minilm/. Without them
 * the APK still builds and the app uses keyword search only.
 */
abstract class BundleMiniLm : DefaultTask() {
    @get:InputFiles @get:Optional abstract val modelFiles: ConfigurableFileCollection
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction fun copy() {
        val out = outputDir.get().asFile.resolve("minilm")
        out.deleteRecursively(); out.mkdirs()
        val present = modelFiles.files.filter { it.exists() }
        if (present.size < 2) logger.warn("MiniLM files not fetched (scripts/fetch-minilm.sh): this APK will use keyword search only.")
        else present.forEach { it.copyTo(out.resolve(it.name), overwrite = true) }
    }
}

val bundleMiniLm = tasks.register<BundleMiniLm>("bundleMiniLm") {
    modelFiles.from(rootProject.file("models/minilm/model.onnx"), rootProject.file("models/minilm/vocab.txt"))
}

/** Bundles the MobileBERT answer reader fetched by scripts/fetch-mobilebert.sh as assets/mobilebert/. */
abstract class BundleMobileBert : DefaultTask() {
    @get:InputFiles @get:Optional abstract val modelFiles: ConfigurableFileCollection
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction fun copy() {
        val out = outputDir.get().asFile.resolve("mobilebert")
        out.deleteRecursively(); out.mkdirs()
        val present = modelFiles.files.filter { it.exists() }
        if (present.size < 2) logger.warn("MobileBERT files not fetched (scripts/fetch-mobilebert.sh): this APK answers with sentence readers only.")
        else present.forEach { it.copyTo(out.resolve(it.name), overwrite = true) }
    }
}

val bundleMobileBert = tasks.register<BundleMobileBert>("bundleMobileBert") {
    modelFiles.from(rootProject.file("models/mobilebert/model.onnx"), rootProject.file("models/mobilebert/vocab.txt"))
}

androidComponents {
    onVariants { variant -> variant.sources.assets?.addGeneratedSourceDirectory(bundleMiniLm, BundleMiniLm::outputDir)
        variant.sources.assets?.addGeneratedSourceDirectory(bundleMobileBert, BundleMobileBert::outputDir)
    }
}
