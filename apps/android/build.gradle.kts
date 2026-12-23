plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    androidTarget()
    jvmToolchain(17)
    sourceSets {
        val androidMain by getting {
            dependencies {
                implementation(project(":core:model"))
                implementation(project(":core:data"))
                implementation(project(":core:playback"))
                implementation(project(":core:catalogue"))
                implementation(project(":core:import"))
                implementation(project(":core:lyrics"))
                implementation(project(":core:diag"))
                implementation(project(":core:design"))
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(libs.androidx.activity.compose)
            }
        }
    }
}

android {
    namespace = "com.venx.player.android"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.venx.player"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "2.0.0-P0"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
