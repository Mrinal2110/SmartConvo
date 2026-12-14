import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
}

// ONNX Runtime: the engine compiles against its Java API only. The app ships onnxruntime-android;
// JVM tests use the desktop build. Keep both versions equal (gradle.properties: onnxruntime.version).
val ortVersion = providers.gradleProperty("onnxruntime.version").get()

dependencies {
    compileOnly("com.microsoft.onnxruntime:onnxruntime:$ortVersion")
    testImplementation("com.microsoft.onnxruntime:onnxruntime:$ortVersion")
    // Reads the PDFs in testdata/ the way PDFBox-Android does on the phone (same 2.0.27 code line).
    testImplementation("org.apache.pdfbox:pdfbox:2.0.27")
    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

// testdata/ holds the sample documents and question list shared with the emulator tour.
sourceSets["test"].resources.srcDir(rootProject.file("testdata"))

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // MiniLM files fetched by scripts/fetch-minilm.sh. Model tests are skipped when absent,
    // unless -Psmartconvo.requireModel=true (CI), where a missing model fails the build.
    systemProperty("smartconvo.minilm.dir", rootProject.layout.projectDirectory.dir("models/minilm").asFile.absolutePath)
    systemProperty("smartconvo.mobilebert.dir", rootProject.layout.projectDirectory.dir("models/mobilebert").asFile.absolutePath)
    systemProperty("smartconvo.debugPdf", providers.gradleProperty("smartconvo.debugPdf").getOrElse(""))
    systemProperty("smartconvo.probeQ", providers.gradleProperty("smartconvo.probeQ").getOrElse(""))
    systemProperty("smartconvo.debugPage", providers.gradleProperty("smartconvo.debugPage").getOrElse("1"))
    systemProperty("smartconvo.layout", providers.gradleProperty("smartconvo.layout").getOrElse(""))
    // DoreDocTest writes each sample's DoRe JSON here (the reader scorer compares them with Docling/OpenDataLoader).
    systemProperty("smartconvo.doreOut", providers.gradleProperty("smartconvo.doreOut").getOrElse(""))
    systemProperty("smartconvo.realdocs.dir", providers.gradleProperty("smartconvo.realdocs").getOrElse(""))
    systemProperty("smartconvo.reader", providers.gradleProperty("smartconvo.reader").getOrElse(""))
    systemProperty("smartconvo.requireModel", providers.gradleProperty("smartconvo.requireModel").getOrElse("false"))
    inputs.files(rootProject.fileTree("models")).withPropertyName("minilm").withPathSensitivity(PathSensitivity.RELATIVE)
    testLogging.showStandardStreams = providers.gradleProperty("smartconvo.showTestOutput").isPresent
    testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
