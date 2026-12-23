plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    testImplementation(project(":core:model"))
    testImplementation(project(":core:data"))
    testImplementation(project(":core:playback"))
    testImplementation(project(":core:catalogue"))
    testImplementation(project(":core:import"))
    testImplementation(project(":core:lyrics"))
    testImplementation(project(":core:diag"))
    testImplementation(project(":core:design"))
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.test {
    useJUnit()
    testLogging { events("passed", "failed", "skipped") }
}
