import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// :tools:sim-runner — U5 of the headless-sim-harness plan. A JVM-only CLI that runs batches of
// complete AI-vs-AI battles headless (no Compose host, uncapped speed) and writes machine-readable
// logs for agentic analysis.
//
// This module is a DELIBERATE second composition root (see docs/ai_architecture.md): unlike the
// "only :composeApp wires :impl modules" rule, the runner depends directly on :features:game:impl
// because it drives the same simulation the game does — it is the harness, not a feature. It owns
// the headless recipe (HeadlessBattleHarness / BattleRecorder), lifted out of the game module's
// jvmTest, plus the batch CLI.
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    jvm()
    jvmToolchain(21)

    sourceSets {
        jvmMain.dependencies {
            implementation(project(":features:game:impl"))
            implementation(project(":components:game-core:api"))
            implementation(project(":components:preferences:api"))
            // GameStateManager's public constructor is typed with BattleTheme (from :components:design),
            // which :features:game:impl only depends on via `implementation` — so the harness needs it
            // on its own compile classpath to name DefaultBattleTheme.
            implementation(project(":components:design"))

            // BattleTheme (DefaultBattleTheme) is typed with androidx.compose.ui.graphics.Color, so
            // the harness needs the compose runtime/ui types on its compile classpath even though it
            // never composes anything.
            implementation(libs.compose.runtime)
            implementation(libs.compose.ui)

            // The engine + the two plugins the headless recipe registers (audio so Bullet.onAdded
            // doesn't throw; collision because the collision path IS the damage path).
            implementation(libs.kubriko.engine)
            implementation(libs.kubriko.plugin.audio)
            implementation(libs.kubriko.plugin.collision)

            implementation(libs.kotlinx.coroutines.core)
            // Dispatchers.setMain(Unconfined) — the recipe pumps the engine's Main-thread collectors
            // through the test main dispatcher (same mechanism as the game module's jvmTest).
            implementation(libs.kotlinx.coroutines.test)
        }
        jvmTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

// Run the batch CLI: ./gradlew :tools:sim-runner:run --args="--scenario demo-9v9 --seeds 0..99"
//
// A hand-rolled JavaExec (not the application/compose-desktop plugin) so we own the JVM args: the
// single-worker scheduler pins (see below) MUST be set before the coroutine scheduler initialises.
tasks.register<JavaExec>("run") {
    group = "application"
    description = "Run the headless battle batch runner (see --help)."
    val mainCompilation = kotlin.jvm().compilations.getByName("main")
    dependsOn(mainCompilation.compileTaskProvider)
    classpath(mainCompilation.output.allOutputs, mainCompilation.runtimeDependencyFiles)
    mainClass.set("jez.lastfleetprotocol.tools.simrunner.MainKt")
    // JavaExec defaults its working dir to this module's dir; run from the repo root instead so
    // --out and scenario file paths resolve relative to where the developer invokes gradlew.
    workingDir = rootProject.projectDir
    // Same single-worker recipe as jvmTest: one scheduler thread shared with the tick loop so engine
    // coroutines interleave only at suspension points, in queue order — the property that makes a
    // fixed (scenario, seed) replay byte-identically.
    jvmArgs(
        "-Dkotlinx.coroutines.scheduler.core.pool.size=1",
        "-Dkotlinx.coroutines.scheduler.max.pool.size=1",
    )
}

// The harness tests (moved here with the harness) need the same single-worker pin as the game
// module's jvmTest did.
tasks.withType<Test>().configureEach {
    systemProperty("kotlinx.coroutines.scheduler.core.pool.size", "1")
    systemProperty("kotlinx.coroutines.scheduler.max.pool.size", "1")
}
