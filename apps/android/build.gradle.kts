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
                // The session library, so a MediaSessionService can be built on top of the same
                // player. Declared here with nothing using it yet on purpose: the branch that adds
                // the service cannot compile without it, and a dependency that has to be added by
                // the branch that needs it is a dependency that gets added with no verification
                // metadata and a red build.
                implementation(libs.androidx.media3.session)
                // The screens use the rounded Material icon set, which is not in the core icon
                // artifact Compose ships by default.
                implementation(compose.materialIconsExtended)
            }
        }
        val androidInstrumentedTest by getting {
            dependencies {
                // The contract suite and the fake live in testing:jvm's main source set
                // so the same assertions run against the adapter (P1-C13, decision A).
                implementation(project(":testing:jvm"))
                implementation(libs.androidx.test.runner)
                implementation(libs.androidx.test.junit)
                // Drives the real screens by their text in the screenshot test, so a tap is
                // named rather than a coordinate.
                implementation(libs.androidx.compose.ui.test.junit4)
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
        getByName("debug") {
            // A phone has to be able to say which build it is running. The version name carries
            // the commit the APK was built from, read from git at configuration time, so a debug
            // install can be matched to a commit without trusting anyone's memory.
            val commit = providers.exec {
                commandLine("git", "rev-parse", "--short=7", "HEAD")
                workingDir = rootProject.projectDir
            }.standardOutput.asText.get().trim()
            versionNameSuffix = "-$commit-debug"
            // Minified on purpose. The APK that reaches a phone is the APK the instrumented suite
            // runs against, so a smaller build cannot be a different build from the tested one.
            // R8 also strips the thousands of unused icon classes the extended Material set brings
            // in, and those classes are where this app's size actually goes.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // The test APK is minified with the app, so it needs its own rules: androidx.test
            // references errorprone annotations that only exist at compile time.
            testProguardFiles("proguard-test-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
