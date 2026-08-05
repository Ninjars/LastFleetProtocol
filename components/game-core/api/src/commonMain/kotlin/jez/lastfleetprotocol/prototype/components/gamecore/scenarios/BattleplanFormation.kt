package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import kotlin.math.sign
import kotlin.math.sqrt

/**
 * Tier-1 **plan-driven spawn formation** (Phase 4 — doctrine). Repositions a side's spawn slots by the
 * battleplan it will execute, so the doctrines are structurally distinct from the first frame (the
 * thing that made Assault and Skirmish feel the same was that both spawned from the identical layout):
 *
 *  - **Assault CONCENTRATES** — compresses the cross-axis (lateral) spread into a tight wedge;
 *  - **Skirmish DISPERSES** — widens the lateral spread into a broad screen;
 *  - **roles stagger in depth** along the inter-fleet axis (van leads, hammer trails).
 *
 * A pure, deterministic transform in `game-core:api` so the launcher, the harness, and `startScene`
 * all deploy identically. It only touches slots for a side that has an **assigned plan**, so a
 * doctrine-free scenario is returned byte-identical (R7). Tier 2 (stats-aware placement — slow heavies
 * central, long-range ships back, by role) is a separate, larger change.
 *
 * The frame is derived per-side from the two fleet centroids (unit axis own→enemy, lateral = perp), so
 * it is orientation-independent, not hard-coded to any spawn column.
 */
object BattleplanFormation {

    const val TEAM_PLAYER = "player"
    const val TEAM_ENEMY = "enemy"

    /** Lateral-spread multiplier per plan: <1 concentrates, >1 disperses. **Tunable.** */
    private const val ASSAULT_SPREAD = 0.55f
    private const val SKIRMISH_SPREAD = 1.8f

    /** Along-axis stagger (m) by role: van forward (toward enemy), hammer trailing. **Tunable.** */
    private const val DEPTH_STAGGER_M = 500f

    /**
     * Return [slots] with each plan-assigned side repositioned into its doctrine's formation. Unchanged
     * when [battleplans] is null or neither side has a plan.
     */
    fun apply(slots: List<SpawnSlotConfig>, battleplans: BattleplanAssignment?): List<SpawnSlotConfig> {
        battleplans ?: return slots
        if (battleplans.player == null && battleplans.enemy == null) return slots
        val playerCentroid = centroid(slots, TEAM_PLAYER)
        val enemyCentroid = centroid(slots, TEAM_ENEMY)
        return slots.map { slot ->
            val plan = when (slot.teamId) {
                TEAM_PLAYER -> battleplans.player
                TEAM_ENEMY -> battleplans.enemy
                else -> null
            } ?: return@map slot
            val own = if (slot.teamId == TEAM_PLAYER) playerCentroid else enemyCentroid
            val foe = if (slot.teamId == TEAM_PLAYER) enemyCentroid else playerCentroid
            if (own == null || foe == null) slot else reposition(slot, plan, own, foe)
        }
    }

    private fun reposition(slot: SpawnSlotConfig, plan: Battleplan, own: SceneOffset, foe: SceneOffset): SpawnSlotConfig {
        val ax = foe.x.raw - own.x.raw
        val ay = foe.y.raw - own.y.raw
        val len = sqrt(ax * ax + ay * ay)
        if (len < 1e-3f) return slot // degenerate — coincident centroids, no axis
        val ux = ax / len // forward (toward the enemy)
        val uy = ay / len
        val px = -uy // lateral (perpendicular to the axis)
        val py = ux
        val ox = slot.position.x.raw - own.x.raw
        val oy = slot.position.y.raw - own.y.raw
        val along = ox * ux + oy * uy + roleDepth(plan, slot.squadronId)
        val lateral = (ox * px + oy * py) * spreadFactor(plan)
        return slot.copy(
            position = SceneOffset(
                (own.x.raw + ux * along + px * lateral).sceneUnit,
                (own.y.raw + uy * along + py * lateral).sceneUnit,
            ),
        )
    }

    private fun spreadFactor(plan: Battleplan): Float = when (DoctrineKind.byId(plan.id)) {
        DoctrineKind.ASSAULT -> ASSAULT_SPREAD
        DoctrineKind.SKIRMISH -> SKIRMISH_SPREAD
        null -> 1f
    }

    private fun roleDepth(plan: Battleplan, squadronId: String?): Float {
        val role = squadronId?.let { id -> plan.divisions.firstOrNull { id in it.squadronIds }?.role } ?: return 0f
        return when (role) {
            DivisionRole.VAN -> DEPTH_STAGGER_M
            DivisionRole.HAMMER -> -DEPTH_STAGGER_M * 0.5f
            DivisionRole.SCREEN -> 0f
        }
    }

    private fun centroid(slots: List<SpawnSlotConfig>, teamId: String): SceneOffset? {
        var sumX = 0f
        var sumY = 0f
        var n = 0
        for (s in slots) {
            if (s.teamId != teamId) continue
            sumX += s.position.x.raw
            sumY += s.position.y.raw
            n++
        }
        return if (n == 0) null else SceneOffset((sumX / n).sceneUnit, (sumY / n).sceneUnit)
    }

    // ---- Unit 8: role-aware placement + deviation envelope (R8) --------------------------------
    //
    // A second, independent pure transform. Where [apply] repositions by *doctrine* (Assault/
    // Skirmish spread), [placeByRole] repositions by each slot's *battlefield attributes* — the
    // compact [SlotFormationProfile] (class, mobility, effective-range band) authored/derived at
    // preset-definition time. It stays a pure closed-form function (no ShipConfig, no asset load):
    // placement resolves at preset-definition time so it is unit-testable with no engine.
    //
    //   - HEAVY anchors the centre/line (lateral compressed toward the axis, held back in depth);
    //   - MEDIUM screens forward at its effective-range band (shorter range ⇒ closes further);
    //   - LIGHT swings out to the mobile flanks (lateral pushed outboard, slightly forward).
    //
    // Each slot also gains an explicit [SpawnSlotConfig.deviationEnvelope] radius scaled by role and
    // mobility — the DATA Units 4 (evasion) and 9 (movement-intent persistence) consume; Unit 8 only
    // produces it. The frame is derived per-side from the two fleet centroids (as in [apply]), so a
    // mirrored input produces mirrored geometry and the transform is orientation-independent.

    /** Along-axis role depth (m, +toward enemy): heavy holds the line, medium screens forward. **Tunable.** */
    private const val HEAVY_ANCHOR_DEPTH_M = 200f
    private const val MEDIUM_SCREEN_DEPTH_M = 350f
    private const val LIGHT_FLANK_DEPTH_M = 150f

    /** Lateral role shaping: heavy compresses to a tight centre line, light pushes outboard. **Tunable.** */
    private const val HEAVY_LATERAL_SCALE = 0.8f
    private const val MEDIUM_LATERAL_SCALE = 1.15f
    private const val LIGHT_LATERAL_SCALE = 1.0f
    private const val LIGHT_FLANK_PUSH_M = 400f

    /** Deviation-envelope base radius (m) and per-role/-mobility multipliers. **Tunable.** */
    private const val BASE_ENVELOPE_M = 300f

    /**
     * Reposition each [ProfiledSlot] into role-aware geometry and stamp its deviation envelope,
     * per side. Pure and deterministic: the same input list always yields the same output (same
     * order). A side whose centroid is undefined (no members) or coincident with the enemy's is
     * left in place but still receives its envelope.
     */
    fun placeByRole(profiled: List<ProfiledSlot>): List<SpawnSlotConfig> {
        val slots = profiled.map { it.slot }
        val playerCentroid = centroid(slots, TEAM_PLAYER)
        val enemyCentroid = centroid(slots, TEAM_ENEMY)
        return profiled.map { p ->
            val envelope = envelopeRadius(p.profile)
            val own = if (p.slot.teamId == TEAM_PLAYER) playerCentroid else enemyCentroid
            val foe = if (p.slot.teamId == TEAM_PLAYER) enemyCentroid else playerCentroid
            if (own == null || foe == null) {
                p.slot.copy(deviationEnvelope = envelope)
            } else {
                placeSlot(p.slot, p.profile, own, foe, envelope)
            }
        }
    }

    private fun placeSlot(
        slot: SpawnSlotConfig,
        profile: SlotFormationProfile,
        own: SceneOffset,
        foe: SceneOffset,
        envelope: Float,
    ): SpawnSlotConfig {
        val ax = foe.x.raw - own.x.raw
        val ay = foe.y.raw - own.y.raw
        val len = sqrt(ax * ax + ay * ay)
        if (len < 1e-3f) return slot.copy(deviationEnvelope = envelope) // degenerate — coincident centroids
        val ux = ax / len // forward (toward the enemy)
        val uy = ay / len
        val px = -uy // lateral (perpendicular to the axis)
        val py = ux
        val ox = slot.position.x.raw - own.x.raw
        val oy = slot.position.y.raw - own.y.raw
        val authoredAlong = ox * ux + oy * uy
        val authoredLateral = ox * px + oy * py
        val along = authoredAlong + roleDepth(profile)
        val lateral = roleLateral(authoredLateral, profile)
        return slot.copy(
            position = SceneOffset(
                (own.x.raw + ux * along + px * lateral).sceneUnit,
                (own.y.raw + uy * along + py * lateral).sceneUnit,
            ),
            deviationEnvelope = envelope,
        )
    }

    /** Effective-range band → screen-depth factor: shorter range must close more (sit further forward). */
    private fun rangeFactor(range: RangeBand): Float = when (range) {
        RangeBand.SHORT -> 1.4f
        RangeBand.MEDIUM -> 1.0f
        RangeBand.LONG -> 0.6f
    }

    private fun roleDepth(profile: SlotFormationProfile): Float = when (profile.shipClass) {
        FormationClass.HEAVY -> -HEAVY_ANCHOR_DEPTH_M
        FormationClass.MEDIUM -> MEDIUM_SCREEN_DEPTH_M * rangeFactor(profile.range)
        FormationClass.LIGHT -> LIGHT_FLANK_DEPTH_M
    }

    private fun roleLateral(authoredLateral: Float, profile: SlotFormationProfile): Float = when (profile.shipClass) {
        FormationClass.HEAVY -> authoredLateral * HEAVY_LATERAL_SCALE
        FormationClass.MEDIUM -> authoredLateral * MEDIUM_LATERAL_SCALE
        FormationClass.LIGHT -> authoredLateral * LIGHT_LATERAL_SCALE + sign(authoredLateral) * LIGHT_FLANK_PUSH_M
    }

    /** Deviation-envelope radius (m) = base × class factor × mobility factor. Lights/fast ships roam more. */
    private fun envelopeRadius(profile: SlotFormationProfile): Float =
        BASE_ENVELOPE_M * classEnvelopeFactor(profile.shipClass) * mobilityEnvelopeFactor(profile.mobility)

    private fun classEnvelopeFactor(shipClass: FormationClass): Float = when (shipClass) {
        FormationClass.LIGHT -> 1.5f
        FormationClass.MEDIUM -> 1.0f
        FormationClass.HEAVY -> 0.6f
    }

    private fun mobilityEnvelopeFactor(mobility: MobilityBand): Float = when (mobility) {
        MobilityBand.FAST -> 1.4f
        MobilityBand.STANDARD -> 1.0f
        MobilityBand.SLOW -> 0.7f
    }
}

/** Battlefield class of a slot for role-aware placement (Unit 8, R8). */
enum class FormationClass { LIGHT, MEDIUM, HEAVY }

/** Coarse mobility band — scales the deviation envelope (faster ⇒ larger manoeuvre room). */
enum class MobilityBand { SLOW, STANDARD, FAST }

/** Coarse effective-weapon-range band — where a screening class sits relative to the enemy. */
enum class RangeBand { SHORT, MEDIUM, LONG }

/**
 * The compact per-slot attribute input [BattleplanFormation.placeByRole] places by. Authored or
 * derived at **preset-definition time** (not loaded from `ShipConfig`), so the placement transform
 * stays a pure function that needs no engine or asset loading — the pure-function test pattern is
 * preserved (Unit 8, R8; the `startScene`-with-loaded-stats alternative was rejected for this reason).
 */
data class SlotFormationProfile(
    val shipClass: FormationClass,
    val mobility: MobilityBand,
    val range: RangeBand,
)

/** A [SpawnSlotConfig] paired with the [SlotFormationProfile] that drives its role-aware placement. */
data class ProfiledSlot(
    val slot: SpawnSlotConfig,
    val profile: SlotFormationProfile,
)
