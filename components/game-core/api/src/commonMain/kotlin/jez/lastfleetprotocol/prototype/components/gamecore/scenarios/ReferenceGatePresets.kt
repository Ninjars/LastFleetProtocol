package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset

/**
 * Autonomous Combat Foundation (Foundation A) reference-roster scenario presets.
 *
 * These are the battle compositions the causal scenario ladder is validated against, built from
 * the curated [reference-light/medium/heavy] designs (see `default_ships/reference-*.json`). They
 * are deliberately isolated from the default-roster presets so the reference interactions can be
 * tuned without touching existing content or its R7 digests.
 *
 * Positioning follows the same discipline as [HeavyMirrorPreset]: the authored X only fixes each
 * side's intra-formation shape — the battle-start seam (`computeTeamSpawnTransforms`) sets the
 * actual closing separation from the fleets' weapon range. The ±Y spread, front/rear depth, and
 * (Gate 2) the off-axis flank offset are what matter here.
 *
 * The runtime division/goal semantics that make Gate 2's flank *arrive* through goal execution are
 * built in Phase 2 (DivisionCommander, U7+); at Unit 1 these presets fix only the spawn
 * composition and squadron grouping the later units drive.
 */
object ReferenceGatePresets {

    private data class Placed(
        val x: Float,
        val y: Float,
        val design: String,
        val squadron: String,
        val role: String,
    )

    private fun Placed.slot(team: String, drawOrder: Float, rotation: Float = 0f) =
        SpawnSlotConfig(
            designName = design,
            position = SceneOffset(x.sceneUnit, y.sceneUnit),
            teamId = team,
            withAI = true,
            drawOrder = drawOrder,
            rotationDegrees = rotation,
            squadronId = "$team-$squadron",
            squadronRole = role,
        )

    // ---- Unit 8: role-aware placement + deviation envelope (R8) -------------------------------
    //
    // The reference designs' battlefield attributes, derived from the design name at preset-
    // definition time (the pure transform never loads a `ShipConfig`). These feed
    // [BattleplanFormation.placeByRole], which repositions the *canonical* gate presets by role
    // (heavies anchor the line, mediums screen forward at range, lights swing to the flanks) and
    // stamps each slot's deviation envelope for Units 4/9. The hand-authored U6 geometry corpus
    // variants (bearing / tight / wide / density) and the pacing mirror are left raw on purpose:
    // they exist to sweep deliberate formation offsets, so role-shaping would defeat their purpose.

    private fun profileFor(designName: String): SlotFormationProfile = when (designName) {
        "reference-light" -> SlotFormationProfile(FormationClass.LIGHT, MobilityBand.FAST, RangeBand.SHORT)
        "reference-medium" -> SlotFormationProfile(FormationClass.MEDIUM, MobilityBand.STANDARD, RangeBand.MEDIUM)
        "reference-heavy" -> SlotFormationProfile(FormationClass.HEAVY, MobilityBand.SLOW, RangeBand.LONG)
        else -> SlotFormationProfile(FormationClass.MEDIUM, MobilityBand.STANDARD, RangeBand.MEDIUM)
    }

    private fun SpawnSlotConfig.profiled(): ProfiledSlot = ProfiledSlot(this, profileFor(designName))

    private fun List<SpawnSlotConfig>.placedByRole(): List<SpawnSlotConfig> =
        BattleplanFormation.placeByRole(map { it.profiled() })

    // ---- Gate 1: light squadron raids an isolated heavy (R17) --------------------------------

    /** Four reference-lights (one squadron) that must isolate and defeat a single reference-heavy. */
    private val GATE1_LIGHTS: List<Placed> = listOf(
        Placed(-2400f, -150f, "reference-light", "raiders", "light raiders"),
        Placed(-2500f, -50f, "reference-light", "raiders", "light raiders"),
        Placed(-2500f, 50f, "reference-light", "raiders", "light raiders"),
        Placed(-2400f, 150f, "reference-light", "raiders", "light raiders"),
    )

    private val GATE1_HEAVY: Placed =
        Placed(2400f, 0f, "reference-heavy", "target", "cruiser line")

    val GATE1_LIGHT_RAID: Scenario = Scenario(
        name = "ref-gate1-light-raid",
        slots = (
            GATE1_LIGHTS.map { it.slot(team = "player", drawOrder = 10f) } +
                listOf(GATE1_HEAVY.slot(team = "enemy", drawOrder = 20f, rotation = 180f))
            ).placedByRole(),
    )

    // ---- U6 Gate 1 geometry corpus (R19) ------------------------------------------------------
    //
    // The absolute closing SEPARATION is fixed by the engine (`computeTeamSpawnTransforms` sets it
    // from the fleets' longest weapon range + `BattleStart.SEPARATION_PADDING_M`), so it is not an
    // authorable corpus axis here. What IS authorable — and what these variants sweep — is the
    // heavy's opening BEARING (its initial facing relative to the incoming raid) and the raiders'
    // FORMATION OFFSET (spread + depth stagger). Combined with the seeded evasion/RNG band, this is
    // the varied-geometry corpus Gate 1's behaviour must recur across without a scripted trajectory.
    // The `-den-*` density variants (R20d) live below.

    /** Build a Gate 1 raid from a raider formation + the heavy's opening facing (deg). */
    private fun gate1(name: String, lights: List<Placed>, heavyRotationDeg: Float): Scenario = Scenario(
        name = name,
        slots = lights.map { it.slot(team = "player", drawOrder = 10f) } +
            listOf(GATE1_HEAVY.slot(team = "enemy", drawOrder = 20f, rotation = heavyRotationDeg)),
    )

    /** Bearing: the heavy opens facing *away* from the raid (0° = +X). Must re-orient to defend. */
    val GATE1_BEARING_AWAY: Scenario = gate1("ref-gate1-bearing-away", GATE1_LIGHTS, heavyRotationDeg = 0f)

    /** Bearing: the heavy opens broadside-on to the raid (90°). */
    val GATE1_BEARING_PERP: Scenario = gate1("ref-gate1-bearing-perp", GATE1_LIGHTS, heavyRotationDeg = 90f)

    /** Formation offset: a tight raider knot (narrow ±Y, shared depth). */
    private val GATE1_LIGHTS_TIGHT: List<Placed> = listOf(
        Placed(-2450f, -40f, "reference-light", "raiders", "light raiders"),
        Placed(-2500f, -15f, "reference-light", "raiders", "light raiders"),
        Placed(-2500f, 15f, "reference-light", "raiders", "light raiders"),
        Placed(-2450f, 40f, "reference-light", "raiders", "light raiders"),
    )
    val GATE1_TIGHT: Scenario = gate1("ref-gate1-tight", GATE1_LIGHTS_TIGHT, heavyRotationDeg = 180f)

    /** Formation offset: a wide, depth-staggered raider net (broad ±Y, front/rear stagger). */
    private val GATE1_LIGHTS_WIDE: List<Placed> = listOf(
        Placed(-2200f, -520f, "reference-light", "raiders", "light raiders"),
        Placed(-2650f, -200f, "reference-light", "raiders", "light raiders"),
        Placed(-2650f, 200f, "reference-light", "raiders", "light raiders"),
        Placed(-2200f, 520f, "reference-light", "raiders", "light raiders"),
    )
    val GATE1_WIDE: Scenario = gate1("ref-gate1-wide", GATE1_LIGHTS_WIDE, heavyRotationDeg = 180f)

    /** Density (R20d) low: two raiders vs the heavy. */
    private val GATE1_LIGHTS_LOW: List<Placed> = listOf(
        Placed(-2450f, -60f, "reference-light", "raiders", "light raiders"),
        Placed(-2450f, 60f, "reference-light", "raiders", "light raiders"),
    )
    val GATE1_DENSITY_LOW: Scenario = gate1("ref-gate1-den-low", GATE1_LIGHTS_LOW, heavyRotationDeg = 180f)

    /** Density (R20d) high: six raiders vs the heavy. */
    private val GATE1_LIGHTS_HIGH: List<Placed> = listOf(
        Placed(-2400f, -250f, "reference-light", "raiders", "light raiders"),
        Placed(-2500f, -150f, "reference-light", "raiders", "light raiders"),
        Placed(-2550f, -50f, "reference-light", "raiders", "light raiders"),
        Placed(-2550f, 50f, "reference-light", "raiders", "light raiders"),
        Placed(-2500f, 150f, "reference-light", "raiders", "light raiders"),
        Placed(-2400f, 250f, "reference-light", "raiders", "light raiders"),
    )
    val GATE1_DENSITY_HIGH: Scenario = gate1("ref-gate1-den-high", GATE1_LIGHTS_HIGH, heavyRotationDeg = 180f)

    // ---- Gate 2: staged condition-change (R18) -----------------------------------------------
    //
    // Each side fields one primary line division = 1 heavy + 2 medium screening squadrons of 3.
    // The player side ALSO fields a light division (one squadron of 4) off-axis on a +Y flank, so
    // that following its opening goal (built in U7/U14) brings it toward the enemy heavy's rear
    // after the line divisions make contact.

    private val LINE_DIVISION: List<Placed> = listOf(
        Placed(-2700f, 0f, "reference-heavy", "heavy", "cruiser line"),
        Placed(-2400f, -280f, "reference-medium", "screen-a", "medium screen"),
        Placed(-2300f, -430f, "reference-medium", "screen-a", "medium screen"),
        Placed(-2500f, -520f, "reference-medium", "screen-a", "medium screen"),
        Placed(-2400f, 280f, "reference-medium", "screen-b", "medium screen"),
        Placed(-2300f, 430f, "reference-medium", "screen-b", "medium screen"),
        Placed(-2500f, 520f, "reference-medium", "screen-b", "medium screen"),
    )

    private val PLAYER_FLANK_DIVISION: List<Placed> = listOf(
        Placed(-2600f, 1400f, "reference-light", "flank", "light flank"),
        Placed(-2680f, 1500f, "reference-light", "flank", "light flank"),
        Placed(-2560f, 1520f, "reference-light", "flank", "light flank"),
        Placed(-2640f, 1620f, "reference-light", "flank", "light flank"),
    )

    val GATE2_CONDITION_CHANGE: Scenario = Scenario(
        name = "ref-gate2-condition-change",
        slots = (
            LINE_DIVISION.map { it.slot(team = "player", drawOrder = 10f) } +
                PLAYER_FLANK_DIVISION.map { it.slot(team = "player", drawOrder = 12f) } +
                // Enemy line division: X negated, rotated 180° to face the player. No flank division.
                LINE_DIVISION.map {
                    it.copy(x = -it.x).slot(team = "enemy", drawOrder = 20f, rotation = 180f)
                }
            ).placedByRole(),
    )

    // ---- Reference heavy mirror: coarse pacing probe (R14 substrate) --------------------------
    //
    // The reference analogue of [HeavyMirrorPreset]: a symmetric 4v4 of reference-heavies, used to
    // characterize peer TTK against the recorded default-roster heavy-mirror baseline. This is the
    // coarse pacing bound for Unit 1 (no near-instant annihilation, peer TTK well clear of the old
    // ~5 s failure); the binding 30–90 s losing-to-lost check lives in the gate units.

    private val REF_HEAVY_FORMATION: List<Placed> = listOf(
        Placed(-2400f, -400f, "reference-heavy", "van", "cruiser line"),
        Placed(-2400f, 400f, "reference-heavy", "van", "cruiser line"),
        Placed(-2700f, -400f, "reference-heavy", "rear", "cruiser line"),
        Placed(-2700f, 400f, "reference-heavy", "rear", "cruiser line"),
    )

    val REFERENCE_HEAVY_MIRROR: Scenario = Scenario(
        name = "ref-heavy-mirror",
        slots = REF_HEAVY_FORMATION.map { it.slot(team = "player", drawOrder = 10f) } +
            REF_HEAVY_FORMATION.map {
                it.copy(x = -it.x).slot(team = "enemy", drawOrder = 20f, rotation = 180f)
            },
    )
}
