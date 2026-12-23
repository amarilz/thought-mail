plugins {
    // this is necessary to avoid the plugins to be loaded multiple times
    // in each subproject's classloader
    alias(libs.plugins.androidApplication) apply false
    alias(libs.plugins.androidMultiplatformLibrary) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.composeCompiler) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
}

tasks.register<Exec>("iosIntegrationTest") {
    group = "verification"
    description = "Runs shared tests, capture UI tests and queue-to-SMTP integration tests on iOS."
    dependsOn(":shared:iosSimulatorArm64Test", ":shared:linkDebugFrameworkIosSimulatorArm64")
    commandLine(layout.projectDirectory.file("iosApp/run-integration-tests.sh").asFile)
    providers.gradleProperty("iosSimulator").orNull?.let { args(it) }
}
