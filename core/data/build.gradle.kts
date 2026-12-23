plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.sqldelight)
}

kotlin {
    jvm()
    jvmToolchain(17)
    sourceSets {
        commonMain.dependencies {
            // Flow is a coroutines type; the module does not compile without this.
            implementation(libs.kotlinx.coroutines.core)
            implementation(project(":core:model"))
            // The generated VenxDatabase and its queries.
            implementation(libs.sqldelight.runtime)
        }
        commonTest.dependencies {
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.junit)
        }
        jvmTest.dependencies {
            // JdbcSqliteDriver over the SQLite build xerial bundles. JVM tests only:
            // the Android driver is constructed in apps:android at W1.
            implementation(libs.sqldelight.sqlite.driver)
        }
    }
}

sqldelight {
    databases {
        create("VenxDatabase") {
            packageName.set("com.venx.player.data.db")
            // generateCommonMainVenxDatabaseSchema writes <version>.db here. 1.db is
            // checked in and was generated from this schema by that task, so
            // verifyCommonMainVenxDatabaseMigration has a previous-version fixture to
            // migrate from once a 1.sqm exists. There is no 1.sqm and no version 2 in
            // this wave, so that check currently proves the task runs and nothing more.
            schemaOutputDirectory.set(file("src/commonMain/sqldelight/databases"))
        }
    }
}
