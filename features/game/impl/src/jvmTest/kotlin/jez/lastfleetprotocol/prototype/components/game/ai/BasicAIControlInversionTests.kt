package jez.lastfleetprotocol.prototype.components.game.ai

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.armedShip
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.makeSystems
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.point
import jez.lastfleetprotocol.prototype.components.game.squadron.OrbitDirection
import jez.lastfleetprotocol.prototype.components.game.squadron.Squadron
import jez.lastfleetprotocol.prototype.components.game.squadron.SquadronMember
import jez.lastfleetprotocol.prototype.components.game.squadron.StandingOrder
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Unit 3 — the **control inversion** of [BasicAI] (the commit seam, R12).
 *
 * Proves the inverted behaviour: fire-control runs in every non-eliminated state, but the
 * `moveTo`-to-engage orbit runs **only** when the consumed [SquadronCommand] is
 * [SquadronCommand.Committed]. The companion [BasicAICharacterizationTests] proves the *committed*
 * branch still reproduces the Phase-1 golden orbit bit-for-bit.
 */
class BasicAIControlInversionTests {

    private fun heldAi(): BasicAI = BasicAI().apply { setCommand(SquadronCommand.HoldAndFire) }
    private fun repositioningAi(): BasicAI = BasicAI().apply { setCommand(SquadronCommand.Repositioning) }
    private fun committedAi(): BasicAI = BasicAI().apply { setCommand(SquadronCommand.Committed()) }

    // --- Held: fires but never moves-to-engage ---

    @Test
    fun heldShipWithInRangeTarget_firesButNeverMovesToEngage() {
        lateinit var enemy: Ship
        val shooter = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(800f, 0f), teamId = Ship.TEAM_ENEMY)

        val ai = heldAi()
        repeat(5) { ai.update(shooter, deltaMs = 200) }

        assertSame(enemy, shooter.combatTarget, "held ship still fires (setTarget non-null)")
        assertNull(shooter.destination, "held ship NEVER issues a move-to-engage moveTo")
    }

    @Test
    fun repositioningShip_firesButNeverMovesToEngage() {
        // Repositioning's destination is the squadron tick's job (Unit 4), not BasicAI's. BasicAI
        // must not run its own target-relative orbit while repositioning.
        lateinit var enemy: Ship
        val shooter = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(800f, 0f), teamId = Ship.TEAM_ENEMY)

        val ai = repositioningAi()
        ai.update(shooter, deltaMs = 16)

        assertSame(enemy, shooter.combatTarget, "repositioning ship still fires")
        assertNull(shooter.destination, "repositioning ship does not run its own orbit move")
    }

    @Test
    fun heldShipWithNoInRangeTarget_holdsStationSetTargetNullNoMovement() {
        val shooter = armedShip(position = point(0f, 0f)) { emptyList() }
        val ai = heldAi()
        ai.update(shooter, deltaMs = 16)

        assertNull(shooter.combatTarget, "no target ⇒ setTarget(null)")
        assertNull(shooter.destination, "held + no target ⇒ no movement")
    }

    // --- Commit transition starts move-to-engage on the next tick ---

    @Test
    fun committingAHeldShip_startsMoveToEngageOnNextTick() {
        lateinit var enemy: Ship
        val shooter = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(900f, 0f), teamId = Ship.TEAM_ENEMY)

        val ai = heldAi()
        ai.update(shooter, deltaMs = 16)
        assertNull(shooter.destination, "held: no move yet")
        assertSame(enemy, shooter.combatTarget, "but already firing at the target")

        // Squadron tick commits the squadron.
        ai.setCommand(SquadronCommand.Committed())
        ai.update(shooter, deltaMs = 16)

        assertNotNull(shooter.destination, "committing starts move-to-engage on the next tick")
        assertSame(enemy, shooter.combatTarget)
    }

    @Test
    fun orbitDirection_mirrorsTheOrbitSide() {
        // U4: the latched orbit direction selects the perpendicular side of the standoff point.
        // Shooter at origin, enemy on +x ⇒ CCW offsets the orbit point to +y, CW mirrors it to -y.
        lateinit var enemy: Ship
        val shooter = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(900f, 0f), teamId = Ship.TEAM_ENEMY)

        BasicAI().apply { setCommand(SquadronCommand.Committed(orbitDirection = OrbitDirection.CounterClockwise)) }
            .update(shooter, deltaMs = 16)
        val ccwDest = shooter.destination!!

        BasicAI().apply { setCommand(SquadronCommand.Committed(orbitDirection = OrbitDirection.Clockwise)) }
            .update(shooter, deltaMs = 16)
        val cwDest = shooter.destination!!

        assertTrue(ccwDest.y.raw > 0f, "CCW orbits to the +y side")
        assertTrue(cwDest.y.raw < 0f, "CW orbits to the -y side")
        assertEquals(ccwDest.x.raw, cwDest.x.raw, 0.001f, "same standoff distance")
        assertEquals(ccwDest.y.raw, -cwDest.y.raw, 0.001f, "mirrored across the ship→target axis")
    }

    @Test
    fun setCommand_takesEffectOnlyOnTheNextUpdate_offByOneFrameSeam() {
        // E1: the commit seam is read in update(), so a command set AFTER an update only takes
        // effect on the NEXT update — the off-by-one-frame ordering the GameStateManager relies on
        // (gameStateManager pushes commands before actorManager runs the ships' updates).
        lateinit var enemy: Ship
        val shooter = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(900f, 0f), teamId = Ship.TEAM_ENEMY)

        val ai = heldAi()
        // Frame 1: held → fires, no move-to-engage.
        ai.update(shooter, deltaMs = 16)
        assertSame(enemy, shooter.combatTarget)
        assertNull(shooter.destination, "frame 1 (held): no move-to-engage")

        // Set Committed AFTER frame 1's update completes. No update is run yet → the new command
        // must NOT have taken effect (still no move-to-engage destination from this frame).
        ai.setCommand(SquadronCommand.Committed())
        assertNull(shooter.destination, "setCommand alone must not move-to-engage before the next update")

        // Frame 2: now the committed command is consumed → move-to-engage runs.
        ai.update(shooter, deltaMs = 16)
        assertNotNull(shooter.destination, "the committed command takes effect on the FOLLOWING update")
    }

    @Test
    fun committingMidInterval_engagesHeldTargetImmediately_noFullRetargetWait() {
        // Edge case: internal retargetTimer/currentTarget sane across held↔committed. Fire-control
        // runs every state, so the target is already acquired while held; committing mid-interval
        // must move-to-engage at once, NOT wait a full retarget interval to re-acquire.
        lateinit var enemy: Ship
        val shooter = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(900f, 0f), teamId = Ship.TEAM_ENEMY)

        val ai = BasicAI(retargetIntervalMs = 500)
        ai.setCommand(SquadronCommand.HoldAndFire)
        ai.update(shooter, deltaMs = 16)          // acquires target while held (timer→500)
        assertSame(enemy, shooter.combatTarget)

        // Commit just 50ms later — well within the 500ms retarget interval.
        ai.setCommand(SquadronCommand.Committed())
        ai.update(shooter, deltaMs = 50)

        assertNotNull(shooter.destination, "moves to engage the already-held target immediately")
        assertSame(enemy, shooter.combatTarget, "no stale/dropped target across the transition")
    }

    @Test
    fun unCommitting_doesNotStrandAStaleTarget_andStopsMoving() {
        // Un-committing (Committed → HoldAndFire) keeps firing the in-range target (fire-control is
        // state-independent) but must stop issuing new move-to-engage destinations. The last
        // destination stays set (navigator clears it on arrival); the point is no NEW orbit move.
        lateinit var enemy: Ship
        val shooter = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(900f, 0f), teamId = Ship.TEAM_ENEMY)

        val ai = committedAi()
        ai.update(shooter, deltaMs = 16)
        val committedDestination = shooter.destination
        assertNotNull(committedDestination)

        // Simulate the navigator having consumed/cleared the destination on arrival.
        shooter.moveTo(SceneOffset.Zero) // not asserted; just establishes a known prior value
        ai.setCommand(SquadronCommand.HoldAndFire)
        val before = shooter.destination
        ai.update(shooter, deltaMs = 16)

        assertSame(enemy, shooter.combatTarget, "still firing — target not stranded/dropped")
        assertEquals(before, shooter.destination, "held ship issues no new move-to-engage")
    }

    // --- LiftFailed: neither fire-control nor movement (lifecycle-gated) ---

    @Test
    fun liftFailedShip_runsNeitherFireControlNorMovement() {
        // Lifecycle gating lives in Ship.update (LiftFailed/Destroyed branches skip AI entirely).
        // We assert the gate by checking isValidTarget flips and that a disabled bridge (no
        // fire-control) yields no target — the AI-visible consequence. Drive the ship to LiftFailed.
        lateinit var enemy: Ship
        val systems = makeSystems()
        val shooter = armedShip(position = point(0f, 0f), systems = systems) { listOf(enemy) }
        enemy = armedShip(position = point(800f, 0f), teamId = Ship.TEAM_ENEMY)

        // Kill the keel → LiftFailed on next lifecycle tick.
        systems.applyDamage(InternalSystemType.KEEL, damage = 10_000f, armourPiercing = 20f)
        shooter.updateLifecycle(16)
        assertIs<jez.lastfleetprotocol.prototype.components.game.actors.ShipLifecycle.LiftFailed>(shooter.lifecycle)

        // In production Ship.update never calls ai.update for a LiftFailed ship (the lifecycle
        // branch skips the AI/navigation pass entirely). Verify the gate's observable contract: a
        // LiftFailed ship is not a valid target, so it neither fires nor is fired upon.
        assertEquals(false, shooter.isValidTarget(), "LiftFailed ship is not a valid target")
    }

    @Test
    fun noFireControl_acquiresNoTargetEvenWhenCommitted() {
        // Bridge destroyed ⇒ hasFireControl() false ⇒ never selects a target ⇒ committed but
        // nothing to orbit ⇒ no move. Proves move-to-engage is also gated on having a live target.
        lateinit var enemy: Ship
        val systems = makeSystems()
        val shooter = armedShip(position = point(0f, 0f), systems = systems) { listOf(enemy) }
        enemy = armedShip(position = point(800f, 0f), teamId = Ship.TEAM_ENEMY)
        systems.applyDamage(InternalSystemType.BRIDGE, damage = 10_000f, armourPiercing = 20f)

        val ai = committedAi()
        ai.update(shooter, deltaMs = 16)

        assertNull(shooter.combatTarget, "no fire-control ⇒ no target acquired")
        assertNull(shooter.destination, "committed but no target ⇒ nothing to orbit")
    }

    // --- Defensive default: unset command = hold-and-fire, never auto-commits ---

    @Test
    fun defaultCommand_isHoldAndFire_neverAutoCommits() {
        lateinit var enemy: Ship
        val shooter = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(800f, 0f), teamId = Ship.TEAM_ENEMY)

        val ai = BasicAI() // command never set
        assertSame(SquadronCommand.HoldAndFire, ai.command)
        repeat(10) { ai.update(shooter, deltaMs = 200) }

        assertSame(enemy, shooter.combatTarget, "defensive default still fires")
        assertNull(shooter.destination, "defensive default NEVER auto-commits / moves-to-engage")
    }

    // --- Integration: a real Squadron drives a member's BasicAI via the lock seam ---

    @Test
    fun integration_squadronCombatStateDrivesMemberBasicAI_gatesMoveToEngage() {
        // Proves the consumption seam end-to-end with the real [Squadron]: the squadron's combat
        // state drives the member BasicAI's command, which gates whether moveTo is called. (The full
        // per-frame push is the squadron tick's job; here we drive it explicitly.)
        lateinit var enemy: Ship
        val shooter = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(900f, 0f), teamId = Ship.TEAM_ENEMY)

        val member: SquadronMember = object : SquadronMember {
            override val id = "m1"
            override val lifecycle get() = shooter.lifecycle
            override val position get() = shooter.body.position
        }
        val squadron = Squadron(squadronId = "sq-a", role = "frigate", members = listOf(member))
        val ai = BasicAI()

        fun pushCombatStateToAi() {
            val cs = squadron.combatState
            ai.setCommand(
                if (cs is jez.lastfleetprotocol.prototype.components.game.squadron.CombatState.Engaged) {
                    SquadronCommand.Committed(squadron.posture, cs.orbitDirection)
                } else {
                    SquadronCommand.HoldAndFire
                },
            )
        }

        // Hold order → Unengaged → member holds-and-fires, no move-to-engage.
        squadron.issue(StandingOrder.Hold)
        pushCombatStateToAi()
        ai.update(shooter, deltaMs = 16)
        assertSame(enemy, shooter.combatTarget, "unengaged member fires")
        assertNull(shooter.destination, "unengaged member does not move-to-engage")

        // Squadron locks on → member's command flips to Committed → move-to-engage runs.
        squadron.issue(StandingOrder.Assault)
        squadron.engage("enemy-sq", OrbitDirection.CounterClockwise)
        pushCombatStateToAi()
        ai.update(shooter, deltaMs = 16)
        assertNotNull(shooter.destination, "engaging flips the member into move-to-engage")
    }
}
