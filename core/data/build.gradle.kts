plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

kotlin {
    jvm()
    jvmToolchain(17)
    sourceSets {
        commonMain.dependencies {
            // Flow is a coroutines type; the module does not compile without this.
            implementation(libs.kotlinx.coroutines.core)
            implementation(project(":core:model"))
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.junit)
        }
    }
}
