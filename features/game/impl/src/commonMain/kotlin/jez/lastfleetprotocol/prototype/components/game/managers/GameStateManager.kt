package jez.lastfleetprotocol.prototype.components.game.managers

import com.pandulapeter.kubriko.actor.traits.Unique
import com.pandulapeter.kubriko.helpers.extensions.deg
import com.pandulapeter.kubriko.helpers.extensions.rad
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.manager.ActorManager
import com.pandulapeter.kubriko.manager.Manager
import com.pandulapeter.kubriko.manager.StateManager
import com.pandulapeter.kubriko.manager.ViewportManager
import com.pandulapeter.kubriko.types.AngleRadians
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.actors.ShipLifecycle
import jez.lastfleetprotocol.prototype.components.game.actors.ShipSpec
import jez.lastfleetprotocol.prototype.components.game.actors.TargetFilter
import jez.lastfleetprotocol.prototype.components.game.ai.AIModule
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAI
import jez.lastfleetprotocol.prototype.components.game.utils.centroidOrNull
import jez.lastfleetprotocol.prototype.components.game.audio.BattleSoundPlayer
import jez.lastfleetprotocol.prototype.components.game.combat.AttritionAdjudicator
import jez.lastfleetprotocol.prototype.components.game.combat.BattleClockConfig
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.combat.CombatEventLogger
import jez.lastfleetprotocol.prototype.components.game.combat.BattleSeeds
import jez.lastfleetprotocol.prototype.components.game.combat.CombatRandom
import jez.lastfleetprotocol.prototype.components.game.combat.ImpactEvent
import jez.lastfleetprotocol.prototype.components.game.combat.PositionSample
import jez.lastfleetprotocol.prototype.components.game.combat.ShipFacingSample
import jez.lastfleetprotocol.prototype.components.game.debug.DebugVisualiser
import jez.lastfleetprotocol.prototype.components.game.input.InputController
import jez.lastfleetprotocol.prototype.components.game.render.radar.RadarOverlay
import jez.lastfleetprotocol.prototype.components.game.render.radar.SquadronCommandSnapshot
import jez.lastfleetprotocol.prototype.components.game.render.radar.TurretArcSnapshot
import jez.lastfleetprotocol.prototype.components.game.squadron.Admiral
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.AdmiralKind
import jez.lastfleetprotocol.prototype.components.game.squadron.CombatState
import jez.lastfleetprotocol.prototype.components.game.squadron.DivisionCommander
import jez.lastfleetprotocol.prototype.components.game.squadron.EnemyContact
import jez.lastfleetprotocol.prototype.components.game.squadron.EnemyObservation
import jez.lastfleetprotocol.prototype.components.game.squadron.OrbitDirection
import jez.lastfleetprotocol.prototype.components.game.squadron.BattleplanAdmiral
import jez.lastfleetprotocol.prototype.components.game.squadron.PassiveAdmiral
import jez.lastfleetprotocol.prototype.components.game.squadron.RandomAdmiral
import jez.lastfleetprotocol.prototype.components.game.squadron.ScriptedAdmiral
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.PlanExecutionMode
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.Battleplan
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.BattleplanAssignment
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.BattleplanFormation
import jez.lastfleetprotocol.prototype.components.game.squadron.Squadron
import jez.lastfleetprotocol.prototype.components.game.squadron.SquadronController
import jez.lastfleetprotocol.prototype.components.game.squadron.StandingOrder
import jez.lastfleetprotocol.prototype.components.game.squadron.UnderFire
import jez.lastfleetprotocol.prototype.components.game.squadron.asSquadronMember
import jez.lastfleetprotocol.prototype.components.game.ai.AttackGeometry
import jez.lastfleetprotocol.prototype.components.game.ai.SquadronCommand
import jez.lastfleetprotocol.prototype.components.game.systems.ShipSystems
import jez.lastfleetprotocol.prototype.components.gamecore.data.ShipConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.effectiveRangeM
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.CommandPhase2Preset
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DemoScenarioPreset
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.SpawnSlotConfig
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.DefaultShipDesignLoader
import jez.lastfleetprotocol.prototype.components.gamecore.shipdesign.TurretGunLoader
import jez.lastfleetprotocol.prototype.ui.theme.BattleTheme
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import jez.lastfleetprotocol.prototype.di.Singleton
import kotlin.random.Random
import me.tatarka.inject.annotations.Inject

/**
 * Spectator selection gate (Radar View Phase 1 / U6): a spawn slot is
 * tap-selectable only when it is a human-controlled player ship. Every slot in a
 * Phase 1 spectator battle is AI-driven, so none register for selection — taps
 * issue no orders while the always-installed `InputController` still drives
 * pan/zoom. Pure and top-level so it is unit-testable without a Kubriko harness.
 */
internal fun isSelectableSlot(slot: SpawnSlotConfig): Boolean =
    slot.teamId == Ship.TEAM_PLAYER && !slot.withAI

/**
 * Whether a ship still counts toward its side in the match tally (Phase 3 / U9, R9): `Active` or
 * `Withdrawing`. A withdrawing cripple is still on the plot — its side is not defeated until it is
 * removed / destroyed, and it may recover to `Active`. `Destroyed` ships (removed the same hook) do
 * not contest.
 */
private fun Ship.isContesting(): Boolean =
    lifecycle is ShipLifecycle.Active || lifecycle is ShipLifecycle.Withdrawing

/**
 * One successfully-spawned ship paired with the grouping fields off its slot. The pure
 * input to [groupIntoSquadrons] — keeps the grouping logic (Unit 2) testable without a
 * live Kubriko harness or heavy `Ship` construction.
 *
 * @param squadronId stable squadron id from the slot, or `null`/blank ⇒ ungrouped.
 * @param role squadron role label from the slot (falls back to the id when absent).
 * @param teamId the admiral side (`Ship.TEAM_PLAYER` / `TEAM_ENEMY`).
 * @param member the spawned ship adapted as a [jez.lastfleetprotocol.prototype.components.game.squadron.SquadronMember].
 * @param ship the concrete spawned [Ship], or `null` in pure grouping unit tests. Carried so
 *   the squadron tick (Unit 4) can reach the member's `moveTo` + its [BasicAI] without
 *   widening [SquadronMember] to leak `Ship`/`BasicAI` into the pure state model.
 */
internal data class SpawnedMember(
    val squadronId: String?,
    val role: String?,
    val teamId: String,
    val member: jez.lastfleetprotocol.prototype.components.game.squadron.SquadronMember,
    val ship: Ship? = null,
    /**
     * The slot's Unit 8 formation **deviation envelope** radius (scene units), or `null` when the
     * slot authored none (legacy presets). Carried so [groupIntoSquadrons] can stamp it on the
     * runtime [Squadron] for Unit 9's movement-intent-persistence clamp. Slots of one squadron are
     * class-coherent (same role ⇒ same envelope); grouping takes the first non-null.
     */
    val deviationEnvelope: Float? = null,
)

/**
 * A runtime [Squadron] paired with the concrete per-member [Ship]s in the **same order** as
 * the squadron's `members` list (Unit 4). The squadron tick reads geometry off the
 * [Squadron] (anchor/heading/state) and applies destinations + commands to these ships,
 * keeping the pure state model free of `Ship`/`BasicAI` (member i ↔ ships[i]).
 *
 * `ships` may contain `null` entries in pure grouping unit tests (no concrete ship spawned);
 * the tick skips them. Live spawns always populate them.
 */
internal class SquadronBinding(
    val squadron: Squadron,
    val ships: List<Ship?>,
) {
    /**
     * The [BasicAI] driving each member ship, resolved **once at construction** (PERF-02). A ship's
     * `aiModules` is fixed at spawn, so the per-frame `filterIsInstance<BasicAI>()` the tick used to
     * do every frame is pure waste. Index-aligned with [ships] (member i ↔ ships[i] ↔ basicAis[i]);
     * `null` where a ship is absent (pure grouping tests) or carries no BasicAI.
     */
    val basicAis: List<BasicAI?> = ships.map { ship ->
        ship?.aiModules?.firstNotNullOfOrNull { it as? BasicAI }
    }

    /**
     * The world point this squadron's cluster is steering toward, as computed by the most recent
     * [applySquadronTick] (the Assault/Flank/Withdraw target, or `null` when halting or engaged).
     * Cached here so the radar's order indicator points at the **exact** target the sim is using —
     * the tick runs before the overlay reads it each frame (manager ordering), so it is never stale.
     */
    var lastMovementTarget: SceneOffset? = null
}

/**
 * Per-frame fleet geometry shared into the squadron tick (fleet-relative command model). Computed
 * ONCE per frame in [GameStateManager.tickSquadrons], before any per-squadron work, from the live
 * squadron anchors. Carries the own-side and enemy-side fleet centres so each squadron can derive
 * its movement target + side-of-axis.
 *
 * @property ownCenter centroid of this side's live squadron anchors, or `null` if none.
 * @property enemyCenter centroid of the enemy side's live squadron anchors, or `null` if none.
 * @property enemyUnits per-enemy-squadron (anchor, weapon reach, ship count) — the basis for a
 *   position-aware flank stand-off (see [flankDistance]).
 */
internal data class FleetGeometry(
    val ownCenter: SceneOffset?,
    val enemyCenter: SceneOffset?,
    val enemyUnits: List<FlankUnit> = emptyList(),
) {
    /**
     * Flank stand-off distance for a flank in unit direction [flankDir] (from the enemy centre toward
     * the flank side). A **ship-count-weighted mean of each enemy squadron's reach toward that flank**
     * — its weapon range plus how far its position already extends in that direction
     * (`dot(anchor − centre, flankDir)`) — plus padding. So the flank sits beyond the *average* gun's
     * reach on that side (close enough to threaten, clear of most fire) and adapts to where the enemy's
     * guns actually are: a squadron sitting on the flank pushes the stand-off out, the far wing pulls it
     * in. Falls back to [FleetCommand.FLANK_FALLBACK_M] with no units. Tunable via the padding.
     */
    fun flankDistance(flankDir: Pair<Float, Float>): Float {
        val c = enemyCenter ?: return FleetCommand.FLANK_FALLBACK_M
        if (enemyUnits.isEmpty()) return FleetCommand.FLANK_FALLBACK_M
        var weighted = 0f
        var weightSum = 0f
        for (u in enemyUnits) {
            val offX = u.anchor.x.raw - c.x.raw
            val offY = u.anchor.y.raw - c.y.raw
            val reach = (u.rangeM + offX * flankDir.first + offY * flankDir.second).coerceAtLeast(0f)
            weighted += reach * u.weight
            weightSum += u.weight
        }
        val meanReach = if (weightSum > 0f) weighted / weightSum else FleetCommand.FLANK_FALLBACK_M
        return meanReach + FleetCommand.FLANK_PADDING_M
    }

    /** Unit vector own→enemy (the "forward" axis), or `null` when either centre is absent/coincident. */
    fun axis(): Pair<Float, Float>? {
        val o = ownCenter ?: return null
        val e = enemyCenter ?: return null
        val dx = e.x.raw - o.x.raw
        val dy = e.y.raw - o.y.raw
        val len = kotlin.math.sqrt(dx * dx + dy * dy)
        if (len < 1e-3f) return null
        return (dx / len) to (dy / len)
    }

    /**
     * The [OrbitDirection] / flank side for a squadron at [squadronAnchor]: sign of cross(axis,
     * anchor − ownCenter). Left → Clockwise, right → CounterClockwise, on-axis/degenerate ties to
     * CounterClockwise.
     */
    fun sideFor(squadronAnchor: SceneOffset?): OrbitDirection {
        val a = squadronAnchor ?: return OrbitDirection.CounterClockwise
        val o = ownCenter ?: return OrbitDirection.CounterClockwise
        val axis = axis() ?: return OrbitDirection.CounterClockwise
        val rx = a.x.raw - o.x.raw
        val ry = a.y.raw - o.y.raw
        val cross = axis.first * ry - axis.second * rx
        return if (cross < 0f) OrbitDirection.Clockwise else OrbitDirection.CounterClockwise
    }
}

/**
 * One enemy squadron's contribution to the flank stand-off computation ([FleetGeometry.flankDistance]):
 * its [anchor] (position), its [rangeM] (longest turret reach in the squadron), and its [weight] (live
 * ship count, so a 3-ship wing counts thrice a lone heavy — i.e. a per-ship range average).
 */
internal data class FlankUnit(
    val anchor: SceneOffset,
    val rangeM: Float,
    val weight: Float,
)

/** Geometry constants for fleet-relative movement targets. Tunable. */
internal object FleetCommand {
    /** Padding (m) added to the weighted flank reach for the flank stand-off distance. */
    const val FLANK_PADDING_M = 600f

    /** Flank stand-off (m) when there are no enemy units to weigh (fallback). */
    const val FLANK_FALLBACK_M = 1500f

    /** Withdraw fall-back distance (m) away from the nearest enemy squadron. */
    const val WITHDRAW_DISTANCE_M = 1500f
}

/**
 * The world point an **Unengaged** squadron with [order] steers its cluster toward, or `null` to
 * halt (Ready/Hold). Computed from the per-frame [geometry] (U1 placeholder geometry):
 * - Ready/Hold → null (halt).
 * - Assault → enemy fleet centre.
 * - AttackFlank → a flank point off the enemy's far flank at the heavy-gun stand-off distance; once
 *   swung in within that radius (unengaged), advance to the nearest enemy to make contact.
 * - Withdraw → own anchor pushed away from the nearest enemy squadron anchor.
 */
/**
 * The flank point for a squadron at [ownAnchor]: perpendicular to the inter-fleet axis, offset toward
 * the enemy's FAR flank (opposite the squadron's current side) at the heavy-gun stand-off distance
 * ([FleetGeometry.flankDistance]). `null` when the geometry is degenerate (no centre/axis).
 */
internal fun flankPoint(geometry: FleetGeometry, ownAnchor: SceneOffset?, side: OrbitDirection): SceneOffset? {
    val center = geometry.enemyCenter ?: return null
    val axis = geometry.axis() ?: return null
    // Flank direction: perpendicular to the axis, toward the enemy's FAR flank (opposite the squadron's
    // [side] — its auto side-of-axis, or the player's override). Unit vector → feeds the
    // position-aware flank-distance weighting.
    val sign = if (side == OrbitDirection.Clockwise) -1f else 1f
    val dirX = -axis.second * sign
    val dirY = axis.first * sign
    val flankDist = geometry.flankDistance(dirX to dirY)
    return SceneOffset(
        (center.x.raw + dirX * flankDist).sceneUnit,
        (center.y.raw + dirY * flankDist).sceneUnit,
    )
}

internal fun movementTargetFor(
    order: StandingOrder,
    ownAnchor: SceneOffset?,
    geometry: FleetGeometry,
    nearestEnemyAnchor: SceneOffset?,
    flankReached: Boolean = false,
    flankSide: OrbitDirection = OrbitDirection.CounterClockwise,
    underFire: Boolean = false,
): SceneOffset? = when (order) {
    // The under-fire reflex: a Ready squadron halts by default (no intent), but once it is taking
    // rounds it advances to contact — closing on the nearest enemy so an out-of-range attacker is
    // brought into its own weapon range instead of picking it apart while it sits still. This is a
    // *default* reaction, not a fixed rule: any explicit order overrides it (a battleplan/admiral
    // that wants a wider flank issues AttackFlank; one preserving a screen issues Hold/Withdraw —
    // doctrine parameterises the reflex, never suppresses it). Hold stays a hard halt: it is the
    // deliberate "hold regardless" order, so the reflex must NOT fire under it.
    StandingOrder.Ready -> if (underFire) nearestEnemyAnchor ?: geometry.enemyCenter else null
    StandingOrder.Hold -> null

    StandingOrder.Assault -> geometry.enemyCenter

    StandingOrder.AttackFlank ->
        // Swing wide to the flank point first; only after reaching it (latched [flankReached]) advance
        // to contact — so the flank is a genuine wide sweep, not a beeline that triggers the moment the
        // squadron spawns near the stand-off radius.
        if (flankReached) {
            nearestEnemyAnchor ?: geometry.enemyCenter
        } else {
            flankPoint(geometry, ownAnchor, flankSide) ?: nearestEnemyAnchor ?: geometry.enemyCenter
        }

    StandingOrder.Withdraw -> {
        if (ownAnchor == null || nearestEnemyAnchor == null) {
            null
        } else {
            val dx = ownAnchor.x.raw - nearestEnemyAnchor.x.raw
            val dy = ownAnchor.y.raw - nearestEnemyAnchor.y.raw
            val len = kotlin.math.sqrt(dx * dx + dy * dy)
            if (len < 1e-3f) {
                null
            } else {
                val s = FleetCommand.WITHDRAW_DISTANCE_M / len
                SceneOffset(
                    (ownAnchor.x.raw + dx * s).sceneUnit,
                    (ownAnchor.y.raw + dy * s).sceneUnit,
                )
            }
        }
    }
}

/**
 * Apply one squadron's per-frame tick to its concrete ships (fleet-relative command model). Pure of
 * Kubriko (only touches `Ship.moveTo` / `BasicAI.setCommand`, none of `Ship`'s `lateinit`
 * managers), so the lock-on + cluster geometry is unit-testable with real ships outside a harness.
 *
 * Each frame, for the [binding]'s squadron:
 * 1. Eliminated → return.
 * 2. **Resolve combat state** (engage the closest in-range squadron, re-evaluated each tick):
 *    - Hold/Withdraw → force [CombatState.Unengaged].
 *    - Ready/Assault/AttackFlank: engage the **closest** enemy squadron with a member in any active
 *      member's effective weapon range; switch targets if a nearer one appears; disengage when none
 *      is in range (resume order). Orbit direction is latched from this squadron's side on the first
 *      engage and kept across target switches (only a new order, which clears engagement, re-latches).
 * 3. **Drive movement + targeting:** the division/squadron **movement intent persists through
 *    contact** (Unit 9, R9) — the cluster movement target is computed the same way whether or not
 *    the squadron is engaged, and each member is pushed its formation-slot destination in every
 *    moving state. Engagement changes only *targeting* and how the per-ship combat manoeuvre relates
 *    to that slot:
 *    - Engaged → filter each member to the locked enemy squadron's live ships; command Committed
 *      carrying the member's formation slot + the squadron's deviation envelope; push the cluster
 *      moveTo (the slot). BasicAI then applies orbit/chase/attack-geometry as a **bounded deviation**
 *      from that slot (never replacing the intent); a member with no live target re-forms to its slot.
 *    - Unengaged + movement target → filter All; command Repositioning; push cluster moveTo.
 *    - Unengaged + halt → filter All; command HoldAndFire; no moveTo.
 */
internal fun applySquadronTick(
    binding: SquadronBinding,
    opposingBindings: List<SquadronBinding> = emptyList(),
    geometry: FleetGeometry = FleetGeometry(ownCenter = null, enemyCenter = null),
) {
    val squadron = binding.squadron
    if (squadron.isEliminated()) return

    val anchor = squadron.anchor()
    // The squadron's flank side: the player's override, or the auto side-of-axis. Drives both the
    // flank target and the engaged orbit direction, so a centrally-located squadron the player has
    // steered to a chosen flank flanks AND orbits that way (no cruiser/frigate split).
    val flankSide = squadron.flankOverride ?: geometry.sideFor(anchor)

    // --- Resolve combat state (engage the closest in-range squadron) ----------
    if (!squadron.order.autoEngages) {
        // Hold / Withdraw never engage — clear any engagement.
        squadron.disengage()
    } else {
        // Engage the CLOSEST enemy squadron currently in firing range — re-evaluated each tick rather
        // than hard-locking on the first contact. Avoids degenerate orbits around a distant
        // first-contact while a nearer squadron is right there (and naturally drops a destroyed /
        // out-of-range target). Disengage when nothing is in range → resume the standing order.
        // Orbit direction stays LATCHED from the first engage across target switches; only a new
        // order recomputes it (issue() clears the engagement, so the next engage re-latches).
        val closest = findContactSquadron(squadron, binding, opposingBindings)
        if (closest == null) {
            squadron.disengage()
        } else {
            val latched = (squadron.combatState as? CombatState.Engaged)?.orbitDirection
                ?: flankSide
            squadron.engage(closest, latched)
        }
    }

    // --- Drive movement + targeting -------------------------------------------
    val engaged = squadron.combatState as? CombatState.Engaged

    // U9 (R9): the movement intent is computed the SAME way whether or not the squadron is engaged —
    // the division/squadron target persists through contact. (Unengaged movement is therefore
    // byte-identical to pre-U9; only the engaged case, which used to drop the target, changes.)
    val nearestEnemyAnchor = nearestEnemyAnchor(anchor, opposingBindings)
    // Attack-Flank: latch "reached the flank" once the cluster arrives at the flank point, so it
    // then advances to contact instead of holding the stand-off (latched ⇒ no snap-back oscillation).
    if (squadron.order == StandingOrder.AttackFlank && !squadron.flankReached && anchor != null) {
        val fp = flankPoint(geometry, anchor, flankSide)
        if (fp != null) {
            val dx = anchor.x.raw - fp.x.raw
            val dy = anchor.y.raw - fp.y.raw
            if (dx * dx + dy * dy <= Squadron.ARRIVAL_RADIUS_M * Squadron.ARRIVAL_RADIUS_M) {
                squadron.markFlankReached()
            }
        }
    }
    // U14 (Gate 2, R18/AE10): a screening re-task (DivisionCommander.armScreen — opening-orders only)
    // overrides the order's move target. The screener breaks off the front and repositions onto its
    // interpose station between the protected asset and the flanking threat; the standing order is
    // untouched (R6), so the redirect visibly drops front pressure while blocking the rear approach.
    // `screenStation` is null on every non-opening-orders scenario → byte-identical for goldens (R7).
    val screenStation: SceneOffset? = squadron.screenStation
    val moveTarget: SceneOffset? = screenStation ?: movementTargetFor(
        squadron.order, anchor, geometry, nearestEnemyAnchor, squadron.flankReached, flankSide,
        underFire = squadron.underFire is UnderFire.Taking,
    )

    // U9 (R9): resolve the deviation envelope once — authored (Unit 8) or the neutral default that
    // keeps legacy scenarios on the SAME movement-intent-persistence path (no legacy fork).
    val deviationEnvelope = squadron.deviationEnvelope ?: SquadronController.NEUTRAL_DEVIATION_ENVELOPE_M

    val command: SquadronCommand
    val filter: TargetFilter

    if (screenStation != null) {
        // Screening (U14): break the front lock and reposition onto the interpose station — the whole
        // point of a screen is to leave the front (so front pressure drops). Members still fire at will
        // en route / on station, so the screen both physically blocks the flanker and shoots it.
        filter = TargetFilter.All
        command = SquadronCommand.Repositioning
    } else if (engaged != null) {
        val lockedShips = opposingBindings
            .firstOrNull { it.squadron.squadronId == engaged.targetSquadronId }
            ?.liveShips()
        filter = if (lockedShips.isNullOrEmpty()) TargetFilter.All else TargetFilter.OnlyTheseShips(lockedShips)
        // The per-member formationSlot is stamped in the loop below (it differs per member); the
        // envelope is squadron-wide. Combat manoeuvre becomes a bounded deviation from the slot.
        command = SquadronCommand.Committed(squadron.posture, engaged.orbitDirection, deviationEnvelope = deviationEnvelope)
    } else {
        filter = TargetFilter.All
        command = if (moveTarget != null) SquadronCommand.Repositioning else SquadronCommand.HoldAndFire
    }

    // Cache the computed target so the radar's order indicator points at the exact sim target.
    binding.lastMovementTarget = moveTarget

    val heading = squadron.headingToward(moveTarget)

    // U5 (R17): when an engaged squadron is faster than its locked target, fan member approach
    // bearings around the target's exposed rear (attack geometry). Null ⇒ the legacy single-orbit
    // path (byte-identical to pre-U5), including against a peer/slower target or when ablated off.
    val attackFacing: Float? = if (engaged != null) {
        resolveAttackGeometryFacing(squadron, binding, opposingBindings, engaged)
    } else {
        squadron.attackFacing = Float.NaN
        null
    }

    var activeIndex = 0
    val activeCount = squadron.members.count { it.lifecycle is ShipLifecycle.Active }
    for (i in squadron.members.indices) {
        val ship = binding.ships.getOrNull(i) ?: continue
        if (ship.lifecycle !is ShipLifecycle.Active) continue

        // The member's formation slot — the persisted movement intent (U9, R9). Null only when there
        // is no movement target (halt / degenerate geometry), in which case there is nothing to bound
        // the orbit against and the committed ship free-orbits exactly as pre-U9.
        val slot: SceneOffset? = if (moveTarget != null) {
            SquadronController.repositionDestination(
                index = activeIndex,
                activeCount = activeCount,
                anchor = moveTarget,
                heading = heading,
                damaged = ship.shipSystems.isDamaged(),
            )
        } else {
            null
        }

        // Committed members carry their formation slot + envelope so BasicAI bounds the combat
        // manoeuvre to the slot (U9); the attack-geometry fan (U5) still distributes the bearing.
        val memberCommand = if (command is SquadronCommand.Committed) {
            command.copy(
                attackBearingRad = if (attackFacing != null) {
                    AttackGeometry.assignedBearing(activeIndex, activeCount, attackFacing)
                } else {
                    command.attackBearingRad
                },
                formationSlot = slot,
            )
        } else {
            command
        }
        binding.basicAis.getOrNull(i)?.setCommand(memberCommand)
        ship.targetFilter = filter

        // Push the formation slot as the base movement intent (both Repositioning and Committed). For a
        // committed ship this is also the re-formation destination BasicAI leaves in place once its
        // local target clears; while it has a target BasicAI overrides with the bounded orbit deviation.
        if (slot != null) {
            ship.moveTo(slot)
        }

        activeIndex++
    }
}

/** U5 (R17): minimum ratio of the squadron's fastest member top speed to its target's for a rear-access race. */
private const val ATTACKER_FASTER_RATIO = 1.1f

/**
 * U5 (R17): the stabilised target facing to fan an engaged squadron's attack bearings around, or
 * `null` to fall back to the legacy single-orbit path. Non-null **only** when
 * [Phase2AblationConfig.ATTACK_GEOMETRY_ENABLED] and the squadron's fastest live member is at least
 * [ATTACKER_FASTER_RATIO]× its locked target's top-speed proxy — the rear-access race is only
 * winnable (and only meaningful) against a slower ship, so a peer/slower target trips neither and
 * legacy orbits stay byte-identical. Reads only observable target facing/position and authored
 * top-speed proxies (R7b); the facing is latched on the squadron with hysteresis so the fan does not
 * thrash on target-hull jitter.
 */
internal fun resolveAttackGeometryFacing(
    squadron: Squadron,
    binding: SquadronBinding,
    opposingBindings: List<SquadronBinding>,
    engaged: CombatState.Engaged,
): Float? {
    if (!Phase2AblationConfig.ATTACK_GEOMETRY_ENABLED) {
        squadron.attackFacing = Float.NaN
        return null
    }
    val enemyBinding = opposingBindings.firstOrNull { it.squadron.squadronId == engaged.targetSquadronId }
    val targetShip = enemyBinding?.let { nearestActiveShip(it, squadron.anchor()) }
    if (targetShip == null) {
        squadron.attackFacing = Float.NaN
        return null
    }
    val fastestMember = binding.ships.asSequence()
        .filterNotNull()
        .filter { it.lifecycle is ShipLifecycle.Active }
        .maxOfOrNull { it.topSpeedProxy } ?: 0f
    if (fastestMember <= targetShip.topSpeedProxy * ATTACKER_FASTER_RATIO) {
        squadron.attackFacing = Float.NaN
        return null
    }
    val stable = AttackGeometry.stabilizeFacing(squadron.attackFacing, targetShip.body.rotation.raw)
    squadron.attackFacing = stable
    return stable
}

/** U5: the nearest Active ship in [binding] to [to] (or the first Active if [to] is null), else null. */
private fun nearestActiveShip(binding: SquadronBinding, to: SceneOffset?): Ship? {
    var best: Ship? = null
    var bestSq = Float.MAX_VALUE
    for (s in binding.ships) {
        if (s == null || s.lifecycle !is ShipLifecycle.Active) continue
        if (to == null) return s
        val dx = s.body.position.x.raw - to.x.raw
        val dy = s.body.position.y.raw - to.y.raw
        val d = dx * dx + dy * dy
        if (d < bestSq) {
            bestSq = d
            best = s
        }
    }
    return best
}

/**
 * The nearest enemy squadron anchor to [ownAnchor], or `null` when there is no own anchor / no live
 * enemy anchors. Used to compute the Withdraw target (fall back away from the nearest threat).
 */
internal fun nearestEnemyAnchor(
    ownAnchor: SceneOffset?,
    opposingBindings: List<SquadronBinding>,
): SceneOffset? {
    if (ownAnchor == null) return null
    var nearest: SceneOffset? = null
    var nearestSq = Float.MAX_VALUE
    for (b in opposingBindings) {
        val a = b.squadron.anchor() ?: continue
        val dx = a.x.raw - ownAnchor.x.raw
        val dy = a.y.raw - ownAnchor.y.raw
        val d = dx * dx + dy * dy
        if (d < nearestSq) {
            nearestSq = d
            nearest = a
        }
    }
    return nearest
}

/**
 * Per-squadron flank units for a fleet's [bindings] — each live squadron's anchor, its longest active
 * turret reach, and its live ship count (weight). Basis for the opposing side's position-aware flank
 * stand-off ([FleetGeometry.flankDistance]). Skips eliminated/empty squadrons. Computed once per frame.
 */
internal fun buildFlankUnits(bindings: List<SquadronBinding>): List<FlankUnit> =
    bindings.mapNotNull { b ->
        val anchor = b.squadron.anchor() ?: return@mapNotNull null
        var range = 0f
        var count = 0
        for (s in b.ships) {
            if (s == null || s.lifecycle !is ShipLifecycle.Active) continue
            count++
            val r = s.maxTurretEffectiveRangeM()
            if (r > range) range = r
        }
        if (count == 0) null else FlankUnit(anchor, range, count.toFloat())
    }

/**
 * Contact scan (lock-on trigger). For [squadron] (Unengaged, auto-engaging), find whether any
 * **active** member has an enemy ship within that member's effective weapon range; if so, return the
 * **enemy squadron id** of the nearest such in-range enemy ship. `null` ⇒ no contact (stay Unengaged).
 */
internal fun findContactSquadron(
    squadron: Squadron,
    binding: SquadronBinding,
    opposingBindings: List<SquadronBinding>,
): String? {
    var bestSquadronId: String? = null
    var bestDistSq = Float.MAX_VALUE
    for (i in squadron.members.indices) {
        val ship = binding.ships.getOrNull(i) ?: continue
        if (ship.lifecycle !is ShipLifecycle.Active) continue
        val range = ship.maxTurretEffectiveRangeM()
        if (range <= 0f) continue
        val rangeSq = range * range
        val px = ship.body.position.x.raw
        val py = ship.body.position.y.raw
        for (b in opposingBindings) {
            for (j in b.squadron.members.indices) {
                val enemy = b.ships.getOrNull(j) ?: continue
                if (!enemy.isValidTarget()) continue
                val dx = enemy.body.position.x.raw - px
                val dy = enemy.body.position.y.raw - py
                val distSq = dx * dx + dy * dy
                if (distSq <= rangeSq && distSq < bestDistSq) {
                    bestDistSq = distSq
                    bestSquadronId = b.squadron.squadronId
                }
            }
        }
    }
    return bestSquadronId
}

/**
 * Drain every member ship's accumulated incoming fire and aggregate it into one [Squadron.IncomingFire]
 * for the frame (summed hit count + summed per-round bearings toward the shooters), or `null` when no
 * member took a round since the last drain. Mutates the ships (drain resets each), so it runs exactly
 * once per squadron per frame — the single point the per-ship tally feeds the squadron under-fire
 * signal. Member order is stable, so the aggregate is deterministic.
 */
internal fun drainSquadronIncomingFire(binding: SquadronBinding): Squadron.IncomingFire? {
    var hits = 0
    var bearingSumX = 0f
    var bearingSumY = 0f
    var shooterTeamId = ""
    for (ship in binding.ships) {
        val sample = ship?.drainIncomingFire() ?: continue
        hits += sample.hitCount
        bearingSumX += sample.bearingSumX
        bearingSumY += sample.bearingSumY
        if (sample.shooterTeamId.isNotEmpty()) shooterTeamId = sample.shooterTeamId
    }
    return if (hits == 0) null else Squadron.IncomingFire(hits, bearingSumX, bearingSumY, shooterTeamId)
}

/**
 * Resolve a [FocusFire] designation to the concrete set of **live** (Active, valid-target) enemy
 * [Ship]s it points at, scanning [opposingBindings] (the focusing squadron's enemy side). Unit 5,
 * R7 — the single point where the string-id designation becomes concrete enemy ships.
 *
 * Id scheme (what Unit 7 must produce when the player taps an enemy):
 * - [FocusFire.Squadron] carries the **enemy squadron's `squadronId`**; resolves to that enemy
 *   squadron's live Active members (BasicAI then picks the nearest among them, re-picking
 *   automatically as members die — R7 squadron focus).
 * - [FocusFire.Ship] carries the **enemy member id**, the squadron-scoped `"<squadronId>#<index>"`
 *   key (the re-keyed [SquadronMember.id]); resolves to the single matching enemy ship.
 *
 * Returns `null` when there is no focus, the designation matches no live enemy, or all matched
 * ships are dead — every one of which means the focusing squadron falls back to autonomous nearest
 * (R10 / focus-fire termination). A held squadron is handled by the caller: it never gets a
 * cluster move-to, so it cannot chase a focus target out of range — it simply targets it when in
 * range and otherwise (the turret being out of effective range) fires at nothing.
 */
internal fun resolveFocusFire(
    focus: jez.lastfleetprotocol.prototype.components.game.squadron.FocusFire,
    opposingBindings: List<SquadronBinding>,
): Set<Ship>? = when (focus) {
    jez.lastfleetprotocol.prototype.components.game.squadron.FocusFire.None -> null

    is jez.lastfleetprotocol.prototype.components.game.squadron.FocusFire.Squadron -> {
        val target = opposingBindings.firstOrNull { it.squadron.squadronId == focus.squadronId }
        target?.liveShips()?.takeIf { it.isNotEmpty() }
    }

    is jez.lastfleetprotocol.prototype.components.game.squadron.FocusFire.Ship -> {
        var match: Ship? = null
        outer@ for (binding in opposingBindings) {
            val members = binding.squadron.members
            for (i in members.indices) {
                if (members[i].id == focus.shipId) {
                    match = binding.ships.getOrNull(i)
                    break@outer
                }
            }
        }
        match?.takeIf { it.isValidTarget() }?.let { setOf(it) }
    }
}

/** The binding's live (Active, valid-target) ships — the resolvable focus-fire members. */
private fun SquadronBinding.liveShips(): Set<Ship> {
    val result = LinkedHashSet<Ship>()
    val members = squadron.members
    for (i in members.indices) {
        val ship = ships.getOrNull(i) ?: continue
        if (ship.isValidTarget()) result.add(ship)
    }
    return result
}

/**
 * Build runtime [Squadron]s from the successfully-spawned [members], split by admiral
 * side, each paired with its concrete ships as a [SquadronBinding]. Pure (no Kubriko, no
 * IO) so the grouping rules are unit-testable:
 *
 * - Membership is keyed by the stable `squadronId`; a `null`/blank id ⇒ ungrouped (the
 *   member joins no squadron). An unknown/malformed grouping degrades to ungrouped
 *   rather than crashing (Result-loop boundary, Pattern B).
 * - A squadron with no spawned members is never created (an empty squadron is not a live
 *   command squadron) — only ids that have ≥1 member appear.
 * - Squadron and member order follow first-appearance for determinism; each member is
 *   re-keyed under its squadron (`<squadronId>#<ordinal>`) so member identity is
 *   independent of any global list index. The paired ship list preserves that order.
 *
 * @return `(playerBindings, enemyBindings)`. Members on an unrecognised `teamId` are dropped.
 */
internal fun groupIntoSquadrons(members: List<SpawnedMember>): Pair<List<SquadronBinding>, List<SquadronBinding>> {
    data class Build(val squadronId: String, val role: String, val teamId: String) {
        val members = mutableListOf<jez.lastfleetprotocol.prototype.components.game.squadron.SquadronMember>()
        val ships = mutableListOf<Ship?>()
        // Unit 9: the squadron's formation deviation envelope — the first non-null across its slots
        // (class-coherent members share one envelope; null ⇒ legacy, resolved to the neutral default).
        var deviationEnvelope: Float? = null
    }

    val builds = LinkedHashMap<String, Build>()
    for (spawned in members) {
        val sid = spawned.squadronId
        if (sid == null || sid.isBlank()) continue // ungrouped — joins no squadron.
        val build = builds.getOrPut(sid) {
            Build(squadronId = sid, role = spawned.role ?: sid, teamId = spawned.teamId)
        }
        build.members.add(spawned.member)
        build.ships.add(spawned.ship)
        if (build.deviationEnvelope == null) build.deviationEnvelope = spawned.deviationEnvelope
    }

    val player = mutableListOf<SquadronBinding>()
    val enemy = mutableListOf<SquadronBinding>()
    for (build in builds.values) {
        if (build.members.isEmpty()) continue
        val squadron = Squadron(
            squadronId = build.squadronId,
            role = build.role,
            members = build.members.mapIndexed { index, m -> m.reKeyed("${build.squadronId}#$index") },
            teamId = build.teamId,
            deviationEnvelope = build.deviationEnvelope,
        )
        val binding = SquadronBinding(squadron, build.ships.toList())
        when (build.teamId) {
            Ship.TEAM_PLAYER -> player.add(binding)
            Ship.TEAM_ENEMY -> enemy.add(binding)
            else -> println(
                "[combat] squadron '${build.squadronId}' has unrecognised teamId " +
                    "'${build.teamId}' — not assigned to an admiral side",
            )
        }
    }
    return player to enemy
}

/** Wrap a member under a new stable id (squadron-scoped), preserving live lifecycle/position. */
private fun jez.lastfleetprotocol.prototype.components.game.squadron.SquadronMember.reKeyed(
    newId: String,
): jez.lastfleetprotocol.prototype.components.game.squadron.SquadronMember {
    val delegate = this
    return object : jez.lastfleetprotocol.prototype.components.game.squadron.SquadronMember {
        override val id: String = newId
        override val lifecycle get() = delegate.lifecycle
        override val position get() = delegate.position
    }
}

/**
 * The per-ship spawn-time stats the battle-start computation (Unit 9, R18) reads off a fleet's
 * [ShipConfig]s — derived purely so the separation + cruising-velocity maths is unit-testable
 * without a Kubriko harness or live [Ship]s.
 *
 * @param teamId the admiral side ([Ship.TEAM_PLAYER] / [Ship.TEAM_ENEMY]).
 * @param maxTurretRangeM the ship's longest turret effective range in metres (0f if unarmed).
 * @param maxForwardSpeedM the ship's terminal forward speed in m/s under the quadratic-drag model
 *   (`sqrt(forwardThrust / forwardDragCoeff)`; `Float.MAX_VALUE` when drag is unconfigured —
 *   frictionless designs have no terminal cap).
 */
internal data class FleetShipStats(
    val teamId: String,
    val maxTurretRangeM: Float,
    val maxForwardSpeedM: Float,
)

/**
 * The computed opening geometry for a battle (Unit 9, R18). [separationM] is the centroid-to-centroid
 * gap the two fleets are translated to along their facing axis; [cruisingSpeedM] is the uniform
 * closing speed every ship is launched at (each ship still clamps this to its own terminal speed at
 * spawn — see [clampedCruisingVelocity]).
 */
internal data class BattleStartPlan(
    val separationM: Float,
    val cruisingSpeedM: Float,
)

/**
 * Terminal forward speed (m/s) under the quadratic-drag model — the single source of truth shared
 * with `ShipStatsCore`/`ShipMotionModel` (`v_t = sqrt(thrust / dragCoeff)`). A velocity above this
 * just decays (institutional learnings: don't launch a ship faster than drag can sustain), so it is
 * the clamp ceiling for the opening cruise. Frictionless designs (drag ≤ 0) have no cap.
 */
internal fun terminalForwardSpeedM(forwardThrust: Float, forwardDragCoeff: Float): Float =
    if (forwardDragCoeff <= 0f) Float.MAX_VALUE
    else if (forwardThrust <= 0f) 0f
    else kotlin.math.sqrt(forwardThrust / forwardDragCoeff)

/**
 * Derive the spawn-time [FleetShipStats] for one slot's [ShipConfig] — purely, from authored config,
 * so the battle-start plan can be computed *before* any [Ship] is constructed. Max turret range comes
 * from the longest-range gun's `effectiveRangeM()`; max forward speed is the terminal forward speed.
 */
internal fun fleetShipStatsFor(teamId: String, config: ShipConfig): FleetShipStats {
    val maxRange = config.turretConfigs
        .maxOfOrNull { it.gunData.projectileStats.effectiveRangeM() } ?: 0f
    return FleetShipStats(
        teamId = teamId,
        maxTurretRangeM = maxRange,
        maxForwardSpeedM = terminalForwardSpeedM(
            config.movementConfig.forwardThrust,
            config.movementConfig.forwardDragCoeff,
        ),
    )
}

/**
 * Compute the opening battle geometry (Unit 9, R18) purely from the assembled fleet's per-ship stats:
 *
 * - **Separation** scales with the *longest* turret effective range across the whole fleet plus a
 *   padding margin ([BattleStart.SEPARATION_PADDING_M]) — a longer-range fleet opens at a wider gap,
 *   leaving a pre-contact window to issue opening orders. Floored at [BattleStart.MIN_SEPARATION_M]
 *   so an all-unarmed (or empty) fleet still spawns at a sane, non-degenerate distance.
 * - **Cruising speed** is [BattleStart.CRUISING_SPEED_FRACTION] of the *slowest* ship's terminal
 *   forward speed, so the whole fleet can hold formation closing at a believable cruise rather than
 *   starting from a dead stop (and the slowest hull is not asked for a speed it can never reach). A
 *   frictionless slowest ship (no terminal cap) falls back to [BattleStart.FALLBACK_CRUISING_SPEED_M]
 *   so the result is finite.
 *
 * Pure / deterministic (no random, no wall-clock) and harness-free so all four Unit 9 scenarios are
 * plain unit tests. An empty fleet yields the floor separation and zero cruise.
 */
internal fun computeBattleStartPlan(fleet: List<FleetShipStats>): BattleStartPlan {
    if (fleet.isEmpty()) return BattleStartPlan(BattleStart.MIN_SEPARATION_M, 0f)

    val longestRange = fleet.maxOf { it.maxTurretRangeM }
    val separation = (longestRange + BattleStart.SEPARATION_PADDING_M)
        .coerceAtLeast(BattleStart.MIN_SEPARATION_M)

    // Slowest *finite* terminal speed binds the fleet cruise; ignore frictionless (MAX_VALUE) hulls
    // so one drag-free design can't make the fleet "infinitely slow" by being excluded — but if EVERY
    // ship is frictionless, fall back to a fixed cruise rather than a runaway MAX_VALUE.
    val finiteSpeeds = fleet.map { it.maxForwardSpeedM }.filter { it != Float.MAX_VALUE }
    val slowestMaxSpeed = finiteSpeeds.minOrNull() ?: BattleStart.FALLBACK_CRUISING_SPEED_M
    val cruisingSpeed = (slowestMaxSpeed * BattleStart.CRUISING_SPEED_FRACTION).coerceAtLeast(0f)

    return BattleStartPlan(separationM = separation, cruisingSpeedM = cruisingSpeed)
}

/**
 * The opening cruising velocity for a single ship (Unit 9, R18): the fleet's planned [cruisingSpeedM]
 * directed along [closingDirection] (a unit vector toward the enemy centroid), **clamped to this
 * ship's own [terminalForwardSpeedM]** so a plan above terminal can never produce a runaway start —
 * a velocity above terminal would only decay under drag anyway (learnings). [closingDirection] is
 * already normalised by the caller; a zero direction (coincident centroids — degenerate) yields a
 * zero velocity.
 */
internal fun clampedCruisingVelocity(
    cruisingSpeedM: Float,
    shipTerminalSpeedM: Float,
    closingDirX: Float,
    closingDirY: Float,
): SceneOffset {
    val speed = cruisingSpeedM.coerceAtMost(shipTerminalSpeedM).coerceAtLeast(0f)
    if (speed <= 0f) return SceneOffset.Zero
    return SceneOffset((closingDirX * speed).sceneUnit, (closingDirY * speed).sceneUnit)
}

/**
 * How each side is repositioned + launched for the opening cruise (Unit 9, R18). The authored slot
 * positions define each fleet's *formation shape* and its centroid; this carries the per-team rigid
 * translation that slides that whole formation along the closing axis to the planned separation
 * (shape preserved — only the team centroid moves), plus the unit closing direction the team's ships
 * cruise along.
 *
 * @param shiftX/@param shiftY rigid per-ship translation (m) added to every authored position on the team.
 * @param closingDirX/@param closingDirY unit vector from this team toward the enemy centroid.
 */
internal data class TeamSpawnTransform(
    val shiftX: Float,
    val shiftY: Float,
    val closingDirX: Float,
    val closingDirY: Float,
)

/**
 * Compute the per-team rigid translation + closing direction that realises [separationM] between the
 * two fleets (Unit 9, R18) **without touching the authored formation shape** — the least-invasive fit
 * to the existing absolute-position model (slots carry authored positions; we only translate each
 * team along the axis between the two authored centroids).
 *
 * Both centroids are pulled onto the line through them, symmetric about their shared midpoint, exactly
 * [separationM] apart. If the two authored centroids coincide (degenerate — no axis to separate
 * along) we fall back to the world +X axis so the fleets still face off along a stable direction.
 *
 * @return `(playerTransform, enemyTransform)`.
 */
internal fun computeTeamSpawnTransforms(
    playerCentroidX: Float,
    playerCentroidY: Float,
    enemyCentroidX: Float,
    enemyCentroidY: Float,
    separationM: Float,
): Pair<TeamSpawnTransform, TeamSpawnTransform> {
    val midX = (playerCentroidX + enemyCentroidX) * 0.5f
    val midY = (playerCentroidY + enemyCentroidY) * 0.5f

    val axisX = enemyCentroidX - playerCentroidX
    val axisY = enemyCentroidY - playerCentroidY
    val axisLen = kotlin.math.sqrt(axisX * axisX + axisY * axisY)

    // Unit axis pointing player→enemy; fall back to +X when the centroids coincide.
    val (ux, uy) = if (axisLen > 1e-3f) (axisX / axisLen) to (axisY / axisLen) else 1f to 0f

    val half = separationM * 0.5f
    // Target centroids: player at mid - half·u, enemy at mid + half·u.
    val playerTargetX = midX - ux * half
    val playerTargetY = midY - uy * half
    val enemyTargetX = midX + ux * half
    val enemyTargetY = midY + uy * half

    val player = TeamSpawnTransform(
        shiftX = playerTargetX - playerCentroidX,
        shiftY = playerTargetY - playerCentroidY,
        closingDirX = ux,
        closingDirY = uy,
    )
    val enemy = TeamSpawnTransform(
        shiftX = enemyTargetX - enemyCentroidX,
        shiftY = enemyTargetY - enemyCentroidY,
        closingDirX = -ux,
        closingDirY = -uy,
    )
    return player to enemy
}

/** Mean of the X/Y of every offset in the list, or `(0,0)` for an empty list. */
internal fun List<SceneOffset>.meanXY(): Pair<Float, Float> {
    val c = centroidOrNull() ?: return 0f to 0f
    return c.x.raw to c.y.raw
}

/**
 * Tunable battle-start constants (Unit 9, R18). Deferred-to-implementation by the plan; these are
 * sensible placeholders and the final values are a U10/playtest tuning concern.
 */
internal object BattleStart {
    /**
     * tunable — padding (m) added to the fleet's longest weapon range to set the opening
     * centroid-to-centroid separation. Chosen so the fleets open meaningfully *beyond* every weapon's
     * reach (an opening window with no fire exchanged) yet close to contact promptly once a squadron
     * advances/commits. NOTE (U10): this interacts with held-squadron fire — a held squadron beyond
     * all weapon ranges has nothing to fire at, so the opening "hold and fire" is empty until the
     * fleets close; tune so at least the longest-range squadron can return fire near contact.
     */
    const val SEPARATION_PADDING_M = 800f

    /** Floor separation (m) so an unarmed/empty fleet never spawns on top of itself. tunable. */
    const val MIN_SEPARATION_M = 1500f

    /**
     * tunable — fraction of the *slowest* ship's terminal forward speed used as the fleet's opening
     * cruise. Below 1.0 so even the slowest hull is closing comfortably under its own terminal, with
     * thrust headroom to manoeuvre on the opening order.
     */
    const val CRUISING_SPEED_FRACTION = 0.5f

    /**
     * Fallback cruise speed (m/s) when no ship has a finite terminal speed (all frictionless designs).
     * tunable; only reached by degenerate drag-free content.
     */
    const val FALLBACK_CRUISING_SPEED_M = 50f
}

@Singleton
@Inject
class GameStateManager(
    private val stateManager: StateManager,
    private val actorManager: ActorManager,
    private val viewportManager: ViewportManager,
    private val shipDesignLoader: DefaultShipDesignLoader,
    private val turretGunLoader: TurretGunLoader,
    private val battleTheme: BattleTheme,
    // Unit 13: the read-side division legibility seam. `@Singleton @Inject` (DI learning) so its
    // StateFlow is shared by every reader; this manager owns its scene lifecycle (attach/reset).
    private val divisionStatusManager: DivisionStatusManager,
) : Manager(), Unique {

    enum class GameResult {
        VICTORY,
        DEFEAT,
        NO_DECISION,

        /**
         * Battle-clock draw (R20 / Unit A4): the sim-time cap was hit and neither side destroyed
         * proportionally more of the enemy's start mass than the draw band. Only ever produced when a
         * [BattleClockConfig] is supplied to [startScene] (battleplan scenarios); the shipped
         * elimination-only game never reaches it.
         */
        DRAW,
    }

    private val playerShips = mutableListOf<Ship>()
    private val enemyShips = mutableListOf<Ship>()

    /**
     * Battle-clock config (R20 / Unit A4), or `null` when the clock is off (the shipped default —
     * elimination-only resolution with the historical [MAX_BATTLE_DURATION_MS] `NO_DECISION` timeout).
     * Set per scene in [startScene]; rebuilt each launch.
     */
    private var battleClock: BattleClockConfig? = null

    /**
     * Per-side starting total ship mass, snapshotted once at scene start (R20 attrition currency). The
     * clock adjudicates on the fraction of these destroyed by the cap. `0f` until the first scene spawns.
     */
    private var playerStartMass: Float = 0f
    private var enemyStartMass: Float = 0f

    /**
     * Battle-scoped deterministic RNG seam (Phase 3 / U7, KTD8). One [CombatRandom] per battle hands
     * every projectile a per-shot sub-seed in spawn order, so a battle is replayable for its seed
     * (threaded down through each spawned [Ship] → [Turret] → [Gun] → [Bullet]). [nextBattleSeed] is
     * bumped in [clearScene] so successive battles still diverge (run-to-run variety); deriving the
     * seed from a recorded/shared value for full replay tooling is the deferred KTD8 follow-up.
     */
    private var nextBattleSeed: Long = 1L
    private var combatRandom: CombatRandom = CombatRandom(nextBattleSeed)

    /**
     * Active-evasion jink-phase seam (Autonomous Combat Foundation / U4, R10). Each ship draws one
     * deterministic phase (radians) from [evasionPhaseSeed] by spawn ordinal ([nextEvasionOrdinal]),
     * so squadron-mates weave out of unison while replay stays byte-identical. The seed comes from a
     * decorrelated [BattleSeeds.Consumer.EVASION] sub-seed under a master seed (harness), else from
     * the per-battle [nextBattleSeed] (shipped game). Drawing from this stream never perturbs the
     * COMBAT stream, so authoring evasion on the reference roster leaves the default-roster R7 golden
     * unchanged. Reset per battle alongside [combatRandom].
     */
    private var evasionPhaseSeed: Long = nextBattleSeed
    private var nextEvasionOrdinal: Long = 0L

    /**
     * Master-seed override for reproducible harness battles (harness plan U2, R2). When a
     * [startScene] call supplies one, both stochastic subsystems — [combatRandom] and
     * [enemyAdmiral] — are re-seeded from decorrelated [BattleSeeds] sub-seeds, so
     * `(scenario, masterSeed)` fully determines the battle and different master seeds diverge across
     * every consumer at once. **Null in the shipped game** (`startScene` defaults to it), which then
     * keeps its existing per-battle RNG lifecycle byte-for-byte (R7). Retained across [clearScene] so
     * a [restartScene] replays the same seeded battle.
     */
    private var masterSeed: Long? = null

    val activePlayerShips: List<Ship> get() = playerShips
    val activeEnemyShips: List<Ship> get() = enemyShips

    /**
     * R20 attrition-scoring surface (A5 harness): each side's snapshotted starting total mass and its
     * current surviving (Active + Withdrawing, i.e. [isContesting]) mass. Exposed because `Ship.spec`
     * is `internal` to this module — the sim-runner recorder can't sum ship mass itself, so the manager
     * hands it the four numbers the [AttritionAdjudicator] scores on.
     */
    val playerStartTotalMass: Float get() = playerStartMass
    val enemyStartTotalMass: Float get() = enemyStartMass
    val playerSurvivingMass: Float get() = playerShips.filter { it.isContesting() }.sumOf { it.spec.totalMass.toDouble() }.toFloat()
    val enemySurvivingMass: Float get() = enemyShips.filter { it.isContesting() }.sumOf { it.spec.totalMass.toDouble() }.toFloat()

    /**
     * Runtime command squadrons built at spawn from the scenario grouping (Unit 2),
     * split by admiral side. Membership is keyed by each slot's stable `squadronId`;
     * only successfully-spawned ships become members, and a squadron with no spawned
     * members is never created (an empty squadron is not a live command squadron).
     *
     * Held here for later units: the squadron tick (Unit 4), the player command
     * surface (Unit 7), and RandomAdmiral over the enemy side (Unit 6). Cleared with
     * the scene in [clearScene]. Ungrouped slots (`squadronId == null`) spawn but join
     * no squadron.
     */
    private val playerBindings = mutableListOf<SquadronBinding>()
    private val enemyBindings = mutableListOf<SquadronBinding>()

    val activePlayerSquadrons: List<Squadron> get() = playerBindings.map { it.squadron }
    val activeEnemySquadrons: List<Squadron> get() = enemyBindings.map { it.squadron }

    /** Live squadrons of [bindings] keyed by stable id — the input to opening-orders compilation (U7). */
    private fun squadronsById(bindings: List<SquadronBinding>): Map<String, Squadron> =
        bindings.associate { it.squadron.squadronId to it.squadron }

    /**
     * Reduce a side's live squadrons to the **team-relative** [EnemyObservation] the opposing
     * DivisionCommanders read (U7, R7b): visible position + strength only, no privileged command
     * state. Eliminated squadrons are dropped. This is where the observable/privileged boundary is
     * enforced — the manager holds full [Squadron] state; the commander only ever sees this reduction.
     */
    private fun observationOf(bindings: List<SquadronBinding>): EnemyObservation =
        EnemyObservation(
            bindings.mapNotNull { binding ->
                val count = binding.squadron.survivingMemberCount()
                if (count <= 0) null else EnemyContact(binding.squadron.anchor(), count)
            },
        )

    /**
     * The current scene's [InputController] (held so the radar command layer can read the
     * awaiting-point cursor / last-touch position for its ghost reticle, Unit 8). Set in the spawn
     * path; cleared with the scene.
     */
    private var inputController: InputController? = null

    /**
     * The player command surface (Unit 7): owns squadron selection + the verb/mode state machine,
     * exposed as a [StateFlow] the VM combines into `GameState` and the command bar reads. Reads the
     * live bindings through suppliers so it survives membership churn and scene re-spawns. Round-trip
     * intents flow VM → these forwarding methods → manager (mirrors `setRangeRingsVisible`); plot
     * taps flow `InputController` → [commandManager] directly. Synced from the model each tick so a
     * squadron eliminated under selection clears and the bar tracks live state.
     */
    val commandManager: SquadronCommandManager = SquadronCommandManager(
        playerSquadrons = { activePlayerSquadrons },
        enemySquadrons = { activeEnemySquadrons },
    )

    val commandState: StateFlow<CommandUiState> get() = commandManager.state

    /** The player's doctrine command seam (B4.1) — the plan-relative "Concentrate" verb + R21 cooldown. */
    val doctrineCommandManager: DoctrineCommandManager = DoctrineCommandManager()

    val doctrineCommandState: StateFlow<DoctrineCommandUiState> get() = doctrineCommandManager.state

    /** Toggle the player plan's mass-concentration intervention (B4.1). No-op with no plan / on cooldown. */
    fun toggleDoctrineConcentration() = doctrineCommandManager.toggleConcentration()

    /** The team-relative division legibility surface (Unit 13, R7) — the cue/log/detail read this. */
    val divisionStatusState: StateFlow<DivisionStatusUiState> get() = divisionStatusManager.state

    /** Select a division for the goal/response detail surface (Unit 13). Pure presentation, no sim read. */
    fun selectDivision(divisionId: String) = divisionStatusManager.selectDivision(divisionId)

    /** Hide/reveal the detailed reason text — the AE14 masked-review affordance (Unit 13). */
    fun toggleDivisionReasonMask() = divisionStatusManager.toggleReasonMask()

    /** Round-trip forwarders (mirrors [setRangeRingsVisible]); the VM calls these from `accept`. */
    fun selectSquadron(squadronId: String) = commandManager.selectSquadron(squadronId)
    fun issueOrder(order: StandingOrder) = commandManager.issueOrder(order)
    fun togglePosture(axis: PostureAxis) = commandManager.togglePosture(axis)
    fun cycleFlankPreference() = commandManager.cycleFlankPreference()

    /**
     * Build the per-frame command-layer render snapshots (Unit 8) for the **player** squadrons — the
     * commandable side whose order/state/selection the plot must make legible (R17). Resolves each
     * squadron's canonical [SquadronStateRecord] plus the world positions the overlay draws at
     * (anchor, movement target, and the focus-fire target anchor, resolved against the enemy
     * bindings). Enemy squadrons are not given command markers (the player does not command them);
     * they only appear here as a focus-fire lock-line target.
     *
     * Called once per frame by [RadarOverlay] via the injected provider — the same live-data shape as
     * `showRangeRings`, so the overlay never touches the squadron model. Allocation is bounded to one
     * snapshot per player squadron per frame (small, fixed fleet).
     */
    internal fun buildCommandSnapshots(): List<SquadronCommandSnapshot> {
        if (playerBindings.isEmpty()) return emptyList()
        return playerBindings.map { binding ->
            val squadron = binding.squadron
            SquadronCommandSnapshot(
                record = squadron.stateRecord(),
                anchor = squadron.anchor(),
                // The exact target the tick is steering toward this frame (Assault/Flank/Withdraw
                // point, with the real heavy-gun flank distance + flank latch) — read from the tick's
                // cache so the indicator can never diverge from the sim. Null when halting/engaged.
                movementTarget = binding.lastMovementTarget,
                focusTargetAnchor = lockedTargetAnchor(squadron),
            )
        }
    }

    /** Anchor of the enemy squadron a squadron is locked onto (for the radar lock-line), or `null`. */
    private fun lockedTargetAnchor(squadron: Squadron): SceneOffset? {
        val engaged = squadron.combatState as? CombatState.Engaged ?: return null
        return enemyBindings
            .firstOrNull { it.squadron.squadronId == engaged.targetSquadronId }
            ?.squadron?.anchor()
    }

    /**
     * The enemy-side admiral (Unit 6, R14/R4): drives every enemy [Squadron] with an
     * aggression-weighted random order stream at randomised intervals. Constructed fresh per
     * scene with the production seed (so a launched battle is reproducible) and ticked from
     * [tickSquadrons] *before* the squadron tick, so the orders it produces execute the same
     * frame. The player side runs on player input (Unit 7) — no admiral.
     *
     * Held as a field so [clearScene] can drop it; rebuilt in [startScene].
     */
    // Typed [Admiral] (not [RandomAdmiral]) so the scenario launcher can pick a passive or scripted
    // enemy too. The default is still a [RandomAdmiral], and the tick site keeps its richer
    // anchors-based `tick` path for that case (byte-identical to before), falling back to the plain
    // `Admiral.command` for passive/scripted enemies.
    private var enemyAdmiral: Admiral = RandomAdmiral(mode = Phase2AblationConfig.ADMIRAL_MODE)

    /**
     * The **player**-side admiral (harness plan U6, agency delta). The shipped game leaves this
     * [PassiveAdmiral] — the player side is commanded by human input, so a no-op admiral is exactly
     * the current behaviour and adds nothing to the frame (R7). The headless harness overrides it
     * (via [startScene]'s `playerAdmiral` selector) with a [RandomAdmiral] or [ScriptedAdmiral] to
     * measure whether issuing orders beats issuing none. Rebuilt per scene in [startScene].
     */
    private var playerAdmiral: Admiral = PassiveAdmiral

    /**
     * The per-division runtime commanders for each side in **opening-orders** mode (Foundation A,
     * Unit 7). Populated ONCE in [startScene] — by compiling that side's opening [Battleplan] into one
     * [DivisionCommander] per division — only when the side's [AdmiralKind] is
     * [AdmiralKind.OPENING_ORDERS]; empty otherwise. Ticked from [tickSquadrons] between the (inert)
     * admiral and the squadron tick, so a division owns its own tactical execution with no recurring
     * admiral coordination (R1–R3). Empty ⇒ the block is a no-op, so every existing scenario is
     * byte-identical. Cleared with the scene in [clearScene] and rebuilt in [startScene].
     */
    private val playerDivisionCommanders = mutableListOf<DivisionCommander>()
    private val enemyDivisionCommanders = mutableListOf<DivisionCommander>()

    /**
     * Detected result — set the instant a side is wiped out (or the stalemate
     * timeout fires). Used internally for re-fire gating and the [onGameResult]
     * callback; NOT what the UI shows. The viewer-facing overlay reads
     * [displayedResult], which lags this by the settle window (U6).
     */
    private val _gameResult = MutableStateFlow<GameResult?>(null)
    val gameResult: StateFlow<GameResult?> = _gameResult

    /**
     * Result surfaced to the UI (Radar View Phase 1 / U6, R14). Published only
     * after [RESULT_SETTLE_MS] of wall-clock time has elapsed past detection, so
     * the viewer sees the final salvo / last-ship drift before the overlay covers
     * the plot. The sim keeps rendering during the window.
     */
    private val _displayedResult = MutableStateFlow<GameResult?>(null)
    val displayedResult: StateFlow<GameResult?> = _displayedResult

    private var settleJob: Job? = null

    /**
     * Accumulated *simulation* time since the current battle began, gated on
     * `isRunning` so pause/settle frames don't count. Drives the no-decision
     * timeout (U6). Because delta is accumulated post-multiplier, fast-forward
     * reaches the verdict sooner in wall-clock while the sim-time threshold
     * ([MAX_BATTLE_DURATION_MS]) stays fixed.
     */
    private var elapsedBattleMs: Long = 0L

    /**
     * Sim time since the last [PositionSample] batch was emitted. The squadron-position telemetry
     * cadence is owned here (the loop), not by any observer, so a recorder/UI never has to poll live
     * actor state. Reset per battle alongside [elapsedBattleMs].
     */
    private var msSincePositionSample: Long = 0L

    var onGameResult: ((GameResult) -> Unit)? = null

    /**
     * Display-layer toggle: turret-range rings on the radar plot (Radar View
     * Phase 1 / U4, R8). Lives here — not in the VM — because [RadarOverlay] is
     * created by this manager at scene start and reads the flow directly; the VM
     * mirrors it into UI state and flips it via [setRangeRingsVisible] (the same
     * shape as [gameResult]/[setPaused]). Deliberately scene-spanning: a restart
     * keeps the dev's layer choice.
     */
    private val _showRangeRings = MutableStateFlow(true)
    val showRangeRings: StateFlow<Boolean> = _showRangeRings

    fun setRangeRingsVisible(visible: Boolean) {
        _showRangeRings.value = visible
    }

    /**
     * Display-layer toggle: per-turret firing arcs + facing ticks on the radar plot
     * (Turret-Arcs U1b — a dev debugging aid). Sibling of [showRangeRings] with the
     * identical ownership: lives here because [RadarOverlay] reads the flow directly,
     * the VM mirrors it into UI state and flips it via [setTurretArcsVisible]. Defaults
     * **off** so the default display layers (and all goldens) stay byte-identical.
     */
    private val _showTurretArcs = MutableStateFlow(false)
    val showTurretArcs: StateFlow<Boolean> = _showTurretArcs

    fun setTurretArcsVisible(visible: Boolean) {
        _showTurretArcs.value = visible
    }

    /**
     * Build the per-turret arc render snapshots (Turret-Arcs U1b) for the arc debug overlay.
     * Resolves each live ship's turrets into a pure [TurretArcSnapshot] (mount world position, hull
     * heading, and the turret's existing Spinal-Weapons U1 arc fields + live hull-relative facing),
     * so [RadarOverlay] never reaches into the turret model — the same live-data shape as
     * `showRangeRings`. Destroyed ships are already off the team lists, so nothing filters here.
     */
    internal fun buildTurretArcSnapshots(): List<TurretArcSnapshot> =
        (playerShips + enemyShips).flatMap { ship ->
            val hullRotation = ship.body.rotation.raw
            ship.turrets.map { turret ->
                TurretArcSnapshot(
                    position = turret.body.position,
                    hullRotationRad = hullRotation,
                    defaultFacing = turret.arcDefaultFacing,
                    minArc = turret.arcMinOffset,
                    maxArc = turret.arcMaxOffset,
                    currentRotationRad = turret.turretFacingRad,
                )
            }
        }

    /**
     * Most recently launched slot list. Updated on every `startScene` call;
     * read by `restartScene` so the result-screen "Restart" button replays
     * whatever scene the dev launched (custom scenario or demo). Deliberately
     * NOT cleared by `clearScene` — between match end and restart, this is
     * the only record of "what was running."
     */
    internal var lastLaunched: List<SpawnSlotConfig>? = null
        private set

    fun setPaused(paused: Boolean) {
        if (paused == !stateManager.isRunning.value) return
        stateManager.updateIsRunning(!paused)
    }

    /**
     * Default battle entry point (used by [GameVM] when no custom scenario is selected).
     *
     * **U10 PLAYTEST WIRING:** launches the hand-authored Phase 2 squadron skirmish
     * ([CommandPhase2Preset.SLOTS]) — player-commanded squadrons vs the RandomAdmiral, with the
     * scripted overextension bait — so the playable build runs the Phase 2 feel harness.
     * [restartScene] replays it via `lastLaunched`.
     *
     * To revert to the Radar Phase 1 symmetric AI-vs-AI demo, swap the body back to
     * `startScene(DemoScenarioPreset.SLOTS)` — the only line that changed. ([DemoScenarioPreset] is
     * still the source the scenario-builder "Use demo defaults" button reads and is unchanged.)
     */
    suspend fun startDemoScene() = startScene(CommandPhase2Preset.SLOTS)

    /**
     * Generic scene entry point: load designs, evaluate spawn gates, then
     * iterate [slots] spawning ships team-by-team. Used by the demo path
     * (via [startDemoScene]) and by the scenario builder's launch path.
     *
     * Caches [slots] in [lastLaunched] so [restartScene] can replay the same
     * scene after `clearScene`. Empty slot lists fall through the post-loop
     * fallback to an immediate DEFEAT, matching the previous all-gates-failed
     * behaviour.
     */
    suspend fun startScene(
        slots: List<SpawnSlotConfig>,
        masterSeed: Long? = null,
        playerAdmiral: AdmiralKind = AdmiralKind.PASSIVE,
        enemyAdmiral: AdmiralKind = AdmiralKind.RANDOM,
        battleplans: BattleplanAssignment? = null,
        playerPlanMode: PlanExecutionMode = PlanExecutionMode.STATIC,
        enemyPlanMode: PlanExecutionMode = PlanExecutionMode.STATIC,
        battleClock: BattleClockConfig? = null,
    ) {
        // Battle clock (R20 / A4): off by default → elimination-only + NO_DECISION timeout (R7).
        this.battleClock = battleClock

        // Tier-1 plan-driven formation (Phase 4): a side with an assigned battleplan deploys in its
        // doctrine's shape — Assault concentrated, Skirmish dispersed. No-op (byte-identical) when no
        // plan is assigned. Applied before spawn so the whole spawn path + restart cache use it.
        val deployedSlots = BattleplanFormation.apply(slots, battleplans)
        stateManager.updateIsRunning(true)

        // Master-seed override (harness plan U2, R2): when supplied, re-seed combat from a
        // decorrelated sub-seed so (scenario, masterSeed) fully determines this battle. The enemy
        // admiral is re-seeded from the same master seed at its construction below. When null the
        // shipped game keeps its per-battle nextBattleSeed lifecycle untouched (R7). Stored so a
        // restartScene replays the same seeded battle.
        this.masterSeed = masterSeed
        masterSeed?.let { seed ->
            combatRandom = CombatRandom(BattleSeeds.derive(seed, BattleSeeds.Consumer.COMBAT))
        }
        // U4 (R10): seed the per-ship evasion jink phases for this battle from a decorrelated
        // sub-seed (master path) or the per-battle seed (shipped path). Ordinal restarts at 0 so a
        // fixed (scenario, masterSeed) replays each ship's phase identically.
        evasionPhaseSeed = masterSeed?.let { BattleSeeds.derive(it, BattleSeeds.Consumer.EVASION) }
            ?: nextBattleSeed
        nextEvasionOrdinal = 0L

        // Fresh result / stalemate-timeout state for the new scene (U6). Also
        // clears any stale result left on this singleton manager from a previous
        // match, so re-entering the game screen always starts clean.
        settleJob?.cancel()
        _gameResult.value = null
        _displayedResult.value = null
        elapsedBattleMs = 0L
        // Pre-arm so the first squadron tick emits the opening formation sample immediately.
        msSincePositionSample = POSITION_SAMPLE_INTERVAL_MS

        // Load designs and turret guns (cached after first load). Do NOT cache
        // [slots] in [lastLaunched] until the loader work succeeds — a throw
        // here would otherwise leave restartScene replaying a scene that
        // never started, producing a crash loop.
        val designs = shipDesignLoader.loadAll()
        val turretGuns = turretGunLoader.load()

        // Evaluate the spawn gate once per unique design (designs may be reused
        // across multiple slots, e.g., two player ships share player_ship).
        // Slice B Unit 4: replaces the Slice A `.getOrThrow()` calls that would
        // crash the whole scene on any bundled design failing conversion.
        val gateResults: Map<String, SpawnGateResult> = deployedSlots
            .map { it.designName }.distinct()
            .associateWith { name ->
                val design = designs[name]
                    ?: return@associateWith SpawnGateResult.ConversionFailed(
                        "missing bundled design '$name'",
                    )
                evaluateSpawnGate(design, turretGuns)
            }

        // Input controller is ALWAYS installed: it is the only pan/zoom
        // implementation (addToCameraPosition / multiplyScaleFactor), so removing
        // it would freeze the camera in exactly the spectator mode this phase
        // evaluates. Spectator gating (U6) lives on the *selection* half instead —
        // only human-controlled player ships are registered below, so an all-AI
        // scene has nothing selectable and taps issue no orders.
        val inputController = InputController(
            onPlotTap = { scenePos, playerCandidates, enemyCandidates ->
                commandManager.onPlotTap(scenePos, playerCandidates, enemyCandidates)
            },
        )
        this.inputController = inputController
        actorManager.add(inputController)

        // Accumulator for squadron grouping (Unit 2): one entry per successfully-spawned
        // ship, paired with its slot's grouping fields. Folded into runtime Squadrons
        // after the loop (groupIntoSquadrons) so an empty squadron (all members failed
        // their gate) never produces a live command squadron, and the grouping logic
        // stays pure/harness-free.
        val spawnedMembers = mutableListOf<SpawnedMember>()

        // --- Smoother battle starts (Unit 9, R18) ---------------------------------------------
        // Compute the opening geometry PURELY from the spawnable fleet (only slots whose gate is
        // Ready contribute — an unflightworthy/missing design is not on the field). Separation scales
        // with the fleet's longest weapon range + padding; the fleet launches at a fraction of its
        // slowest ship's terminal forward speed, closing toward the enemy. This is a spawn-path SEAM,
        // not a data-model change: nothing is serialized, and the slot positions stay authored — we
        // only translate each side rigidly along the closing axis and hand createShip a velocity.
        val spawnableSlots = deployedSlots.filter { gateResults.getValue(it.designName) is SpawnGateResult.Ready }
        val fleetStats = spawnableSlots.map { slot ->
            fleetShipStatsFor(slot.teamId, (gateResults.getValue(slot.designName) as SpawnGateResult.Ready).config)
        }
        val battlePlan = computeBattleStartPlan(fleetStats)
        val (playerCx, playerCy) = spawnableSlots
            .filter { it.teamId == Ship.TEAM_PLAYER }.map { it.position }.meanXY()
        val (enemyCx, enemyCy) = spawnableSlots
            .filter { it.teamId == Ship.TEAM_ENEMY }.map { it.position }.meanXY()
        val (playerTransform, enemyTransform) = computeTeamSpawnTransforms(
            playerCentroidX = playerCx,
            playerCentroidY = playerCy,
            enemyCentroidX = enemyCx,
            enemyCentroidY = enemyCy,
            separationM = battlePlan.separationM,
        )

        // Spawn loop — one slot at a time. Unready gates log and skip, letting
        // every other slot proceed independently. No single failure aborts the
        // scene setup.
        for (slot in deployedSlots) {
            when (val gate = gateResults.getValue(slot.designName)) {
                is SpawnGateResult.Ready -> {
                    // Battle-start seam (Unit 9, R18): translate this slot rigidly along the closing
                    // axis to the dynamic separation, and launch it at the clamped cruising velocity
                    // toward the enemy. Per-ship terminal-speed clamp means a plan above this hull's
                    // terminal never produces a runaway start (it would only decay under drag anyway).
                    val transform = if (slot.teamId == Ship.TEAM_PLAYER) playerTransform else enemyTransform
                    val spawnPosition = SceneOffset(
                        (slot.position.x.raw + transform.shiftX).sceneUnit,
                        (slot.position.y.raw + transform.shiftY).sceneUnit,
                    )
                    val shipTerminalSpeed = terminalForwardSpeedM(
                        gate.config.movementConfig.forwardThrust,
                        gate.config.movementConfig.forwardDragCoeff,
                    )
                    val initialVelocity = clampedCruisingVelocity(
                        cruisingSpeedM = battlePlan.cruisingSpeedM,
                        shipTerminalSpeedM = shipTerminalSpeed,
                        closingDirX = transform.closingDirX,
                        closingDirY = transform.closingDirY,
                    )
                    val ship = createShip(
                        config = gate.config,
                        position = spawnPosition,
                        rotation = slot.rotationDegrees.deg.rad,
                        teamId = slot.teamId,
                        targetProvider = if (slot.teamId == Ship.TEAM_PLAYER) {
                            { enemyShips }
                        } else {
                            { playerShips }
                        },
                        aiModules = if (slot.withAI) listOf(BasicAI()) else emptyList(),
                        drawOrder = slot.drawOrder,
                        initialVelocity = initialVelocity,
                    )
                    // Command registration (Unit 7): register every *grouped* ship with its
                    // squadron id so the InputController can resolve a tap → squadron. Player
                    // ships make their squadron selectable (the spectator gate is now "are there
                    // player squadrons" — an all-AI scene with no player squadron has nothing
                    // selectable, so taps issue no orders while pan/zoom still works). Enemy ships
                    // register as focus-fire designation targets. Ungrouped ships (squadronId ==
                    // null) are not registered (not commandable / not designable).
                    when (slot.teamId) {
                        Ship.TEAM_PLAYER -> inputController.registerPlayerShip(ship, slot.squadronId)
                        Ship.TEAM_ENEMY -> inputController.registerEnemyShip(ship, slot.squadronId)
                    }
                    // Squadron membership (Unit 2): record the spawned ship paired with
                    // its slot's grouping fields. A non-blank stable squadronId binds it
                    // to a squadron; null/blank degrades to ungrouped in groupIntoSquadrons
                    // (the ship still spawns) — never aborts the scene (Pattern B). The
                    // member id is re-keyed per squadron during the fold.
                    spawnedMembers.add(
                        SpawnedMember(
                            squadronId = slot.squadronId,
                            role = slot.squadronRole,
                            teamId = slot.teamId,
                            member = ship.asSquadronMember(id = slot.squadronId ?: slot.designName),
                            ship = ship,
                            deviationEnvelope = slot.deviationEnvelope,
                        ),
                    )
                }

                is SpawnGateResult.ConversionFailed -> println(
                    "[combat] skipped slot '${slot.designName}': conversion failed — ${gate.reason}",
                )

                is SpawnGateResult.Unflightworthy -> println(
                    "[combat] skipped slot '${slot.designName}': unflightworthy — " +
                        "mass=${gate.totalMass}, lift=${gate.totalLift}",
                )
            }
        }

        // Build runtime Squadrons from successfully-spawned members only — empty
        // squadrons never become live command squadrons. Each member is re-keyed under
        // its squadron so identity survives independent of list index.
        val (player, enemy) = groupIntoSquadrons(spawnedMembers)
        playerBindings.addAll(player)
        enemyBindings.addAll(enemy)

        // Snapshot each side's starting total mass once (R20 attrition currency, A4). Captured after
        // the spawn loop, when every surviving ship is on the field and still Active. Used only by the
        // battle clock; harmless (a couple of sums) when the clock is off.
        playerStartMass = playerShips.sumOf { it.spec.totalMass.toDouble() }.toFloat()
        enemyStartMass = enemyShips.sumOf { it.spec.totalMass.toDouble() }.toFloat()

        // Fresh enemy admiral per scene (Unit 6): a new RandomAdmiral re-seeds its timers/RNG so a
        // restart replays an identical, reproducible enemy order stream. Ticked from tickSquadrons.
        // U10 ablation lever (b): mode comes from Phase2AblationConfig (baseline AGGRESSION_WEIGHTED;
        // flip to PURE_RANDOM to isolate opponent legibility).
        // Harness master seed (U2, R2): when supplied, the admiral draws from a sub-seed decorrelated
        // from the combat stream, so different master seeds vary the enemy order stream too. With no
        // master seed it keeps RandomAdmiral's own default seed unchanged (R7).
        // Default RANDOM keeps the exact prior seeding/behaviour (R7 byte-identical); the launcher
        // can pick PASSIVE (a quiet enemy — good for isolating the player's behaviour) or SCRIPTED.
        // Phase 4 (doctrine): an assigned battleplan drives the side via a BattleplanAdmiral — the
        // L3/L2 executor on the same Admiral seam — overriding the AdmiralKind selector for that side.
        // Phase A always runs a passive enemy (battleplans?.enemy == null), so this branch is dormant
        // on the enemy side for the agency gate; the seam is in place for the Phase-B enemy admiral.
        // Foundation A opening-orders mode (Unit 7): compile the side's plan into per-division
        // commanders ONCE and leave the recurring admiral inert (PassiveAdmiral) — the divisions own
        // execution. Distinct from the recurring BattleplanAdmiral path a plan takes under the other
        // kinds; only entered when explicitly selected, so existing scenarios never touch it.
        enemyDivisionCommanders.clear()
        this.enemyAdmiral = if (enemyAdmiral == AdmiralKind.OPENING_ORDERS) {
            val plan = battleplans?.enemy
                ?: error("enemy side selected OPENING_ORDERS but no enemy battleplan was assigned")
            enemyDivisionCommanders += DivisionCommander.compileOpeningOrders(
                plan, Ship.TEAM_ENEMY, squadronsById(enemyBindings),
            )
            PassiveAdmiral
        } else {
            battleplans?.enemy?.let { plan -> BattleplanAdmiral(plan, Ship.TEAM_ENEMY, enemyPlanMode) }
                ?: when (enemyAdmiral) {
                    AdmiralKind.PASSIVE -> PassiveAdmiral
                    AdmiralKind.RANDOM -> RandomAdmiral(
                        random = masterSeed
                            ?.let { Random(BattleSeeds.derive(it, BattleSeeds.Consumer.ENEMY_ADMIRAL)) }
                            ?: Random(RandomAdmiral.DEFAULT_SEED),
                        mode = Phase2AblationConfig.ADMIRAL_MODE,
                    )
                    AdmiralKind.SCRIPTED -> ScriptedAdmiral()
                    // Handled by the outer branch; present only for `when` exhaustiveness.
                    AdmiralKind.OPENING_ORDERS -> PassiveAdmiral
                }
        }

        // Player-side admiral (harness plan U6, agency delta). PASSIVE (the default) is the shipped
        // behaviour — the player side runs on human input, so a no-op admiral is a behaviour-neutral
        // addition (R7). The harness supplies RANDOM/SCRIPTED to measure the win-rate lift of issuing
        // orders. A RANDOM player admiral draws from its OWN decorrelated sub-seed so a mirrored fleet
        // with a random admiral on each side is symmetric, not seed-sharing.
        // The player side runs its assigned plan (the plan-static/plan-active rungs of the agency
        // gate — Unit A5 supplies the plan); with no plan it falls back to the AdmiralKind selector,
        // whose PASSIVE default is the shipped human-commanded behaviour (R7 behaviour-neutral).
        playerDivisionCommanders.clear()
        this.playerAdmiral = if (playerAdmiral == AdmiralKind.OPENING_ORDERS) {
            val plan = battleplans?.player
                ?: error("player side selected OPENING_ORDERS but no player battleplan was assigned")
            playerDivisionCommanders += DivisionCommander.compileOpeningOrders(
                plan, Ship.TEAM_PLAYER, squadronsById(playerBindings),
            )
            PassiveAdmiral
        } else {
            battleplans?.player?.let { plan -> BattleplanAdmiral(plan, Ship.TEAM_PLAYER, playerPlanMode) }
                ?: when (playerAdmiral) {
                    AdmiralKind.PASSIVE -> PassiveAdmiral
                    AdmiralKind.RANDOM -> RandomAdmiral(
                        random = masterSeed
                            ?.let { Random(BattleSeeds.derive(it, BattleSeeds.Consumer.PLAYER_ADMIRAL)) }
                            ?: Random(RandomAdmiral.DEFAULT_SEED),
                        mode = Phase2AblationConfig.ADMIRAL_MODE,
                    )
                    AdmiralKind.SCRIPTED -> ScriptedAdmiral()
                    // Handled by the outer branch; present only for `when` exhaustiveness.
                    AdmiralKind.OPENING_ORDERS -> PassiveAdmiral
                }
        }

        // B4.1: bind the doctrine command seam to the player's plan (null when the player runs none),
        // so the "Concentrate" verb can toggle its mass-concentration intervention.
        doctrineCommandManager.bind(this.playerAdmiral as? BattleplanAdmiral)

        // Cache lastLaunched as soon as the spawn loop is done (item B unit 2a
        // pattern). Doing this BEFORE the camera setup means a hypothetical
        // throw from setCameraPosition / setScaleFactor doesn't leave
        // restartScene replaying the previous scene — it correctly re-runs
        // whatever just spawned. Camera setup is best-effort; an exception
        // there is recoverable on next Restart, but lastLaunched needs to
        // reflect what's actually live on the field. Cache the *deployed* slots (post-formation) so a
        // Restart reproduces the same formation even though restartScene doesn't re-pass the battleplan.
        lastLaunched = deployedSlots

        // Item C unit 7: centre the camera on the player-team centroid at scene
        // start so the battlefield is framed without requiring an immediate pan.
        // Initial zoom is a fixed scale chosen to frame a ~3km cruiser-class
        // engagement at typical 1080p+ resolutions; player can wheel-zoom from
        // there. Window-width-derived bounds are a future polish item.
        if (playerShips.isNotEmpty()) {
            viewportManager.setCameraPosition(playerShips.centroidPosition())
        } else {
            viewportManager.setCameraPosition(SceneOffset.Zero)
        }
        viewportManager.setScaleFactor(INITIAL_SCALE_FACTOR)

        // Add debug visualiser for all ships
        val debugVisualiser = DebugVisualiser()
        actorManager.add(debugVisualiser)

        // Radar plot (Radar View Phase 1 / U3): screen-space overlay that paints the
        // tactical field over all world rendering and draws ship icons + velocity
        // vectors. Grabs ActorManager/ViewportManager in its own onAdded. Cleared with
        // the scene via clearScene → actorManager.removeAll().
        actorManager.add(
            RadarOverlay(
                theme = battleTheme,
                showRangeRings = showRangeRings,
                // Arc/facing debug overlay (Turret-Arcs U1b): live per-turret arc snapshots, read
                // each frame the same way as showRangeRings, gated on its own display-layer flag.
                showTurretArcs = showTurretArcs,
                turretArcs = ::buildTurretArcSnapshots,
                // Command layer (Unit 8): live, position-resolved snapshots + the MVI command
                // surface + the awaiting-point cursor — all read live each frame, the same shape as
                // showRangeRings, so the plot and the command bar agree on every squadron's state.
                squadronSnapshots = ::buildCommandSnapshots,
                commandState = commandState,
            ),
        )

        // Sound-event bridge (Radar View Phase 1 / U7, R18): scene-scoped actor
        // that subscribes BattleEvents → AudioManager, so combat code stays free of
        // sound call sites. Cleared with the scene like RadarOverlay.
        actorManager.add(BattleSoundPlayer())

        // Combat narration log (Phase 3 / U2, R13): scene-scoped debug instrument that
        // prints module-level story moments (systems disabled/destroyed, ships lost) from
        // the same BattleEvents seam — the readable "why did it die" stream behind the
        // §9 legibility checkpoint. Same subscribe-on-add / reset-on-clearScene lifecycle.
        actorManager.add(CombatEventLogger())

        // Division decision legibility (Unit 13, R7): subscribe the team-relative status manager to
        // DivisionDecision events so the cue/log/detail DERIVE from the event stream (never a parallel
        // state read). reset() begins the scene with an empty log; attach() re-subscribes after
        // clearScene's BattleEvents.reset. A read-only consumer — it emits nothing and consumes no RNG,
        // so it is inert to the R7 impact-only event digest.
        divisionStatusManager.reset()
        divisionStatusManager.attach()

        // Post-loop fallback: if either team ended up with zero spawned ships
        // (every slot on that team failed a gate), resolve the match immediately
        // so the game doesn't hang waiting for destruction events that can't fire.
        val startupResult = when {
            playerShips.isEmpty() && enemyShips.isEmpty() -> GameResult.DEFEAT // no-one to play
            playerShips.isEmpty() -> GameResult.DEFEAT
            enemyShips.isEmpty() -> GameResult.VICTORY
            else -> null
        }
        if (startupResult != null) {
            println("[combat] match resolved at startup: $startupResult (no opponents left to spawn)")
            stateManager.updateIsRunning(false)
            // Degenerate (empty-field) result — show it immediately; there is no
            // final exchange to settle on.
            resolveResult(startupResult, settleBeforeDisplay = false)
        }
    }

    /**
     * No-decision detector (Radar View Phase 1 / U6, R14): if no side is wiped out
     * within [MAX_BATTLE_DURATION_MS] of *sim* time, surface
     * [GameResult.NO_DECISION] instead of letting a spectator battle hang silently.
     * This is also the stalemate signal U8's retune candidates need. Gated on an
     * unresolved result and `isRunning`, so pause and the settle window don't age
     * the clock.
     */
    override fun onUpdate(deltaTimeInMilliseconds: Int) {
        // INTRA-FRAME ORDERING (Unit 4): this manager is registered BEFORE the ActorManager
        // in AppComponent's KUBRIKO_GAME manager list, and Kubriko ticks managers in list
        // order (KubrikoImpl.onTick → managers.forEach { onUpdateInternal }). The ActorManager
        // is what drives every Ship.update / BasicAI.update (ActorManagerImpl.onUpdate →
        // activeDynamicActors.forEach { it.update(...) }). So this squadron tick is GUARANTEED
        // to run before any member's Ship.update in the same frame — members never act on a
        // one-frame-stale command/destination, which is fatal for the commit seam. Ships stay
        // independent Dynamic actors in the actor graph (we do not own/tick them here), so
        // rendering + collision are untouched.
        if (stateManager.isRunning.value) {
            tickSquadrons(deltaTimeInMilliseconds)
            // Re-publish the command surface from the live model (Unit 7): a squadron eliminated
            // under selection clears, and the bar's readout (state / posture / focus) tracks live
            // changes such as a Reposition completing → Idle. Cheap; allocation-light.
            commandManager.syncFromModel()
        }

        if (_gameResult.value != null) return
        if (!stateManager.isRunning.value) return
        advanceBattleClock(deltaTimeInMilliseconds)
    }

    /**
     * Advance the battle clock by [deltaMs] of sim time and, at the cap, resolve the result. With a
     * [battleClock] set (R20 / A4) the cap adjudicates on proportional mass-attrition (VICTORY / DEFEAT
     * / DRAW); with no clock (shipped default) the historical [MAX_BATTLE_DURATION_MS] stalemate timeout
     * fires `NO_DECISION`, unchanged (R7). Split out of [onUpdate] so it is testable without the
     * Kubriko-only `isRunning` / squadron-tick preamble; gated on an unresolved result so it can't
     * re-fire.
     */
    private fun advanceBattleClock(deltaMs: Int) {
        if (_gameResult.value != null) return
        elapsedBattleMs += deltaMs
        val clock = battleClock
        if (clock != null) {
            if (elapsedBattleMs >= clock.capMs) {
                val result = adjudicateOnAttrition(clock)
                println("[combat] battle clock hit ${clock.capMs}ms of sim time — adjudicated on attrition: $result")
                resolveResult(result, settleBeforeDisplay = true)
            }
        } else if (elapsedBattleMs >= MAX_BATTLE_DURATION_MS) {
            println("[combat] no decision within ${MAX_BATTLE_DURATION_MS}ms of sim time — declaring stalemate")
            resolveResult(GameResult.NO_DECISION, settleBeforeDisplay = true)
        }
    }

    /**
     * Adjudicate the battle on proportional mass-attrition at the clock cap (R20 / A4). Sums each side's
     * *surviving* mass (Active + Withdrawing — consistent with [isContesting]) and defers to the pure
     * [AttritionAdjudicator] against the snapshotted start masses and the config's draw band.
     */
    private fun adjudicateOnAttrition(clock: BattleClockConfig): GameResult {
        val playerCurrentMass = playerShips.filter { it.isContesting() }.sumOf { it.spec.totalMass.toDouble() }.toFloat()
        val enemyCurrentMass = enemyShips.filter { it.isContesting() }.sumOf { it.spec.totalMass.toDouble() }.toFloat()
        return AttritionAdjudicator.adjudicate(
            playerStartMass = playerStartMass,
            playerCurrentMass = playerCurrentMass,
            enemyStartMass = enemyStartMass,
            enemyCurrentMass = enemyCurrentMass,
            drawBandFraction = clock.drawBandFraction,
        )
    }

    /**
     * Per-frame squadron tick (Unit 4): for every live squadron on both sides, advance the
     * order→state machine, then push each Active member its command (always) and — while
     * Repositioning — its cluster destination via `ship.moveTo`. Run from [onUpdate], which is
     * guaranteed to execute before the per-ship `Ship.update`/`BasicAI` pass (see the ordering
     * note in [onUpdate]). Allocation-light and deterministic.
     */
    internal fun tickSquadrons(deltaTimeInMilliseconds: Int) {
        // Enemy admiral first (Unit 6): produce this frame's enemy orders BEFORE the squadron tick
        // executes them, so a freshly-issued order takes effect the same frame (no one-frame lag).
        // The player squadron anchors are the "forward" reference the admiral skews movement toward.
        when (val ea = enemyAdmiral) {
            // RandomAdmiral keeps its richer anchors-based tick (the shipped enemy path, unchanged).
            is RandomAdmiral -> ea.tick(
                squadrons = activeEnemySquadrons,
                opposingAnchors = playerBindings.mapNotNull { it.squadron.anchor() },
                deltaMs = deltaTimeInMilliseconds,
            )
            // Passive/scripted enemies (launcher-selected) use the plain Admiral.command path.
            else -> ea.command(
                ownSquadrons = activeEnemySquadrons,
                opposingSquadrons = activePlayerSquadrons,
                deltaMs = deltaTimeInMilliseconds,
            )
        }
        // Player admiral (harness U6). PassiveAdmiral (the shipped default) is a no-op, so this line
        // adds nothing to a normal frame (R7); the harness swaps in a real admiral to drive the
        // player side. Ticked here for the same reason as the enemy admiral — orders it produces
        // execute in the same frame's squadron tick below (no one-frame lag).
        playerAdmiral.command(
            ownSquadrons = activePlayerSquadrons,
            opposingSquadrons = activeEnemySquadrons,
            deltaMs = deltaTimeInMilliseconds,
        )
        // B4.1: advance the doctrine-command R21 cooldown clock (UI/gating only; no combat effect).
        doctrineCommandManager.tick(deltaTimeInMilliseconds)

        // Division commanders (Foundation A, Unit 7, R1–R4): in opening-orders mode each division
        // owns its own tactical execution — compiled ONCE from the opening battleplan at startScene,
        // with NO recurring admiral coordination. Ticked AFTER the (inert) admiral and BEFORE the
        // squadron tick so orders they issue take effect the same frame (admiral → division →
        // squadron → ship). Each side reads only a team-relative observation of the OTHER side
        // (observable state only — the structural authority boundary, R7b). Empty for every
        // non-opening-orders scenario, so this whole block is a no-op there (byte-identical).
        if (playerDivisionCommanders.isNotEmpty()) {
            val enemyObservation = observationOf(enemyBindings)
            for (commander in playerDivisionCommanders) commander.tick(enemyObservation, deltaTimeInMilliseconds)
        }
        if (enemyDivisionCommanders.isNotEmpty()) {
            val playerObservation = observationOf(playerBindings)
            for (commander in enemyDivisionCommanders) commander.tick(playerObservation, deltaTimeInMilliseconds)
        }

        // Per-frame fleet geometry (fleet-relative command model): compute the two fleet centres
        // ONCE before any per-squadron work, then derive each side's geometry (own/enemy centre)
        // so movement targets + side-of-axis are consistent across the frame.
        val playerCenter = playerBindings.mapNotNull { it.squadron.anchor() }.centroidOrNull()
        val enemyCenter = enemyBindings.mapNotNull { it.squadron.anchor() }.centroidOrNull()
        // Each side's per-squadron flank units (anchor, weapon reach, ship count) — the basis for the
        // OTHER side's position-aware flank stand-off. Computed once per frame.
        val playerUnits = buildFlankUnits(playerBindings)
        val enemyUnits = buildFlankUnits(enemyBindings)
        val playerGeometry = FleetGeometry(playerCenter, enemyCenter, enemyUnits = enemyUnits)
        val enemyGeometry = FleetGeometry(enemyCenter, playerCenter, enemyUnits = playerUnits)

        // Under-fire signal: drain each squadron's members' incoming-fire tallies and age the decay
        // window BEFORE the squadron tick, so the reflex (a Ready squadron under fire closes to
        // contact) reads this frame's signal with no one-frame lag. Runs for both sides every frame,
        // including squadrons with no fire (so the window decays back to None).
        for (binding in playerBindings) {
            binding.squadron.updateUnderFire(deltaTimeInMilliseconds, drainSquadronIncomingFire(binding))
        }
        for (binding in enemyBindings) {
            binding.squadron.updateUnderFire(deltaTimeInMilliseconds, drainSquadronIncomingFire(binding))
        }

        // The opposing side's bindings are passed so each squadron can lock onto the enemy squadron
        // its members make contact with, and filter its members' targets to that squadron's ships.
        for (binding in playerBindings) {
            applySquadronTick(binding, opposingBindings = enemyBindings, geometry = playerGeometry)
        }
        for (binding in enemyBindings) {
            applySquadronTick(binding, opposingBindings = playerBindings, geometry = enemyGeometry)
        }

        // Periodic squadron-position telemetry (BattleEvents.PositionSample). Cadence owned here so
        // observers never poll live actor state; carry the remainder so the average interval holds.
        msSincePositionSample += deltaTimeInMilliseconds
        if (msSincePositionSample >= POSITION_SAMPLE_INTERVAL_MS) {
            msSincePositionSample -= POSITION_SAMPLE_INTERVAL_MS
            emitPositionSamples()
        }
    }

    /** Emit one [PositionSample] per surviving squadron on both sides (skips eliminated clusters). */
    private fun emitPositionSamples() {
        for (binding in playerBindings) emitPositionSample(binding.squadron)
        for (binding in enemyBindings) emitPositionSample(binding.squadron)
        // U6 (schema v6): per-ship facing/kinematic telemetry on the SAME cadence. Read-only sampling
        // of already-computed rotation/position — consumes no RNG, so replay stays byte-identical.
        for (binding in playerBindings) emitFacingSamples(binding)
        for (binding in enemyBindings) emitFacingSamples(binding)
    }

    /** Emit one [ShipFacingSample] per Active ship in [binding] (skips absent / non-Active members). */
    private fun emitFacingSamples(binding: SquadronBinding) {
        val squadron = binding.squadron
        binding.ships.forEachIndexed { i, ship ->
            if (ship == null || ship.lifecycle !is ShipLifecycle.Active) return@forEachIndexed
            BattleEvents.emit(
                ShipFacingSample(
                    teamId = squadron.teamId,
                    squadronId = squadron.squadronId,
                    shipId = ship.displayName,
                    shipClass = ship.shipClass,
                    position = ship.body.position,
                    headingRad = ship.body.rotation.normalized,
                    threatFacing = binding.basicAis.getOrNull(i)?.facingIntent != null,
                ),
            )
        }
    }

    private fun emitPositionSample(squadron: Squadron) {
        val anchor = squadron.anchor() ?: return // no Active members → nothing to plot
        BattleEvents.emit(
            PositionSample(
                teamId = squadron.teamId,
                squadronId = squadron.squadronId,
                position = anchor,
                memberCount = squadron.survivingMemberCount(),
            ),
        )
    }

    /**
     * Publish [result]. Detection ([_gameResult]) and the [onGameResult] callback
     * fire immediately so re-fire gating and victory bookkeeping are unaffected;
     * the viewer-facing [_displayedResult] is held back by [RESULT_SETTLE_MS] when
     * [settleBeforeDisplay] is set (U6 settle window). First result wins — repeat
     * calls are ignored.
     */
    private fun resolveResult(result: GameResult, settleBeforeDisplay: Boolean) {
        if (_gameResult.value != null) return
        _gameResult.value = result
        onGameResult?.invoke(result)
        settleJob?.cancel()
        // `scope` is only available once the manager is attached to a live Kubriko
        // instance; without it (unit tests) there is no running sim to watch during
        // a settle window, so publish immediately.
        if (settleBeforeDisplay && isInitialized.value) {
            settleJob = scope.launch {
                delay(RESULT_SETTLE_MS)
                _displayedResult.value = result
            }
        } else {
            _displayedResult.value = result
        }
    }

    private fun createShip(
        config: ShipConfig,
        position: SceneOffset,
        rotation: AngleRadians,
        teamId: String,
        targetProvider: () -> List<Ship>,
        aiModules: List<AIModule>,
        drawOrder: Float,
        initialVelocity: SceneOffset = SceneOffset.Zero,
    ): Ship {
        // U4 (R10) ablation lever: when evasion is disabled, zero the authored jink envelope on a
        // spec copy (the authored data is untouched) so the SAME reference scenario runs with active
        // evasion OFF — the enabled-vs-baseline comparison U6 needs. Baseline `true` is a no-op.
        val evasionAdjusted = if (Phase2AblationConfig.EVASION_ENABLED) {
            config
        } else {
            config.copy(
                combatStats = config.combatStats.copy(
                    evasionJinkMagnitude = 0f,
                    evasionJinkPeriodMs = 0f,
                ),
            )
        }
        val spec = ShipSpec.fromConfig(evasionAdjusted)
        // Per-ship deterministic jink phase (radians), drawn in spawn order from the battle's
        // evasion sub-seed. Inert for a ship with a zero envelope; decorrelates squadron-mates
        // otherwise. Integer/float ops only ⇒ cross-platform-identical replay.
        val evasionPhase = evasionPhaseForOrdinal(nextEvasionOrdinal++)
        // U10 ablation lever (a): the coarse durability scalar multiplies every internal system's
        // maxHp at spawn (a copy of the authored specs — the authored data is untouched). Baseline
        // 1.0f is a no-op; raising it widens the time-to-kill window to probe commit-timing
        // sensitivity (see Phase2AblationConfig). <= 0f is ignored so a fat-finger can't spawn
        // zero-HP ships.
        val hpScalar = Phase2AblationConfig.DURABILITY_HP_SCALAR
        val scaledSystems = if (hpScalar > 0f && hpScalar != 1.0f) {
            config.internalSystems.map { it.copy(maxHp = it.maxHp * hpScalar) }
        } else {
            config.internalSystems
        }
        val systems = ShipSystems(scaledSystems)

        // Human-legible, battle-stable id (Phase 3 / U2, R13): "<team> <class> <n>", where n is a
        // per-(team, class) ordinal. Counted before the new ship joins its team list below, so the
        // first frigate is "enemy frigate 1". Lets the combat log collate a ship's module + loss
        // lines without a UUID.
        val sameClassCount = when (teamId) {
            Ship.TEAM_PLAYER -> playerShips
            Ship.TEAM_ENEMY -> enemyShips
            else -> emptyList()
        }.count { it.shipClass == spec.shipClass }
        val displayName = "$teamId ${spec.shipClass} ${sameClassCount + 1}"

        val ship = Ship(
            spec = spec,
            initialPosition = position,
            initialVelocity = initialVelocity,
            initialRotation = rotation,
            teamId = teamId,
            targetProvider = targetProvider,
            aiModules = aiModules,
            turretsConfig = config.turretConfigs,
            shipSystems = systems,
            drawingOrder = drawOrder,
            displayName = displayName,
            // Battle-scoped deterministic RNG (KTD8): one shared CombatRandom hands each shot a
            // per-projectile sub-seed in spawn order.
            nextProjectileRandom = { combatRandom.nextProjectileRandom() },
            // U4 (R10): per-ship active-evasion jink phase (deterministic, spawn-ordinal-seeded).
            evasionPhase = evasionPhase,
        )

        ship.onLifecycleTransition = ::onShipLifecycleTransition

        when (teamId) {
            Ship.TEAM_PLAYER -> playerShips.add(ship)
            Ship.TEAM_ENEMY -> enemyShips.add(ship)
        }

        actorManager.add(ship)
        return ship
    }

    /**
     * U4 (R10): the deterministic active-evasion jink phase (radians in `[0, 2π)`) for the ship with
     * spawn [ordinal]. Derives a well-separated value from [evasionPhaseSeed] via the shared
     * SplitMix64 finalizer, so adjacent ordinals (a squadron's members) get decorrelated phases and
     * a fixed `(scenario, masterSeed)` replays each phase identically. Integer/float ops only.
     */
    private fun evasionPhaseForOrdinal(ordinal: Long): Float {
        val mixed = CombatRandom.mixSeed(evasionPhaseSeed, ordinal)
        // Top 24 bits → a uniform fraction in [0,1), then scale to a full turn.
        val fraction = ((mixed ushr 40) and 0xFFFFFF).toFloat() / 0x1000000.toFloat()
        return fraction * TWO_PI_PHASE
    }

    /**
     * Single hook for all ship lifecycle transitions. Branches on [newState] to
     * separate observer concerns (match-tally fires on any transition, via the
     * still-contesting filter) from terminal concerns (cause-tagged logging
     * and backing-list cleanup fire only on [ShipLifecycle.Destroyed]).
     *
     * A `Withdrawing` ship still counts as **contesting** (U9, R9): a side is
     * defeated only once it has no `Active` *and* no `Withdrawing` ships left — a
     * cripple limping off the plot must not instant-defeat its own side, and it can
     * recover to `Active` before its drift timer expires. The ship removes itself
     * from the actor manager when it transitions to `Destroyed` — [GameStateManager]
     * only mutates its own backing team lists here.
     *
     * Intentionally does **not** pause the Kubriko loop when the result fires:
     * doing so freezes any in-flight drift animations mid-countdown, breaking the
     * brainstorm's "visibly drift before despawning" success criterion for the
     * last-ship-on-team case. The UI overlays sit on top of the running scene,
     * and ships self-remove on their terminal Destroyed transition.
     */
    internal fun onShipLifecycleTransition(ship: Ship, newState: ShipLifecycle) {
        // Match-tally on every transition. Gate on _gameResult so we don't re-fire
        // after the match has already been resolved (e.g., the terminal
        // Withdrawing → Destroyed(WITHDRAWN) transition on the last enemy ship).
        if (_gameResult.value == null) {
            val result = when {
                playerShips.none { it.isContesting() } -> GameResult.DEFEAT
                enemyShips.none { it.isContesting() } -> GameResult.VICTORY
                else -> null
            }
            if (result != null) {
                // Settle before showing the overlay so the viewer sees the final
                // exchange / last-ship drift (U6). The sim is intentionally NOT
                // paused here (see KDoc above), so drift continues during the window.
                resolveResult(result, settleBeforeDisplay = true)
            }
        }

        // Terminal cleanup on Destroyed.
        if (newState is ShipLifecycle.Destroyed) {
            println("[combat] ${ship.teamId} ship destroyed: ${newState.cause}")
            when (ship.teamId) {
                Ship.TEAM_PLAYER -> playerShips.remove(ship)
                Ship.TEAM_ENEMY -> enemyShips.remove(ship)
            }

            // ShipLost battle event (Radar View Phase 1 / U5, R10) — emitted from
            // INSIDE this existing single-subscriber hook (the plan's anti-clobber
            // decision), after the victory bookkeeping above so a throwing event
            // consumer (already isolated inside BattleEvents.emit) can never starve
            // the match tally. Fires at terminal Destroyed — the moment the icon
            // leaves the plot — not at Withdrawing entry, which is a status change
            // the radar shows via statusDisabled decoration (R11).
            BattleEvents.emit(
                ImpactEvent.ShipLost(
                    position = ship.body.position,
                    teamId = ship.teamId,
                    shipClass = ship.shipClass,
                    cause = newState.cause,
                    shipName = ship.displayName,
                ),
            )
        }
    }

    /**
     * Register a pre-built [ship] directly into its team's backing list and wire
     * its lifecycle hook. Used by unit tests that drive the transition hook
     * without going through [createShip] — that path calls `actorManager.add`,
     * which requires a live Kubriko harness to satisfy child-actor `onAdded`.
     */
    internal fun registerShipForTest(ship: Ship) {
        ship.onLifecycleTransition = ::onShipLifecycleTransition
        when (ship.teamId) {
            Ship.TEAM_PLAYER -> playerShips.add(ship)
            Ship.TEAM_ENEMY -> enemyShips.add(ship)
        }
    }

    /**
     * Arm the battle clock (R20 / A4) for a unit test and snapshot the start masses from the ships
     * already registered — the [startScene] path can't run without a live Kubriko harness (see
     * [registerShipForTest]). Register all ships first, then call this, then apply attrition and drive
     * [onUpdate].
     */
    internal fun configureBattleClockForTest(clock: BattleClockConfig) {
        battleClock = clock
        playerStartMass = playerShips.sumOf { it.spec.totalMass.toDouble() }.toFloat()
        enemyStartMass = enemyShips.sumOf { it.spec.totalMass.toDouble() }.toFloat()
    }

    /**
     * Advance the battle clock from a unit test, bypassing [onUpdate]'s Kubriko-only `isRunning` /
     * squadron-tick preamble (the manager isn't attached to a live Kubriko here).
     */
    internal fun advanceBattleClockForTest(deltaMs: Int) = advanceBattleClock(deltaMs)

    /** The clock-off stalemate timeout, exposed for the flag-off characterization test. */
    internal val maxBattleDurationMsForTest: Long get() = MAX_BATTLE_DURATION_MS

    /**
     * Restart the most recently launched scene. Replays the cached
     * [lastLaunched] slot list (custom scenario or demo) — `clearScene` does
     * not clear that cache, so the result-screen "Restart" button always
     * re-runs whatever the dev was playing. Falls back to the demo if no
     * `startScene` has run yet (defensive — shouldn't happen in normal flow).
     */
    suspend fun restartScene() {
        _gameResult.value = null
        clearScene()
        // Replay with the same master seed if one was set (U2): a seeded restart reproduces the
        // battle exactly. Null (shipped game) keeps clearScene's fresh per-battle seed.
        startScene(lastLaunched ?: DemoScenarioPreset.SLOTS, masterSeed = masterSeed)
    }

    /**
     * Reset Kubriko-side actor state so a fresh scene can be set up. Does NOT
     * clear [lastLaunched] — that cache decouples restart from scene transitions
     * so a result → clear → restart cycle still replays the right slots.
     */
    fun clearScene() {
        // Scene-scoped event lifecycle backstop (U5): subscribers normally detach
        // in their actor's onRemoved (triggered by removeAll below), but resetting
        // the emission point guarantees a result → restart cycle can never
        // accumulate stale subscribers even if a consumer's cleanup misses.
        // Reset FIRST so nothing dispatched during actor teardown can reach a
        // consumer that is itself being torn down.
        BattleEvents.reset()
        actorManager.removeAll()
        playerShips.clear()
        enemyShips.clear()
        // Runtime squadrons are rebuilt from scratch on the next startScene (Unit 2).
        playerBindings.clear()
        enemyBindings.clear()
        // Opening-orders division commanders are recompiled from the plan on the next startScene (U7).
        playerDivisionCommanders.clear()
        enemyDivisionCommanders.clear()
        // Drop any command selection/mode so a restart starts with nothing selected (Unit 7).
        commandManager.reset()
        // The old scene's InputController is removed with removeAll above; drop the reference so the
        // radar command layer's reticle reads no stale cursor across a restart (Unit 8).
        inputController = null
        // Cancel any pending settle so a result→exit cycle can't surface a stale
        // overlay after the scene is gone (U6). startScene re-zeroes the rest.
        settleJob?.cancel()
        _displayedResult.value = null
        // Fresh deterministic RNG for the next battle (KTD8): a new seed so successive battles
        // diverge, while each remains replayable from its own seed.
        combatRandom = CombatRandom(++nextBattleSeed)
    }

    /**
     * Mean SceneOffset of every ship's body position in the receiver list.
     * Item C unit 7: used by `startScene` to centre the camera on the player
     * team at scene start. Caller verifies the list is non-empty.
     */
    private fun List<Ship>.centroidPosition(): SceneOffset =
        // Caller verifies the list is non-empty (camera-centring at scene start).
        map { it.body.position }.centroidOrNull() ?: SceneOffset.Zero

    private companion object {
        /**
         * Initial camera zoom at scene start. Empirically chosen to frame a
         * ~3km cruiser-class engagement at typical 1080p+ resolutions: at
         * 1920px wide, scale 0.5f shows ~3840 m of world horizontally. Player
         * can wheel-zoom to taste from there; bounds are clamped at the
         * `ViewportManager` level (see `AppComponent.ViewportManager`).
         */
        const val INITIAL_SCALE_FACTOR = 0.5f

        /**
         * Wall-clock delay between result detection and surfacing the result
         * overlay (U6 settle window). Long enough to register the final explosion
         * / last-ship drift; short enough not to feel like a hang.
         */
        const val RESULT_SETTLE_MS = 2500L

        /**
         * Sim-time cadence between [PositionSample] telemetry batches (~1 s). Fixed here in the loop;
         * observers consume the events rather than choosing when to sample.
         */
        const val POSITION_SAMPLE_INTERVAL_MS = 1000L

        /**
         * Sim-time cutoff after which an undecided battle is declared a stalemate
         * (U6 no-decision detector). Sits beyond the ~3–8 min decisive-battle band
         * U8 tunes toward, so progressing battles don't false-trip; configurable.
         */
        const val MAX_BATTLE_DURATION_MS = 10 * 60 * 1000L

        /** A full turn in radians — the range of a per-ship evasion jink phase (U4, R10). */
        const val TWO_PI_PHASE = 6.2831855f
    }
}
