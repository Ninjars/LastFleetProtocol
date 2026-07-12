import org.jetbrains.compose.desktop.application.dsl.TargetFormat

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKmpLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
//    alias(libs.plugins.composeHotReload)
    alias(libs.plugins.serialization)
    alias(libs.plugins.ksp)
}
kotlin {
    android {
        namespace = "jez.lastfleetprotocol.shared"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
    }

//    listOf(
//        iosX64(),
//        iosArm64(),
//        iosSimulatorArm64()
//    ).forEach {
//        it.binaries.framework {
//            baseName = "shared"
//        }
//    }


    jvm()
    jvmToolchain(21)

    sourceSets {
        androidMain.dependencies {
            implementation(libs.compose.uiToolingPreview)
        }
        commonMain.dependencies {
            implementation(project(":components:design"))
            implementation(project(":components:shared:api"))
            implementation(project(":components:game-core:api"))
            implementation(project(":components:game-core:impl"))
            implementation(project(":components:preferences:api"))
            implementation(project(":components:preferences:impl"))
            implementation(project(":features:splash:api"))
            implementation(project(":features:splash:impl"))
            implementation(project(":features:landing:api"))
            implementation(project(":features:landing:impl"))
            implementation(project(":features:game:api"))
            implementation(project(":features:game:impl"))
            implementation(project(":features:ship-builder:api"))
            implementation(project(":features:ship-builder:impl"))
            implementation(project(":features:scenario-builder:api"))
            implementation(project(":features:scenario-builder:impl"))

            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.compose.components.resources)
            implementation(libs.compose.uiToolingPreview)

            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
            implementation(libs.jetpack.navigation)
            implementation(libs.kotlinx.json)
            implementation(libs.kotlininject.runtime)
            implementation(libs.backhandler)

            implementation(libs.kubriko.engine)
            implementation(libs.kubriko.plugin.audio)
            implementation(libs.kubriko.plugin.collision)
            implementation(libs.kubriko.plugin.persistence)
            implementation(libs.kubriko.plugin.pointer)
            implementation(libs.kubriko.plugin.sprites)
            implementation(libs.kubriko.tool.logger)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
        }
        jvmMain.dependencies {
            implementation(compose.desktop.currentOs)
            implementation(libs.kotlinx.coroutinesSwing)
        }
    }
}

dependencies {
    // kotlin-inject KSP runs per-platform only; kspCommonMainMetadata cannot
    // resolve @Qualifier annotations across KMP module boundaries.
    add("kspJvm", libs.kotlininject.compiler)
    add("kspAndroid", libs.kotlininject.compiler)
//    add("kspIosX64", libs.kotlininject.compiler)
//    add("kspIosArm64", libs.kotlininject.compiler)
//    add("kspIosSimulatorArm64", libs.kotlininject.compiler)
}

compose.desktop {
    application {
        mainClass = "jez.lastfleetprotocol.MainKt"

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Msi, TargetFormat.Deb)
            packageName = "jez.lastfleetprotocol"
            packageVersion = "1.0.0"
        }
    }
}

// Asset export (Item A): inject the repo root as a JVM system property only on the
// Compose Desktop `run` task so RepoExporter knows where to write committed assets when
// the dev runs `./gradlew :composeApp:run`. Configuring this on the application block
// instead would leak rootDir into packaged distributables (.dmg/.msi/.deb) — RepoExporter's
// sentinel check would still close the gate on a fresh machine, but the dev's local path
// would be embedded in the distributable. The run-task approach keeps shipped artefacts
// clean.
//
// The Compose Desktop plugin creates the `run` task lazily; matchByName + configureEach
// defers configuration to when the task is actually realized, so this works regardless of
// task-registration order.
tasks.matching { it.name == "run" }.configureEach {
    (this as? JavaExec)?.jvmArgs("-Dlfp.repo.root=${rootDir.absolutePath}")
}
