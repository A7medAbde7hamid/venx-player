plugins {
    alias(libs.plugins.kotlin.jvm)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    // main carries the engine contract suite and the fake, so the app's instrumented
    // tests can run the same assertions against the real adapter.
    api(project(":core:model"))
    implementation(project(":core:data"))
    implementation(project(":core:playback"))
    implementation(project(":core:catalogue"))
    implementation(project(":core:import"))
    implementation(project(":core:lyrics"))
    implementation(project(":core:diag"))
    implementation(project(":core:design"))
    api(libs.junit)
    implementation(libs.kotlinx.coroutines.core)
    testImplementation(libs.kotlinx.coroutines.test)
}

tasks.test {
    useJUnit()
    testLogging { events("passed", "failed", "skipped") }
}
