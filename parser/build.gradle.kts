import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The parser is plain Kotlin on the JVM: no Android, so its tests run on the laptop in seconds.
plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.serialization.json)
    testRuntimeOnly(libs.junit.platform.launcher)
}

val privateDir: String = rootProject.layout.projectDirectory.dir("private").asFile.absolutePath

tasks.test {
    useJUnitPlatform()
    // Real SMS live in private/, which is never committed. Tests that read them skip
    // themselves when the folder is missing, for example on another computer.
    systemProperty("kanakku.privateDir", privateDir)
    // Run again when the private corpus changes, and never put results that came from real
    // messages into Gradle's build cache.
    inputs.files(fileTree("$privateDir/corpus")).withPropertyName("privateCorpus").withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.cacheIf { false }
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}
