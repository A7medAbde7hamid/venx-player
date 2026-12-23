plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    jvm()
    jvmToolchain(17)
    sourceSets {
        commonMain.dependencies {
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.junit)
        }
    }
}

// CorpusModelTest reads the recorded parity corpus from docs/venx2/corpus/out/,
// so the test needs the repository root whatever the working directory is.
tasks.withType<Test>().configureEach {
    systemProperty("venxRoot", rootProject.projectDir.absolutePath)
}
