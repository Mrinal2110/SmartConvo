plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

/*
 * Admin DORE v1: a small staff-only Android app for the DoRe Console API (Cloud Run dore-admin-api,
 * /v1/admin/...). It is its own app (app.smartconvo.admin), so it installs next to DoRe.
 *
 * Firebase ids come from admin/google-services.json (CI writes it from vars.DORE_GOOGLE_SERVICES_JSON,
 * the same file as DoRe's once app.smartconvo.admin is added to the Firebase project). If the file has no
 * client for app.smartconvo.admin yet, the DoRe client's ids are used so the build still works, but Google
 * sign-in needs app.smartconvo.admin registered with the signing key's SHA-1 (Firebase console > Project
 * settings > Add app > Android).
 * The API address: -Pdore.adminApiUrl=https://dore-admin-api-....run.app
 */
val adminPackage = "app.smartconvo.admin"
val firebaseIds: Map<String, String> = run {
    val f = file("google-services.json")
    if (!f.exists()) return@run emptyMap()
    @Suppress("UNCHECKED_CAST")
    val json = groovy.json.JsonSlurper().parse(f) as Map<String, Any?>
    val info = json["project_info"] as Map<String, Any?>
    val clients = json["client"] as List<Map<String, Any?>>
    fun pkg(c: Map<String, Any?>) = ((c["client_info"] as Map<*, *>)["android_client_info"] as Map<*, *>)["package_name"]
    val own = clients.firstOrNull { pkg(it) == adminPackage }
    val client = own ?: clients.firstOrNull { pkg(it) == "app.smartconvo" } ?: return@run emptyMap()
    if (own == null) logger.warn("admin: google-services.json has no $adminPackage client; using app.smartconvo's ids. Register $adminPackage in Firebase for Google sign-in.")
    val oauth = clients.flatMap { (it["oauth_client"] as List<Map<String, Any?>>?).orEmpty() }
    mapOf(
        "PROJECT_ID" to info["project_id"].toString(),
        "SENDER_ID" to info["project_number"].toString(),
        "APP_ID" to (client["client_info"] as Map<*, *>)["mobilesdk_app_id"].toString(),
        "API_KEY" to ((client["api_key"] as List<Map<*, *>>).first()["current_key"]).toString(),
        "WEB_CLIENT_ID" to (oauth.firstOrNull { it["client_type"].toString() == "3" }?.get("client_id") ?: "").toString(),
        "REGISTERED" to (own != null).toString(),
    )
}

android {
    namespace = adminPackage
    compileSdk = 36

    defaultConfig {
        applicationId = adminPackage
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        fun quoted(v: String?) = "\"" + (v ?: "").replace("\\", "").replace("\"", "") + "\""
        buildConfigField("String", "ADMIN_API_URL", quoted((findProperty("dore.adminApiUrl") as String?)?.trimEnd('/')))
        buildConfigField("String", "WEB_CLIENT_ID", quoted(firebaseIds["WEB_CLIENT_ID"].orEmpty()
            .ifEmpty { (findProperty("dore.webClientId") as String?).orEmpty() }))
        for (k in listOf("PROJECT_ID", "SENDER_ID", "APP_ID", "API_KEY")) {
            buildConfigField("String", "FIREBASE_$k", quoted(firebaseIds[k]))
        }
        buildConfigField("boolean", "FIREBASE_REGISTERED", (firebaseIds["REGISTERED"] == "true").toString())
    }

    // The same fixed DoRe key as the main app when CI provides it (GitHub secrets DORE_KEYSTORE_*).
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
            signingConfig = signingConfigs.getByName(if (doreKeystore != null) "dore" else "debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true; buildConfig = true }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.10.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.11.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // Same Firebase BoM as the main app (Kotlin 2.2 compatible).
    implementation(platform("com.google.firebase:firebase-bom:34.0.0"))
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-appcheck-playintegrity")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")
}
