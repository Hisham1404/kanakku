// Plugins are declared here once, with their versions, and applied in each module.
// AGP 9 compiles Kotlin itself, so there is no org.jetbrains.kotlin.android plugin.
// Declaring kotlin-jvm here also lifts the Kotlin Gradle plugin that AGP brings to the catalog version.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.room3) apply false
}
