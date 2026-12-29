plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    jvm()
    jvmToolchain(17)
    sourceSets {
        commonMain.dependencies {
            implementation(project(":core:model"))
            implementation(project(":core:data"))
            // The transport is a suspend function on an IO dispatcher, and the fetcher is a
            // suspend pipeline: both are coroutines types, and the module does not compile
            // without this.
            implementation(libs.kotlinx.coroutines.core)
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.junit)
        }
    }
}

// The sidecar reader's file-name matching is tested against real Arabic file names, and a JVM
// started without a UTF-8 locale cannot create them at all: sun.jnu.encoding decides how the
// filesystem encodes a name, and it is read once at startup from the process locale. Pinning it
// here means the suite proves the same thing on a developer's machine as it does in CI, instead of
// passing or failing on whatever LANG the shell happened to export.
tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
    environment("LANG", "C.UTF-8")
    environment("LC_ALL", "C.UTF-8")
}
