// VENX 2.0 root build (P0). Additive: it never includes the existing Capacitor
// application under android/, which keeps its own build and its own wrapper.
pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "venx2"

include(
    ":core:model",
    ":core:data",
    ":core:playback",
    ":core:catalogue",
    ":core:import",
    ":core:lyrics",
    ":core:diag",
    ":core:design",
    ":apps:android",
    ":apps:desktop",
    ":testing:jvm",
)
