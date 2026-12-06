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
    testImplementation(kotlin("test"))
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // MiniLM files fetched by scripts/fetch-minilm.sh. Model tests are skipped when absent,
    // unless -Psmartconvo.requireModel=true (CI), where a missing model fails the build.
    systemProperty("smartconvo.minilm.dir", rootProject.layout.projectDirectory.dir("models/minilm").asFile.absolutePath)
    systemProperty("smartconvo.mobilebert.dir", rootProject.layout.projectDirectory.dir("models/mobilebert").asFile.absolutePath)
    // Rephraser evaluation (scripts/fetch-rephraser.sh <name>; -Psmartconvo.rephraser=<name>).
    val rephraser = providers.gradleProperty("smartconvo.rephraser").getOrElse("")
    systemProperty("smartconvo.rephraser.name", rephraser)
    systemProperty("smartconvo.rephraser.dir", rootProject.layout.projectDirectory.dir("models/rephraser/$rephraser").asFile.absolutePath)
    systemProperty("smartconvo.rephraser.out", layout.buildDirectory.dir("rephrase").get().asFile.absolutePath)
    systemProperty("smartconvo.rephraser.external", providers.gradleProperty("smartconvo.rephraser.external").getOrElse(""))
    if (rephraser.isNotEmpty()) maxHeapSize = "2g"
    systemProperty("smartconvo.requireModel", providers.gradleProperty("smartconvo.requireModel").getOrElse("false"))
    inputs.files(rootProject.fileTree("models")).withPropertyName("minilm").withPathSensitivity(PathSensitivity.RELATIVE)
    testLogging.showStandardStreams = providers.gradleProperty("smartconvo.showTestOutput").isPresent
    testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
