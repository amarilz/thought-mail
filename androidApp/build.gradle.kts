import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_11
    }
}
dependencies {
    androidTestImplementation(libs.androidx.testRunner)
    implementation(project(":shared"))

    implementation(libs.androidx.activity.compose)

    implementation(libs.compose.uiToolingPreview)
    debugImplementation(libs.compose.uiTooling)
}

val asrOutput = layout.buildDirectory.dir("asr")
val buildAsr by tasks.registering(Exec::class) {
    val ndk = androidComponents.sdkComponents.ndkDirectory
    workingDir(rootDir)
    inputs.dir(rootDir.resolve("native"))
    outputs.dir(asrOutput)
    commandLine("bash", "native/build.sh", "android", asrOutput.get().asFile, ndk.get().asFile)
}

tasks.named("preBuild").configure { dependsOn(buildAsr) }

android {
    ndkVersion = "28.2.13676358"
    sourceSets.getByName("main") {
        assets.srcDir(asrOutput.get().dir("assets").asFile)
        jniLibs.srcDir(asrOutput.get().dir("jni").asFile)
    }
    namespace = "com.amarildo.thoughtmail"
    compileSdk {
        version = release(libs.versions.android.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
        }
    }

    defaultConfig {
        ndk.abiFilters += "arm64-v8a"
        testInstrumentationRunner = "com.amarildo.thoughtmail.ProgressAndroidJUnitRunner"
        applicationId = "com.amarildo.thoughtmail"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 2
        versionName = "1.0.1"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    if (providers.gradleProperty("thoughtmail.integration").orNull == "true") {
        testBuildType = "integration"
    }
    buildTypes {
        create("integration") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".integration"
            matchingFallbacks += "debug"
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
    }
}
