package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.SceneOffsetSerializer
import kotlinx.serialization.Serializable

/**
 * A named, persistable battle composition: the slot layout the dev wants to
 * launch into the game. Saved as JSON in app-data; loaded by the scenario
 * builder; converted into the spawn-loop's input by [GameStateManager].
 *
 * `formatVersion` follows the same rule as `ShipDesign.formatVersion`: bump on
 * any breaking schema change, and version-detection lives at the read site.
 *
 * The `terrain` field is reserved for Item F (terrain placement). v1 always
 * defaults to an empty list and the scenario-builder UI does not expose it.
 */
@Serializable
data class Scenario(
    val name: String,
    val formatVersion: Int = CURRENT_VERSION,
    val slots: List<SpawnSlotConfig> = emptyList(),
    val terrain: List<TerrainConfig> = emptyList(),
    /**
     * Optional per-side battleplan assignment (Phase 4 — doctrine layer). `null` = no doctrine on
     * either side (the shipped default: passive / human-commanded). **Additive and nullable — does
     * NOT bump [formatVersion]:** `requireSupportedVersion` is exact-match, so a bump would reject the
     * whole test-locked v2 corpus. A legacy v2 scenario with no doctrine block decodes to `null`
     * (back-compat), and `encodeDefaults = false` keeps the field out of doctrine-free JSON so the
     * on-disk bytes of existing scenarios are unchanged (R7).
     */
    val battleplans: BattleplanAssignment? = null,
) {
    companion object {
        /**
         * Bumped 1 → 2 in Phase 2 ("The Admiral's Hand"): [SpawnSlotConfig] gained
         * `squadronId` / `squadronRole` so slots can declare squadron membership by
         * stable id (never list index/name). Legacy v1 scenarios are rejected at the
         * load boundary by [requireSupportedVersion] — they predate squadron grouping
         * and must be re-authored, not silently up-converted.
         */
        const val CURRENT_VERSION: Int = 2
    }
}

/**
 * Reject a [Scenario] whose [Scenario.formatVersion] is not the current supported
 * version at the **load boundary** (see `FileScenarioRepository.load`). Mirrors
 * `ShipDesign.requireSupportedVersion`: version-detection lives at the read site, and a
 * legacy format fails loudly with a clear message rather than being silently mis-parsed.
 *
 * @param source human-readable origin (file name / path) for the error message.
 */
fun Scenario.requireSupportedVersion(source: String): Scenario {
    if (formatVersion == Scenario.CURRENT_VERSION) return this
    throw ScenarioLoadError.UnsupportedFormat(
        source = source,
        scenarioName = name,
        actualVersion = formatVersion,
        supportedVersion = Scenario.CURRENT_VERSION,
    )
}

/**
 * Load-time failures for [Scenario]. Sibling to `ShipDesignLoadError`; an
 * [IllegalArgumentException] so existing decode-time catch sites keep working.
 */
sealed class ScenarioLoadError(message: String) : IllegalArgumentException(message) {
    data class UnsupportedFormat(
        val source: String,
        val scenarioName: String,
        val actualVersion: Int,
        val supportedVersion: Int,
    ) : ScenarioLoadError(
        "Unsupported scenario formatVersion=$actualVersion for '$scenarioName' from $source. " +
            "Current supported version is $supportedVersion; re-author or re-export this scenario.",
    )
}

/**
 * Public, serializable shape of a single spawn slot: which design to load,
 * where to place it, which team owns it, whether AI drives it, and which
 * draw-order layer it renders into.
 *
 * Replaces the previously-private `SpawnSlot` data class inside
 * `GameStateManager`. Consumed directly by `GameStateManager.startScene`.
 *
 * `teamId` values must match the team constants `Ship.TEAM_PLAYER` ("player")
 * and `Ship.TEAM_ENEMY` ("enemy") to participate in spawn / target wiring.
 * `drawOrder` mirrors `DrawOrder.PLAYER_SHIP` (10f) / `DrawOrder.ENEMY_SHIP`
 * (20f). Both are validated by `DemoScenarioPresetParityTest` (Unit 7).
 */
@Serializable
data class SpawnSlotConfig(
    val designName: String,
    @Serializable(with = SceneOffsetSerializer::class) val position: SceneOffset,
    val teamId: String,
    val withAI: Boolean,
    val drawOrder: Float,
    /**
     * Initial facing of the spawned ship in degrees. 0° points the hull's nose
     * toward +X (the design-local forward axis); positive rotates the hull
     * counter-clockwise in scene space. Default 0 keeps existing scenario JSON
     * back-compatible — the field is omitted from serialised output when at
     * the default and decoded as 0 when missing.
     */
    val rotationDegrees: Float = 0f,
    /**
     * Stable id of the squadron this slot belongs to, or `null` when the slot is
     * **ungrouped** (no squadron — spawned but not part of a command squadron).
     * Membership is bound by this id, never by list index or display name, so
     * reordering slots never reassigns squadrons (slot-system authoring learnings).
     * Default `null` so an ungrouped slot is the cheap zero-config case; squadron
     * grouping is opt-in per slot.
     */
    val squadronId: String? = null,
    /**
     * Role/class label for the squadron (R2 class-coherence; carried to the command
     * bar). Only meaningful when [squadronId] is non-null; ignored otherwise. Kept as
     * a free-form `String?` to stay minimal — no speculative role enum, and orders are
     * runtime state, never authored here.
     */
    val squadronRole: String? = null,
    /**
     * **Deviation envelope radius** (scene units / metres) for this slot — the bound within which
     * per-ship combat manoeuvres and evasion may deviate from the formation slot without abandoning
     * the division's shape (Unit 8, R8). This is *derived formation output*, not a ship stat: it is
     * stamped by [BattleplanFormation.placeByRole] from the slot's role/mobility, alongside the
     * role-aware position. `null` = no envelope authored (every existing preset), so the field is
     * omitted from serialised output (`encodeDefaults = false`) and existing scenario JSON is
     * byte-identical (R7). Units 4 (bounded evasion) and 9 (movement-intent persistence) consume it;
     * Unit 8 only produces it. A `null` envelope means "unconstrained / legacy default" to consumers.
     */
    val deviationEnvelope: Float? = null,
)

/**
 * Forward-compat placeholder for Item F (terrain). Reserves the schema slot
 * so v1 scenarios deserialize unchanged when the real shape lands. Replaced
 * (and `Scenario.formatVersion` bumped) when terrain ships.
 */
@Serializable
data class TerrainConfig(
    val placeholder: String = "",
)

/**
 * Persistence contract for named scenarios. Sibling to `ShipDesignRepository`;
 * `FileScenarioRepository` is the file-backed implementation in
 * `:features:scenario-builder:impl`.
 */
interface ScenarioRepository {
    fun save(scenario: Scenario)
    fun load(name: String): Scenario?
    fun listAll(): List<String>
    fun delete(name: String)
}
