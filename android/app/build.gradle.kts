plugins {
    alias(libs.plugins.android)
    alias(libs.plugins.kotlin)
    alias(libs.plugins.compose)
}

android {
    namespace = "org.openfy.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "org.openfy.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures { compose = true }
    sourceSets["main"].apply {
        java.srcDir("../native/kotlin")
        jniLibs.srcDir("../native/jniLibs")
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(platform(libs.bom))
    implementation(libs.material)
    implementation(libs.icons)
    implementation(libs.activity)
    implementation(libs.lifecycle)
    implementation(libs.runtime)
    implementation(libs.session)
    implementation(libs.player)
    implementation("${libs.jna.get()}@aar")
    implementation(libs.coil)
    implementation(libs.palette)
}

tasks.named("preBuild") {
    doFirst {
        check(file("../native/kotlin/uniffi/openfy_ffi/openfy_ffi.kt").isFile &&
            fileTree("../native/jniLibs").matching { include("*/libopenfy_ffi.so") }.files.isNotEmpty()) {
            "Run android/build-rust.ps1 before assembling OpenFy"
        }
    }
}
