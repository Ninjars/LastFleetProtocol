plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidKmpLibrary)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.serialization)
    alias(libs.plugins.ksp)
}

kotlin {
    android {
        namespace = "jez.lastfleetprotocol.components.gamecore.impl"
        compileSdk = libs.versions.android.compileSdk.get().toInt()
        minSdk = libs.versions.android.minSdk.get().toInt()
    }
    jvm()
    jvmToolchain(21)

    sourceSets {
        commonMain.dependencies {
            implementation(project(":components:game-core:api"))
            implementation(project(":features:game:impl"))
            implementation(project(":components:preferences:api"))
            implementation(project(":components:design"))
            implementation(project(":components:shared:api"))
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
            implementation(libs.kubriko.plugin.keyboard)
            implementation(libs.kubriko.plugin.particles)
            implementation(libs.kubriko.plugin.persistence)
            implementation(libs.kubriko.plugin.pointer)
            implementation(libs.kubriko.plugin.shaders)
            implementation(libs.kubriko.plugin.sprites)
            implementation(libs.kubriko.tool.logger)
            implementation(libs.kubriko.tool.ui.components)
        }
        androidMain.dependencies {
            implementation(libs.compose.uiToolingPreview)
        }
    }
}

dependencies {
    kspCommonMainMetadata(libs.kotlininject.compiler)
    add("kspJvm", libs.kotlininject.compiler)
    add("kspAndroid", libs.kotlininject.compiler)
}
