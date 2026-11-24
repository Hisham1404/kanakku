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
    // Reads the bundled merchant dictionary (src/main/resources/merchants.json). The tests use it too.
    implementation(libs.kotlinx.serialization.json)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlin.test)
    testRuntimeOnly(libs.junit.platform.launcher)
}

val privateDir: String = rootProject.layout.projectDirectory.dir("private").asFile.absolutePath

// Settings for both test tasks: the normal one and the Android-like one below.
tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    // Real SMS live in private/, which is never committed. Tests that read them skip
    // themselves when the folder is missing, for example on another computer.
    systemProperty("kanakku.privateDir", privateDir)
    // Run again when the private corpus or private/ledger-config.json (your own names and UPI
    // IDs, read by the ledger report) changes, and never put results that came from real
    // messages into Gradle's build cache.
    inputs.files(fileTree(privateDir) { include("corpus/**", "ledger-config.json") })
        .withPropertyName("privateInputs")
        .withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.cacheIf { false }
    testLogging {
        events("failed")
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
    }
}

// The whole parser test suite again, reading regex classes the way the phone does.
// Android's regex engine reads \w, \W, \b, \d and \s by Unicode rules and the JVM by ASCII, so
// a pattern can pass here and fail on the phone. With kanakku.regex=android, parserRegex() puts
// Java's (?U) flag in front of every pattern, which is close to the phone's rules. In this run
// PrivateCorpusTest writes parser-coverage-android.md and parser-outcomes-android.txt to
// private/reports instead, and fails when it decided any real message differently from the
// normal run, which writes its own files first.
//
// A --tests option applies only to the task just before it on the command line, so
// `.\gradlew.bat :parser:test --tests "*FixtureTest*"` alone would leave this run unfiltered: it
// would run every test, and PrivateCorpusTest would compare with files the normal run did not
// write this time. So this run takes the same --tests patterns, written "--tests X" or
// "--tests=X". A run without --tests runs every test in both. zipWithNext() pairs each
// command-line word with the one after it.
val testPatterns: List<String> = gradle.startParameter.taskRequests.flatMap { request ->
    request.args.zipWithNext().filter { it.first == "--tests" }.map { it.second } +
        request.args.filter { it.startsWith("--tests=") }.map { it.removePrefix("--tests=") }
}

// `by tasks.registering(Test::class)` declares the task; Gradle creates it only when it is needed.
val androidLikeTest by tasks.registering(Test::class) {
    description = "Runs the parser tests again with Android-like (Unicode) regex classes."
    group = "verification"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    systemProperty("kanakku.regex", "android")
    filter { testPatterns.forEach { includeTestsMatching(it) } }
    mustRunAfter(tasks.test)
}

// ".\gradlew.bat :parser:test" runs both. The Android-like run always follows the normal one,
// even when the normal one fails, and the build fails if either fails.
tasks.test {
    finalizedBy(androidLikeTest)
}
