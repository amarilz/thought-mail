import org.gradle.api.logging.Logging
import org.gradle.api.tasks.testing.AbstractTestTask
import org.gradle.api.tasks.testing.TestDescriptor
import org.gradle.api.tasks.testing.TestListener
import org.gradle.api.tasks.testing.TestResult
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidMultiplatformLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "Shared"
            isStatic = true
        }
    }
    android {
        namespace = "com.amarildo.thoughtmail.shared"
        compileSdk {
            version = release(libs.versions.android.compileSdk.get().toInt()) {
                minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.android.minSdk.get().toInt()
        compilerOptions {
            jvmTarget = JvmTarget.JVM_11
        }
        androidResources {
            enable = true
        }
        withHostTest {
            isIncludeAndroidResources = true
        }
        withDeviceTestBuilder {
            sourceSetTreeName = "test"
        }.configure {
            instrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        }
    }
    sourceSets {
        androidMain.dependencies {
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.compose.uiTooling)
        }
        commonMain.dependencies {
            implementation("com.squareup.okio:okio:3.18.2")
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.uiToolingPreview)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        getByName("androidDeviceTest").dependencies {
            implementation(libs.androidx.testRunner)
        }
    }
}

dependencies {
    androidRuntimeClasspath(libs.compose.uiTooling)
}

class UnitTestProgress(private val platform: String) : TestListener {
    override fun beforeSuite(suite: TestDescriptor) {
        if (suite.parent == null) {
            Logging.getLogger(UnitTestProgress::class.java).lifecycle("[$platform unit] Running shared tests")
        }
    }

    override fun beforeTest(test: TestDescriptor) = Unit

    override fun afterTest(test: TestDescriptor, result: TestResult) {
        val name = test.className?.substringAfterLast('.')?.let { "$it.${test.name}" } ?: test.name
        val outcome = when (result.resultType) {
            TestResult.ResultType.SUCCESS -> "PASSED"
            TestResult.ResultType.FAILURE -> "FAILED"
            TestResult.ResultType.SKIPPED -> "SKIPPED"
        }
        val duration = result.endTime - result.startTime
        Logging.getLogger(UnitTestProgress::class.java).lifecycle("[$platform unit] $name\n\t$outcome ($duration ms)")
    }

    override fun afterSuite(suite: TestDescriptor, result: TestResult) {
        if (suite.parent == null) {
            Logging.getLogger(UnitTestProgress::class.java).lifecycle(
                "[$platform unit] ${result.testCount} tests · ${result.successfulTestCount} passed · " +
                    "${result.failedTestCount} failed · ${result.skippedTestCount} skipped",
            )
        }
    }
}

tasks.withType<AbstractTestTask>().configureEach {
    val platform = when (name) {
        "testAndroidHostTest" -> "Android"
        "iosSimulatorArm64Test" -> "iOS"
        else -> return@configureEach
    }
    addTestListener(UnitTestProgress(platform))
    // Execute the unit tests on each verification run while retaining incremental compilation.
    outputs.upToDateWhen { false }
}
