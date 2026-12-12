import org.gradle.api.file.ConfigurableFileCollection
import org.gradle.api.file.DirectoryProperty

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.smartconvo"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.smartconvo"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Phones: 64-bit ARM only. The x86_64 emulator builds pass -Psmartconvo.abis=x86_64, so the
        // 45 MB x86_64 ONNX Runtime library never ships to users. On other ABIs ONNX Runtime is absent
        // and the app falls back to keyword search (MeaningSearch catches the load failure).
        val abis = (findProperty("smartconvo.abis") as String?) ?: "arm64-v8a"
        ndk { abiFilters += abis.split(',').map { it.trim() } }
    }

    // The MiniLM model is opened by path after a one-time copy; keep it uncompressed in the APK.
    androidResources { noCompress += listOf("onnx") }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            // Installable test build: signed with the debug key until a release key exists.
            signingConfig = signingConfigs.getByName("debug")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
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
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.4")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")

    // Text-PDF extraction on device (Apache 2.0).
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    // OCR for scanned pages: ML Kit text recognition, bundled Latin model (works offline, no Play services).
    implementation("com.google.mlkit:text-recognition:16.0.1")

    // MiniLM meaning search on device (MIT). Same version as the engine's JVM tests.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:${providers.gradleProperty("onnxruntime.version").get()}")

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
