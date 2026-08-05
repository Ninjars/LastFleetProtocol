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

    /** The main player flank division (one light squadron of 4) off-axis on the +Y flank (yBase 1400). */
    private val PLAYER_FLANK_DIVISION: List<Placed> = playerFlankAt(1400f)

    /**
     * Build a light flank squadron of 4 at an off-axis Y band [yBase] (and rear-X depth [xBase]) — the
     * knob the U14 geometry corpus (R19) sweeps. Varying [yBase] changes how far off-axis the flank
     * starts, so following its `FLANK_AND_ATTACK_REAR` goal takes measurably longer/shorter to reach
     * the opposing heavy's rear. That arrival-time *variance across geometry* is the by-construction
     * proof the staged arrival follows from placement + goal execution, never a hardcoded battle timer.
     */
    private fun playerFlankAt(yBase: Float, xBase: Float = -2600f): List<Placed> = listOf(
        Placed(xBase, yBase, "reference-light", "flank", "light flank"),
        Placed(xBase - 80f, yBase + 100f, "reference-light", "flank", "light flank"),
        Placed(xBase + 40f, yBase + 120f, "reference-light", "flank", "light flank"),
        Placed(xBase - 40f, yBase + 220f, "reference-light", "flank", "light flank"),
    )

    // ---- Gate 2 opening battleplans (U14, R18): goals compiled ONCE at startScene ------------
    //
    // Each side's line division gets ENGAGE_LINE; a side that fields a flank gets a second division
    // with FLANK_AND_ATTACK_REAR (the flanking light squadron). Run under [AdmiralKind.OPENING_ORDERS]
    // (sim-runner `--opening-orders`), the flank *arrival* and the defender *screening* emerge from
    // goal execution with no recurring admiral (F3). Squadron ids are `"$side-$squadron"` (the id the
    // `.slot(...)` helper stamps), so the plan binds to the live squadrons at compile time.

    private fun lineDivision(side: String) = Division(
        id = "$side-line",
        role = DivisionRole.VAN,
        squadronIds = listOf("$side-heavy", "$side-screen-a", "$side-screen-b"),
        goal = DivisionGoalKind.ENGAGE_LINE,
    )

    private fun flankDivision(side: String, goal: DivisionGoalKind) = Division(
        id = "$side-flank",
        role = DivisionRole.HAMMER,
        squadronIds = listOf("$side-flank"),
        goal = goal,
    )

    private fun sidePlan(side: String, flankGoal: DivisionGoalKind?): Battleplan = Battleplan(
        id = "fa-gate2-$side",
        divisions = buildList {
            add(lineDivision(side))
            if (flankGoal != null) add(flankDivision(side, flankGoal))
        },
    )

    /**
     * Author one Gate 2 variant. Both sides always field a line division; [playerFlank] / [enemyFlank]
     * (a placement produced by [playerFlankAt]) add that side's off-axis light flank division, and
     * [playerFlankGoal] lets the opening-order-contrast variant reassign the *same* spawn a different
     * goal (AE12). The compiled [BattleplanAssignment] rides on the scenario, consumed under
     * OPENING_ORDERS.
     */
    private fun gate2(
        name: String,
        playerFlank: List<Placed>? = null,
        enemyFlank: List<Placed>? = null,
        playerFlankGoal: DivisionGoalKind = DivisionGoalKind.FLANK_AND_ATTACK_REAR,
    ): Scenario = Scenario(
        name = name,
        slots = (
            LINE_DIVISION.map { it.slot(team = "player", drawOrder = 10f) } +
                (playerFlank?.map { it.slot(team = "player", drawOrder = 12f) } ?: emptyList()) +
                // Enemy line division: X negated, rotated 180° to face the player.
                LINE_DIVISION.map { it.copy(x = -it.x).slot(team = "enemy", drawOrder = 20f, rotation = 180f) } +
                (enemyFlank?.map { it.copy(x = -it.x).slot(team = "enemy", drawOrder = 22f, rotation = 180f) } ?: emptyList())
            ).placedByRole(),
        battleplans = BattleplanAssignment(
            player = sidePlan("player", flankGoal = playerFlank?.let { playerFlankGoal }),
            enemy = sidePlan("enemy", flankGoal = enemyFlank?.let { DivisionGoalKind.FLANK_AND_ATTACK_REAR }),
        ),
    )

    /** MAIN gate: player fields the flank; enemy is the threatened defender that must screen (R18). */
    val GATE2_CONDITION_CHANGE: Scenario = gate2("ref-gate2-condition-change", playerFlank = PLAYER_FLANK_DIVISION)

    /** Sub-gate (a): line engagement WITHOUT reinforcement — neither side fields a flank. */
    val GATE2_LINE_ONLY: Scenario = gate2("ref-gate2-line-only")

    /** R19 mirror: the ENEMY fields the flank; the PLAYER line division is now the defender. */
    val GATE2_MIRROR: Scenario = gate2("ref-gate2-mirror", enemyFlank = PLAYER_FLANK_DIVISION)

    /** Geometry (R19): a near flank (yBase 900) — reaches the rear sooner (shorter arrival). */
    val GATE2_FLANK_NEAR: Scenario = gate2("ref-gate2-flank-near", playerFlank = playerFlankAt(900f))

    /** Geometry (R19): a far flank (yBase 2100) — a longer off-axis swing (later arrival). */
    val GATE2_FLANK_FAR: Scenario = gate2("ref-gate2-flank-far", playerFlank = playerFlankAt(2100f))

    /**
     * Opening-order contrast (AE12 / sub-gate e): byte-identical spawn to [GATE2_CONDITION_CHANGE], but
     * the flank division is ordered ENGAGE_LINE instead of FLANK_AND_ATTACK_REAR — the lights fold into
     * the centre push rather than swinging for the rear, so an equivalent initial state develops a
     * different, explainable path (no rear threat → the enemy never screens).
     */
    val GATE2_CONTRAST_ENGAGE: Scenario = gate2(
        "ref-gate2-contrast-engage",
        playerFlank = PLAYER_FLANK_DIVISION,
        playerFlankGoal = DivisionGoalKind.ENGAGE_LINE,
    )

    /**
     * U15 RESERVED-HOLDOUT geometry (R19/R20b): a flank at `yBase 1200` — an off-axis start
     * deliberately *not* registered during U14 so it is unseen at freeze time. Spawn composition and
     * goals are identical to [GATE2_CONDITION_CHANGE]; only the flank's off-axis Y differs (1200 vs
     * 1400), giving the U15 holdout a fresh arrival geometry never tuned against. Registered here for
     * the Unit 15 validation run only; reuses the frozen reference designs (no roster value change).
     */
    val GATE2_HOLDOUT_Y1200: Scenario = gate2("ref-gate2-holdout-y1200", playerFlank = playerFlankAt(1200f))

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
