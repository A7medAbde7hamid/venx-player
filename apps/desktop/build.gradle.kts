plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    jvm()
    jvmToolchain(17)
    sourceSets {
        val jvmMain by getting {
            dependencies {
                implementation(project(":core:model"))
                implementation(project(":core:data"))
                implementation(project(":core:playback"))
                implementation(project(":core:catalogue"))
                implementation(project(":core:import"))
                implementation(project(":core:lyrics"))
                implementation(project(":core:diag"))
                implementation(project(":core:design"))
                implementation(compose.desktop.currentOs)
                // Main.kt uses material3 Text; currentOs does not bring material3 with it.
                implementation(compose.material3)
            }
        }
    }
}

compose.desktop {
    application {
        mainClass = "com.venx.player.desktop.MainKt"
    }
}
