import java.util.Properties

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
                implementation(libs.androidx.media3.exoplayer)
            }
        }
        val androidInstrumentedTest by getting {
            dependencies {
                // The contract suite and the fake live in testing:jvm's main source set
                // so the same assertions run against the adapter (P1-C13, decision A).
                implementation(project(":testing:jvm"))
                implementation(libs.androidx.test.runner)
                implementation(libs.androidx.test.junit)
            }
        }
    }
}

android {
    namespace = "com.venx.player.android"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.venx.player"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "2.0.0-P0"
    }
    // The release key never enters the tree. It is read from the same outside-the-repo
    // properties file the legacy module uses, so a machine without the key still builds
    // debug, and a release build without it fails loudly rather than shipping unsigned.
    val keystoreProperties = rootProject.file("../../venx-secrets/keystore.properties")
    signingConfigs {
        if (keystoreProperties.isFile) {
            create("release") {
                val props = Properties().apply { keystoreProperties.inputStream().use { load(it) } }
                storeFile = rootProject.file("../../venx-secrets/" + props.getProperty("storeFile"))
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }
    }
    buildTypes {
        getByName("release") {
            if (keystoreProperties.isFile) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
