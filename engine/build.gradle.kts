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
    // DoreDocTest writes each sample's DoRe JSON here (the reader scorer compares them with Docling/OpenDataLoader).
    systemProperty("smartconvo.doreOut", providers.gradleProperty("smartconvo.doreOut").getOrElse(""))
    systemProperty("smartconvo.realdocs.dir", providers.gradleProperty("smartconvo.realdocs").getOrElse(""))
    testLogging.showStandardStreams = providers.gradleProperty("smartconvo.showTestOutput").isPresent
    testLogging { events("failed"); exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL }
}
