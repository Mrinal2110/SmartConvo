import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.Random
import java.util.zip.GZIPOutputStream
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

dependencies {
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
    systemProperty("smartconvo.debugPdf", providers.gradleProperty("smartconvo.debugPdf").getOrElse(""))
    systemProperty("smartconvo.probeQ", providers.gradleProperty("smartconvo.probeQ").getOrElse(""))
    systemProperty("smartconvo.debugPage", providers.gradleProperty("smartconvo.debugPage").getOrElse("1"))
    systemProperty("smartconvo.layout", providers.gradleProperty("smartconvo.layout").getOrElse(""))
    // DoreDocTest can write each sample's DoRe JSON here for inspection.
    systemProperty("smartconvo.doreOut", providers.gradleProperty("smartconvo.doreOut").getOrElse(""))
    systemProperty("smartconvo.realdocs.dir", providers.gradleProperty("smartconvo.realdocs").getOrElse(""))
    testLogging.showStandardStreams = providers.gradleProperty("smartconvo.showTestOutput").isPresent
    testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}

// The engine's lists go into the app packed (engine/knowledge/Packed.kt reads them back and must match this). The readable
// files stay in src/main/resources/knowledge.
tasks.processResources {
    doLast {
        val from = destinationDir.resolve("knowledge")
        val to = destinationDir.resolve("d").apply { mkdirs() }
        from.listFiles().orEmpty().forEach { f ->
            val hash = MessageDigest.getInstance("SHA-256").digest(f.name.toByteArray())
            val plain = f.readBytes()
            val bytes = if (f.name.endsWith(".gz")) plain
                else ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(plain) } }.toByteArray()
            val key = ByteArray(bytes.size)
            Random(hash.drop(6).take(8).fold(0L) { a, b -> (a shl 8) or (b.toLong() and 0xff) }).nextBytes(key)
            to.resolve(hash.take(6).joinToString("") { "%02x".format(it) }).writeBytes(ByteArray(bytes.size) { (bytes[it].toInt() xor key[it].toInt()).toByte() })
        }
        from.deleteRecursively()
    }
}
