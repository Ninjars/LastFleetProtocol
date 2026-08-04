package jez.lastfleetprotocol.prototype.components.game.ai

import com.pandulapeter.kubriko.helpers.extensions.length
import com.pandulapeter.kubriko.helpers.extensions.normalized
import com.pandulapeter.kubriko.helpers.extensions.rad
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.AngleRadians
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.combat.FireReservationLedger
import jez.lastfleetprotocol.prototype.components.game.managers.Phase2AblationConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatBehaviour
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementPosture
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementRange
import jez.lastfleetprotocol.prototype.components.game.squadron.MovementBehaviour
import jez.lastfleetprotocol.prototype.components.game.squadron.OrbitDirection
import jez.lastfleetprotocol.prototype.components.game.squadron.SquadronController
import kotlin.math.cos
import kotlin.math.sin

/**
 * Basic combat AI that selects the nearest valid target from the ship's
 * target provider, keeps turrets tracking, and — **only when its squadron is
 * committed** — manoeuvres to weapon range.
 *
 * ## Phase 2 control inversion (Unit 3, R12)
 *
 * Phase 1 `BasicAI` re-decided move-and-engage *every frame*: it self-selected the
 * nearest target and always orbited it. Phase 2 inverts this — the squadron is the
 * unit of command, and `BasicAI` now **consumes** an externally-set command rather than
 * deciding for itself whether to close. The squadron tick (Unit 4) sets [command] each
 * frame *before* this ship's update runs; the default ([SquadronCommand.HoldAndFire],
 * never committed) is the defensive baseline if nothing sets it.
 *
 * The seam is modelled as **one sealed [SquadronCommand]** read through a single
 * exhaustive `when` (learnings Pattern A) — not parallel booleans:
 *
 * | command state | fire-control (retarget + setTarget) | move-to-engage (`moveTo` orbit) |
 * |---|---|---|
 * | HoldAndFire (Idle/Held) | yes | **no** |
 * | Repositioning            | yes | no (destination comes from the squadron tick, not here) |
 * | Committed                | yes | **yes** — the Phase-1 orbit, unchanged |
 *
 * **Fire-control is unchanged from Phase 1 and runs in every non-eliminated state.** Only
 * the `moveTo`-to-engage call is gated on [SquadronState.Committed]. A held squadron must
 * never close on its own — that gate is what keeps *commit* a deliberate player act (C1).
 *
 * The committed branch reuses the exact Phase-1 [calculateEngagementPosition] /
 * [ORBIT_RANGE_FRACTION] orbit math: the inversion is *control* (who decides), not the
 * numeric movement model. The characterization tests prove this is bit-for-bit preserved.
 *
 * Item C unit 6: orbit-engagement distance is derived from the ship's actual
 * largest turret effective range (which itself is computed from drag-aware
 * projectile physics), not a global hardcode. The [fallbackWeaponRange] is
 * used only for ships with no turrets (e.g., unarmed scenarios) — armed
 * ships orbit at [ORBIT_RANGE_FRACTION] × largest-turret effective range,
 * comfortably inside their own firing range.
 */
class BasicAI(
    private val fallbackWeaponRange: Float = 300f,
    private val retargetIntervalMs: Int = 500,
) : AIModule {
    private var retargetTimerMs: Int = 0
    private var currentTarget: Ship? = null

    /**
     * Spinal-aim hysteresis latch (U3, R3, C3). True while the ship is holding its hull on the
     * primary spinal's firing solution; the enter (1.2×) / exit (1.35×) range fractions differ, so
     * this remembers which side of the band we were on and prevents the heading source flip-flopping
     * for a ship translating near the boundary. Per-ship state, dies with the actor.
     */
    private var spinalAiming: Boolean = false

    /**
     * U5 (R11) threat-facing hysteresis anchor: the facing intent chosen last frame, fed back into
     * [ThreatFacing.evaluate] so two near-equal facings never oscillate. Public (read-only) so
     * telemetry (U6) can recover the facing decision and its [ThreatFacing.Reason]. Null whenever the
     * ship is not currently threat-facing (no threat, no faster attacker, or the ablation is off).
     */
    var facingIntent: ThreatFacing.FacingIntent? = null
        private set

    /**
     * The attack-run state machine (U4), created lazily since only `combatBehaviour = "attack_run"`
     * ships use it. Per-`BasicAI` (hence per-ship) so its phase/latched-target state dies with the
     * actor — no cross-battle leakage, no injected manager (per the game-state dual-instance doc).
     */
    private val attackRun: AttackRunBehaviour by lazy { AttackRunBehaviour() }

    /**
     * The squadron command this AI consumes each frame. **Set externally by the squadron tick
     * (Unit 4) before [update] runs.** Defaults to [SquadronCommand.HoldAndFire] — the defensive
     * baseline: fire freely but never auto-commit / never move-to-engage on its own. Modelled as a
     * single sealed value (Pattern A) so [update] branches through one exhaustive `when`.
     */
    var command: SquadronCommand = SquadronCommand.HoldAndFire
        private set

    /**
     * Push the squadron command into this AI (the consumption seam for Unit 4). Idempotent and
     * allocation-free; carries the [SquadronState] (gates move-to-engage) and the standing
     * [EngagementPosture] for the committed branch. Call every tick before the ship updates.
     */
    fun setCommand(command: SquadronCommand) {
        this.command = command
    }

    override fun update(ship: Ship, deltaMs: Int) {
        // U4 (R4/C4): attack-run ships hand movement, heading, targeting, and rearm to their own
        // REPOSITION→RUN→BREAK state machine. Line ships keep the orbit/chase + spinal-aim path.
        if (ship.combatBehaviour == CombatBehaviour.ATTACK_RUN) {
            attackRun.update(ship, command)
            return
        }

        val target = updateFireControl(ship, deltaMs)

        // Move-to-engage is gated on Committed ONLY (R12). Held/Idle/Repositioning never run the
        // ship's own target-relative orbit: held never closes (commit stays a player act), and a
        // repositioning ship's destination is owned by the squadron tick (Unit 4), not BasicAI.
        when (val c = command) {
            is SquadronCommand.Committed ->
                if (target != null) {
                    // U9 (R9): the combat manoeuvre is a BOUNDED deviation from the squadron's persisted
                    // formation slot — the division movement intent survives contact. When the tick
                    // supplies no slot (degenerate geometry / fixtures) this is the pre-U9 free orbit.
                    moveToEngage(
                        ship, target, c.resolvedPosture(ship), c.orbitDirection, c.attackBearingRad,
                        c.formationSlot, c.deviationEnvelope,
                    )
                }
                // else: no valid target ⇒ local engagement pressure has cleared. The tick already set
                // this ship's destination to its formation slot, so it RE-FORMS (U9, R9) rather than
                // coasting on a stale orbit point — no move-to-engage override here.
            SquadronCommand.HoldAndFire,
            SquadronCommand.Repositioning -> Unit // fire-control only; no move-to-engage here.
        }

        // Heading precedence (highest wins): U3 spinal aim > U5 threat-facing > normal derivation.
        // A ship with a primary spinal weapon, committed and inside the C3 envelope, holds its hull on
        // the firing solution. Otherwise a ship that cannot outrun its attackers keeps its strongest
        // facet toward the dominant threat (U5, R11). Everyone else gets null → unchanged derivation.
        ship.setDesiredHeading(resolveSpinalAim(ship, target) ?: resolveThreatFacing(ship))
    }

    /**
     * U5 (R11): the hull heading for a ship that **cannot outrun its attackers** — keep the strongest
     * facet + usable firing arcs toward the dominant threat and deny the rear. Returns null (normal
     * heading derivation) unless the ship is (a) actually under pre-impact fire ([Ship.incomingThreat],
     * U2) and (b) faced by at least one enemy meaningfully faster than it (an attacker it cannot
     * escape). Both are observable-state gates (R7b), so a symmetric peer engagement trips neither and
     * this stays inert there. The dominant-threat bearing comes from U2's readout; nearer faster
     * attackers add spread, so the compromise facing protects the rear against a multi-bearing raid.
     * The chosen [ThreatFacing.FacingIntent] is latched in [facingIntent] for hysteresis + telemetry.
     */
    private fun resolveThreatFacing(ship: Ship): AngleRadians? {
        if (!Phase2AblationConfig.THREAT_FACING_ENABLED) {
            facingIntent = null
            return null
        }
        val threat = ship.incomingThreat
        val armour = ship.threatFacingArmour
        if (!threat.isThreatened || armour == null) {
            facingIntent = null
            return null
        }

        val myTop = ship.topSpeedProxy
        val bearings = ArrayList<ThreatFacing.ThreatBearing>()
        // Dominant incoming-fire bearing (U2), weighted above individual attacker positions.
        if (threat.bearingX != 0f || threat.bearingY != 0f) {
            bearings.add(ThreatFacing.ThreatBearing(threat.bearingX, threat.bearingY, DOMINANT_THREAT_WEIGHT))
        }
        var hasFasterAttacker = false
        for (enemy in ship.targetProvider()) {
            if (!enemy.isValidTarget()) continue
            if (enemy.topSpeedProxy <= myTop * CANNOT_ESCAPE_SPEED_RATIO) continue
            hasFasterAttacker = true
            val delta = enemy.body.position - ship.body.position
            val dist = delta.length().raw
            if (dist < 1f || dist > THREAT_FACING_RANGE_M) continue
            bearings.add(
                ThreatFacing.ThreatBearing(
                    dirX = delta.x.raw / dist,
                    dirY = delta.y.raw / dist,
                    weight = THREAT_FACING_RANGE_M / (THREAT_FACING_RANGE_M + dist),
                ),
            )
        }
        if (!hasFasterAttacker || bearings.isEmpty()) {
            facingIntent = null
            return null
        }

        val intent = ThreatFacing.evaluate(
            threats = bearings,
            armour = armour,
            arcs = ship.firingArcs,
            currentFacingRad = ship.body.rotation.raw,
            previous = facingIntent,
        )
        facingIntent = intent
        return intent.headingRad.rad
    }

    /**
     * The spinal-aim heading for this frame, or null when the ship should navigate normally. Spinal
     * aim is **Committed-only** (C3): outside Committed — or with no target, or no spinal mount — the
     * hull steers by travel/target as before. Within Committed it engages on a hysteretic range
     * envelope ([SpinalAim]) so the heading source doesn't flip-flop at the boundary.
     */
    private fun resolveSpinalAim(ship: Ship, target: Ship?): AngleRadians? {
        if (command !is SquadronCommand.Committed || target == null) {
            spinalAiming = false
            return null
        }
        val range = ship.primarySpinalEffectiveRangeM()
        val distance = (target.body.position - ship.body.position).length().raw
        spinalAiming = SpinalAim.shouldAim(spinalAiming, distance, range)
        return if (spinalAiming) ship.primarySpinalAimBearing() else null
    }

    /**
     * Phase-1 fire-control, unchanged and state-independent (runs in every non-eliminated state):
     * retarget on [retargetIntervalMs] and push the chosen target to the ship's turrets via
     * [Ship.setTarget]. Returns the live valid target (or null), which the committed branch then
     * orbits. Carried out before the move gate so committing mid-interval engages the already-held
     * target immediately rather than waiting a full retarget cycle.
     */
    private fun updateFireControl(ship: Ship, deltaMs: Int): Ship? {
        val targets = ship.targetProvider()

        retargetTimerMs -= deltaMs
        if (retargetTimerMs <= 0) {
            retargetTimerMs = retargetIntervalMs
            if (ship.shipSystems.hasFireControl()) {
                // U12 (R13): consult the fire-reservation ledger so this ship doesn't pile onto a
                // target whose destruction its team's committed fire already assures, while sticking
                // to its incumbent unless a switch clears a margin (anti-thrash). Flag off ⇒ the exact
                // pre-U12 suitability pick (byte-identical baseline).
                currentTarget = if (Phase2AblationConfig.RESERVATIONS_ENABLED) {
                    reservationAwareTarget(ship, targets, currentTarget)
                } else {
                    mostSuitableTarget(ship, targets)
                }
            }
        }

        val target = currentTarget
        return if (target != null && target.isValidTarget()) {
            ship.setTarget(target)
            target
        } else {
            currentTarget = null
            ship.setTarget(null)
            null
        }
    }

    /**
     * The committed move-to-engage, now posture-driven (R6).
     *
     * **Invariant:** committed + [EngagementPosture.Default] (Orbit + Effective) reproduces the
     * exact Phase-1 orbit bit-for-bit — Effective maps to [ORBIT_RANGE_FRACTION] and Orbit keeps
     * the perpendicular-offset geometry, so the characterization tests stay green. The two axes:
     * - [EngagementRange]: Effective orbits at [ORBIT_RANGE_FRACTION], Close at [CLOSE_RANGE_FRACTION]
     *   (nearer the target), Far at [FAR_RANGE_FRACTION] (standing off at the outer firing edge — kite).
     * - [MovementBehaviour]: Orbit keeps the perpendicular `sideOffset`; Chase drops it so the ship
     *   closes directly toward engagement range instead of arcing around.
     * - [OrbitDirection]: which side the Orbit perpendicular offset goes — CounterClockwise is the
     *   Phase-1 side (so default posture+direction is unchanged), Clockwise mirrors it. The squadron
     *   latches this from its side of the inter-fleet axis so a flanking squadron keeps its sweep.
     */
    private fun moveToEngage(
        ship: Ship,
        target: Ship,
        posture: EngagementPosture,
        orbitDirection: OrbitDirection,
        attackBearingRad: Float?,
        formationSlot: SceneOffset?,
        deviationEnvelope: Float,
    ) {
        val engagementRange = computeEngagementRange(ship, posture.range)
        val engagementPosition = calculateEngagementPosition(
            ship, target, engagementRange, posture.movement, orbitDirection, attackBearingRad,
        )
        // U9 (R9): keep the target-relative orbit/chase/attack-geometry point, but express it as a
        // deviation from the persisted formation slot bounded by the envelope — so the division's
        // movement intent survives contact and the ship re-forms once its local need ends. With no
        // slot (degenerate geometry / fixtures) this is the exact pre-U9 orbit (byte-identical).
        ship.moveTo(boundedDeviation(formationSlot, engagementPosition, deviationEnvelope))
    }

    /**
     * U9 (R9): clamp a desired combat [target] point to within [envelope] of the formation [slot].
     * The direction toward the desired point is preserved; only its distance from the slot is capped,
     * so the ship still manoeuvres toward its orbit/chase/rear-access point but never abandons the
     * formation. A `null` slot means "no persisted intent" ⇒ return the desired point unchanged
     * (pre-U9 free orbit). Closed-form (no per-tick loop).
     */
    private fun boundedDeviation(slot: SceneOffset?, target: SceneOffset, envelope: Float): SceneOffset {
        if (slot == null) return target
        val offset = target - slot
        val dist = offset.length()
        return if (dist.raw <= envelope) target else slot + offset.normalized() * envelope
    }

    /**
     * Engagement distance = [rangeFraction] × the ship's largest turret effective range, where the
     * fraction comes from the posture's [EngagementRange] (Effective ⇒ [ORBIT_RANGE_FRACTION],
     * Close ⇒ [CLOSE_RANGE_FRACTION]). Falls back to [fallbackWeaponRange] for ships without
     * turrets. Invariant: orbit distance < effective range (so the AI engages inside firing range).
     */
    private fun computeEngagementRange(ship: Ship, range: EngagementRange): Float {
        val fraction = when (range) {
            EngagementRange.Effective -> ORBIT_RANGE_FRACTION
            EngagementRange.Close -> CLOSE_RANGE_FRACTION
            EngagementRange.Far -> FAR_RANGE_FRACTION
        }
        val maxTurretRange = ship.maxTurretEffectiveRangeM()
        return if (maxTurretRange > 0f) {
            maxTurretRange * fraction
        } else {
            fallbackWeaponRange
        }
    }

    private fun calculateEngagementPosition(
        ship: Ship,
        target: Ship,
        engagementRange: Float,
        movement: MovementBehaviour,
        orbitDirection: OrbitDirection,
        attackBearingRad: Float?,
    ): SceneOffset {
        // U5 (R17): an assigned attack bearing places the ship at its distributed rear-access quarter
        // (target centre + range along the assigned world bearing), replacing the single-orbit sweep
        // so a faster squadron spreads across the target's exposed rear instead of bunching. The
        // movement intent (reach that standoff and fight) is preserved — only the standoff point moves.
        if (attackBearingRad != null) {
            return target.body.position + SceneOffset(
                x = (cos(attackBearingRad) * engagementRange).sceneUnit,
                y = (sin(attackBearingRad) * engagementRange).sceneUnit,
            )
        }

        val toTarget = target.body.position - ship.body.position
        val distance = toTarget.length()

        if (distance.raw < 1f) {
            return target.body.position + SceneOffset(
                x = engagementRange.sceneUnit,
                y = 0f.sceneUnit,
            )
        }

        val direction = toTarget.normalized()
        val rangeOffset = direction * engagementRange

        // Orbit (Phase-1 geometry): bias the standoff point to the side via a perpendicular offset
        // so the ship arcs around the target. Chase: drop the side offset so the ship drives
        // straight toward engagement range (a more direct close).
        val sideFraction = when (movement) {
            MovementBehaviour.Orbit -> ORBIT_SIDE_OFFSET_FRACTION
            MovementBehaviour.Chase -> 0f
        }
        if (sideFraction == 0f) {
            return target.body.position - rangeOffset
        }
        // The perpendicular side selects the sweep handedness. CounterClockwise is the Phase-1 side
        // (preserves the characterization); Clockwise mirrors it.
        val perpendicular = when (orbitDirection) {
            OrbitDirection.CounterClockwise -> SceneOffset(
                x = (-direction.y.raw).sceneUnit,
                y = direction.x.raw.sceneUnit,
            )
            OrbitDirection.Clockwise -> SceneOffset(
                x = direction.y.raw.sceneUnit,
                y = (-direction.x.raw).sceneUnit,
            )
        }
        val sideOffset = perpendicular * (engagementRange * sideFraction)
        return target.body.position - rangeOffset + sideOffset
    }

    private companion object {
        /**
         * Orbit fraction of the ship's largest turret effective range (the **Effective** posture
         * band). Invariant: `ORBIT_RANGE_FRACTION < 1.0f` — the AI orbits inside firing range, so its
         * turrets can actually shoot the target it's pursuing.
         *
         * **Spinal-Weapons U5 (R5) retune: 0.8 → 0.65.** The drag model puts shell arrival speed at
         * `1 − 0.7 × (d/R)` of muzzle, so AP effectiveness collapses at long range: at 0.8×R shells
         * land at 44% muzzle (AP effectively dead), at 0.65×R at ~55% — inside the `fleet_design.md`
         * §5 "effective" band (50–75%) where same-tier AP is at least marginal. This is the single
         * named orbit constant (RHO pattern); its debug mirror is `DebugVisualiser.RANGE_RING_ORBIT_FRACTION`.
         */
        const val ORBIT_RANGE_FRACTION = 0.65f

        /**
         * Engagement fraction for the **Close** range posture — nearer the target than the
         * Effective (Phase-1) [ORBIT_RANGE_FRACTION]. **Placeholder — tunable.** Kept < 1.0 so
         * Close still engages comfortably inside firing range.
         */
        const val CLOSE_RANGE_FRACTION = 0.4f

        /**
         * Engagement fraction for the **Far** (kite) range band — Phase-4 battleplans (R7). Held near
         * the *outer* edge of firing range, above [ORBIT_RANGE_FRACTION], so a screening squadron
         * stands off at maximum reach with neutral/negative closure rather than orbiting inside like
         * Effective/Close. Single named boundary constant (RHO pattern, physics-tuning learning); kept
         * `< 1.0` so `Far` still holds *inside* firing range (its turrets remain live while it kites).
         */
        const val FAR_RANGE_FRACTION = 0.9f

        /**
         * Perpendicular side-offset fraction (of engagement range) for the **Orbit** movement
         * behaviour — the Phase-1 value, preserved so Orbit + Effective is bit-for-bit identical
         * to Phase 1. Chase uses 0 (drives straight in). **Tunable.**
         */
        const val ORBIT_SIDE_OFFSET_FRACTION = 0.3f

        /**
         * U5 (R11): the dominant incoming-fire bearing (U2 threat readout) is weighted this much
         * higher than an individual attacker's position bearing in the threat-facing score, so the
         * facing tracks where the fire is actually converging while nearer attackers only shade it.
         */
        const val DOMINANT_THREAT_WEIGHT = 2f

        /**
         * U5 (R11): an enemy must be at least this multiple of the ship's own top-speed proxy to
         * count as an attacker it "cannot escape" — the gate that opens threat-facing. A symmetric
         * peer (ratio ~1) never qualifies, so a peer engagement is inert (and, for the default roster,
         * absorbed by the documented digest re-pin rather than silently changing peer behaviour).
         */
        const val CANNOT_ESCAPE_SPEED_RATIO = 1.1f

        /** U5 (R11): only attackers within this range (metres) contribute a spread bearing to the facing. */
        const val THREAT_FACING_RANGE_M = 4000f
    }
}

/**
 * The AI-side projection of a squadron's command, consumed by [BasicAI] via one exhaustive `when`
 * (learnings Pattern A). This is the **engagement seam**: the squadron tick translates a squadron's
 * `(order, combatState, posture)` into one of these and pushes it to each member's
 * [BasicAI.setCommand] each frame, *before* the per-ship update runs.
 *
 * Deliberately a small AI-local sealed type rather than the full `Squadron`: `BasicAI` only needs to
 * know *whether to move-to-engage* and *with what posture/direction*, not the whole command model.
 *
 * | SquadronCommand | driven by | move-to-engage |
 * |---|---|---|
 * | [HoldAndFire]   | Unengaged + halt (Ready/Hold) | no  |
 * | [Repositioning] | Unengaged + a movement target | no (squadron tick owns the destination) |
 * | [Committed]     | Engaged                       | yes (orbit, [posture]/[orbitDirection]-driven) |
 *
 * Eliminated squadrons issue no command (their members run no AI per the `Ship.update` lifecycle
 * gate), so there is no eliminated case here.
 */
sealed interface SquadronCommand {

    /**
     * Idle or Held — hold station and fire freely; never close on a target. The **default** for an
     * unset/defensive `BasicAI` so a ship with no squadron driving it never auto-commits.
     */
    data object HoldAndFire : SquadronCommand

    /**
     * Executing a movement verb. Fire-control runs; the ship's own target-relative orbit does **not**
     * (the squadron tick supplies the cluster destination via `ship.moveTo`, Unit 4).
     */
    data object Repositioning : SquadronCommand

    /**
     * Engaged — release the target-relative orbit and close on the locked target. [posture] is the
     * standing engagement posture (range + Orbit/Chase) **or `null`** when the admiral has issued no
     * explicit posture (Spinal-Weapons U5, R5) — the ship then falls back to its *authored default*
     * ([Ship.defaultCombatPosture]), the bottom of the precedence chain
     * *manual order > plan directive > authored default*. [orbitDirection] is the latched sweep
     * direction (CW/CCW per the squadron's side of the inter-fleet axis), applied to the Orbit
     * perpendicular offset. Explicit default posture + CounterClockwise reproduces the Phase-1 orbit
     * (at the U5 range fraction).
     */
    data class Committed(
        val posture: EngagementPosture? = null,
        val orbitDirection: OrbitDirection = OrbitDirection.CounterClockwise,
        /**
         * U5 (R17): this member's **assigned attack bearing** (world-space radians, from the target's
         * centre out to the standoff quarter), or `null` to use the legacy single-[orbitDirection]
         * orbit. Set per-member by the squadron tick's attack-geometry distribution only when the
         * squadron is faster than its target; `null` everywhere else keeps the orbit byte-identical.
         */
        val attackBearingRad: Float? = null,
        /**
         * U9 (R9): this member's **formation slot** — the persisted division/squadron movement intent,
         * the world point the cluster is steering it to (the tick's `repositionDestination` around the
         * order's movement target). The committed combat manoeuvre (orbit/chase/attack-geometry) is
         * applied as a **bounded deviation from this slot**, so the division's movement intent survives
         * contact. `null` ⇒ no persisted intent this frame (degenerate geometry / pure unit fixtures);
         * the ship then free-orbits exactly as pre-U9.
         */
        val formationSlot: SceneOffset? = null,
        /**
         * U9 (R9): the radius (scene units) the combat manoeuvre may pull this ship off its
         * [formationSlot] before it is clamped back toward the slot. Always resolved to a finite value
         * by the tick (`squadron.deviationEnvelope ?: SquadronController.NEUTRAL_DEVIATION_ENVELOPE_M`);
         * only consulted when [formationSlot] is non-null.
         */
        val deviationEnvelope: Float = SquadronController.NEUTRAL_DEVIATION_ENVELOPE_M,
    ) : SquadronCommand {
        /** The posture to fight with: the explicit admiral order if any, else [ship]'s authored default. */
        fun resolvedPosture(ship: Ship): EngagementPosture = posture ?: ship.defaultCombatPosture
    }
}

/**
 * Pure spinal-aim envelope logic (Spinal-Weapons U3, R3, C3), factored out of [BasicAI] so the
 * hysteresis is unit-testable without a ship. A spinal ship holds its hull on the firing solution
 * while its target is inside the envelope; the enter/exit fractions differ so a ship translating
 * near the boundary keeps one heading source rather than flip-flopping frame to frame.
 */
internal object SpinalAim {
    /** Enter spinal-aim when the target is within this multiple of the spinal's effective range. */
    const val ENTER_FRACTION = 1.2f

    /** Once aiming, keep aiming out to this (wider) multiple — the hysteresis band. */
    const val EXIT_FRACTION = 1.35f

    /**
     * Whether to hold spinal aim this frame. [currentlyAiming] carries the latch; [distance] is the
     * range to the target and [range] the spinal's effective range (≤ 0 ⇒ no spinal ⇒ never aim).
     */
    fun shouldAim(currentlyAiming: Boolean, distance: Float, range: Float): Boolean {
        if (range <= 0f) return false
        val fraction = if (currentlyAiming) EXIT_FRACTION else ENTER_FRACTION
        return distance <= range * fraction
    }
}

/**
 * Nearest valid target among [candidates] for [ship], honouring its focus-fire [Ship.targetFilter]
 * (default [Ship.TargetFilter.All] admits everything → globally-nearest, R10). Shared by [BasicAI]'s
 * fire-control and the attack-run behaviour's REPOSITION target pick. Allocation-free in the loop.
 */
internal fun nearestValidTarget(ship: Ship, candidates: List<Ship>): Ship? {
    var nearest: Ship? = null
    var nearestDistSq = Float.MAX_VALUE
    val filter = ship.targetFilter
    for (candidate in candidates) {
        if (!candidate.isValidTarget()) continue
        if (!filter.allows(candidate)) continue
        val delta = candidate.body.position - ship.body.position
        val distSq = delta.length().raw.let { it * it }
        if (distSq < nearestDistSq) {
            nearestDistSq = distSq
            nearest = candidate
        }
    }
    return nearest
}

/**
 * The most *suitable* fire-control target among [candidates] for [ship] (Spinal-Weapons U6, R6):
 * the enemy with the highest [TargetSuitability] score, honouring the ship's focus-fire
 * [Ship.targetFilter] exactly as [nearestValidTarget] does. Distinct from that function — which the
 * attack-run REPOSITION pick still uses for run geometry — this drives which enemy the turrets shoot.
 *
 * **Tie-break (deterministic, R7):** primary key is the suitability score; ties break to the *nearer*
 * candidate, and exact score-and-distance ties to the first in [candidates] order (the stable
 * targetProvider ordering). This keeps the plan's list-order stability while preserving today's
 * nearest-target behaviour whenever suitability is flat — including when no candidate is damageable
 * (all score 0), so a ship with nothing it can hurt still closes on the nearest to change that.
 * Allocation- and RNG-free in the loop.
 */
internal fun mostSuitableTarget(ship: Ship, candidates: List<Ship>): Ship? {
    val filter = ship.targetFilter
    var best: Ship? = null
    var bestScore = -1f
    var bestDistSq = Float.MAX_VALUE
    for (candidate in candidates) {
        if (!candidate.isValidTarget()) continue
        if (!filter.allows(candidate)) continue
        val score = TargetSuitability.score(ship, candidate)
        val delta = candidate.body.position - ship.body.position
        val distSq = delta.length().raw.let { it * it }
        if (score > bestScore || (score == bestScore && distSq < bestDistSq)) {
            bestScore = score
            bestDistSq = distSq
            best = candidate
        }
    }
    return best
}

/**
 * Suitability margin (fraction) a *new* target's score must beat the still-viable [incumbent] by
 * before fire control switches to it (U12, R13 anti-thrash — the fire-control analogue of R7c's
 * response hysteresis). Without it, near-simultaneous 500ms retargets across a division would herd
 * on and off a dying target at cadence. Only a materially better target (or the incumbent becoming
 * overkilled / invalid) clears the margin, so per-ship target switches stay well bounded. Tunable.
 */
private const val TARGET_SWITCH_MARGIN = 0.25f

/**
 * **Reservation-aware fire-control target pick (U12, R13, AE7).** Chooses the enemy this ship's
 * turrets should engage, consulting the team-local [FireReservationLedger] so the division balances
 * over- and under-commitment:
 *
 *  - A candidate is **open** (still worth fresh fire) while its team's committed in-flight expected
 *    damage has NOT yet reached the finishing margin against its class durability
 *    ([FireReservationLedger.isSufficientlyReserved] `== false`) — its destruction is materially
 *    uncertain. Once committed fire suffices, it is **handled** and the next salvo redirects off it.
 *  - **Never withholds fire.** If every candidate is already handled (or a sole target is), the ship
 *    still fires — it holds its incumbent to avoid thrash, else takes the best by suitability. Only
 *    the *choice between* live targets is steered; a target is never left un-engaged while fire is
 *    available (no under-commitment).
 *  - **Sticky.** While the [incumbent] stays open, a switch requires a new target to beat it by
 *    [TARGET_SWITCH_MARGIN]; an overkilled or invalid incumbent is abandoned immediately.
 *
 * Tie-breaks match [mostSuitableTarget] exactly (higher score, then nearer, then candidate order) so
 * behaviour degrades cleanly to the pre-U12 pick when no reservations exist. RNG-free and
 * deterministic given the (deterministic) ledger and candidate order.
 */
internal fun reservationAwareTarget(ship: Ship, candidates: List<Ship>, incumbent: Ship?): Ship? {
    val teamId = ship.teamId
    val filter = ship.targetFilter
    var bestOpen: Ship? = null
    var bestOpenScore = -1f
    var bestOpenDistSq = Float.MAX_VALUE
    var bestAny: Ship? = null
    var bestAnyScore = -1f
    var bestAnyDistSq = Float.MAX_VALUE
    var incumbentViable = false
    var incumbentOpen = false
    var incumbentScore = -1f
    for (candidate in candidates) {
        if (!candidate.isValidTarget()) continue
        if (!filter.allows(candidate)) continue
        val score = TargetSuitability.score(ship, candidate)
        val delta = candidate.body.position - ship.body.position
        val distSq = delta.length().raw.let { it * it }
        val open = !FireReservationLedger.isSufficientlyReserved(teamId, candidate.displayName, candidate.nominalDurability)
        if (score > bestAnyScore || (score == bestAnyScore && distSq < bestAnyDistSq)) {
            bestAnyScore = score
            bestAnyDistSq = distSq
            bestAny = candidate
        }
        if (open && (score > bestOpenScore || (score == bestOpenScore && distSq < bestOpenDistSq))) {
            bestOpenScore = score
            bestOpenDistSq = distSq
            bestOpen = candidate
        }
        if (candidate === incumbent) {
            incumbentViable = true
            incumbentOpen = open
            incumbentScore = score
        }
    }
    return when {
        // At least one target's destruction is still uncertain ⇒ fire there. Stay on an open
        // incumbent unless a materially better open target clears the switch margin.
        bestOpen != null ->
            if (incumbentViable && incumbentOpen && bestOpenScore <= incumbentScore * (1f + TARGET_SWITCH_MARGIN)) {
                incumbent
            } else {
                bestOpen
            }
        // Every live target is already handled (or the sole target is) ⇒ never withhold: keep firing
        // on a still-valid incumbent (no flicker), else the best by suitability.
        bestAny != null -> if (incumbentViable) incumbent else bestAny
        else -> null
    }
}
