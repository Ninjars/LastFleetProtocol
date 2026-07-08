package jez.lastfleetprotocol.prototype.utils.export

import me.tatarka.inject.annotations.Inject

/**
 * Gate for surfacing dev-only tooling on consumer screens (e.g., the
 * "Scenario Builder (dev)" link on the landing screen) and the in-game debug
 * overlay. The gate's value is fixed for the process lifetime — read once at
 * VM init and frozen into state, no live updating required.
 *
 * Future dev tools that don't need repo-write can depend on `DevToolsGate`
 * directly and a different impl can swap in without restructuring the
 * consumer side.
 */
interface DevToolsGate {
    val isAvailable: Boolean
}

@Inject
class DevToolsGateImpl(
    private val repoExporter: RepoExporter,
) : DevToolsGate {
    // RELEASE TODO: dev tools / debug mode currently default ON so they surface
    // in any run (not just runs where the repo root resolves). Before shipping a
    // public release, change this to `repoExporter.isAvailable` (or `false`) so
    // debug tooling stays hidden from players.
    override val isAvailable: Boolean
        get() = DEV_TOOLS_DEFAULT_ON || repoExporter.isAvailable

    private companion object {
        const val DEV_TOOLS_DEFAULT_ON = true
    }
}
