package jez.lastfleetprotocol.prototype.components.game.managers

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.actors.ShipSpec
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAI
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.armedShip
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.point
import jez.lastfleetprotocol.prototype.components.game.ai.SquadronCommand
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementPosture
import jez.lastfleetprotocol.prototype.components.game.squadron.OrbitDirection
import jez.lastfleetprotocol.prototype.components.game.squadron.Squadron
import jez.lastfleetprotocol.prototype.components.game.squadron.SquadronController
import jez.lastfleetprotocol.prototype.components.game.squadron.StandingOrder
import jez.lastfleetprotocol.prototype.components.game.squadron.asSquadronMember
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.TurretConfig
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * **Unit 9 (R9): movement intent persists through contact.**
 *
 * The pre-U9 `applySquadronTick` Engaged branch *dropped* the cluster movement target (`moveTarget =
 * null`) and handed movement entirely to the per-ship orbit — the exact intent-drop named in the
 * plan's Problem Frame. U9 replaces that with: the division/squadron movement intent **persists**
 * through contact (the cluster target is still computed and each engaged member is still pushed its
 * formation slot), and the per-ship combat manoeuvre (orbit/chase/attack-geometry) becomes a
 * **bounded deviation** from that slot, with **re-formation** to the slot once a member's local
 * target clears.
 *
 * These are the pure/allocation-conscious behaviours (no Kubriko harness):
 *  - the tick keeps computing + pushing the movement intent while engaged (happy path, AE5 substrate);
 *  - a saturating envelope bounds the combat deviation without discarding the division goal (edge);
 *  - `BasicAI`'s committed branch clamps the orbit point into the envelope (the deviation);
 *  - a committed ship with no live target re-forms to its slot rather than coasting (re-formation).
 *
 * The full AE5 "division geometry recognisable through contact" integration is verified via the
 * Gate 2 dry run (`ref-gate2-condition-change`) in `:tools:sim-runner`; the U4/U5 facing/evasion
 * gate behaviours are unaffected and stay green in their own suites.
 */
class MovementIntentPersistenceTests {

    private val tol = 0.5f

    /** An armed ship carrying its own [BasicAI] (so `applySquadronTick` drives it end-to-end). */
    private fun aiShip(
        position: SceneOffset = SceneOffset.Zero,
        teamId: String = Ship.TEAM_PLAYER,
        targetProvider: () -> List<Ship> = { emptyList() },
    ): Ship = Ship(
        spec = ShipSpec(
            totalMass = 100f,
            movementConfig = MovementConfig(
                forwardThrust = 0f, lateralThrust = 0f, reverseThrust = 0f, angularThrust = 0f,
            ),
            combatStats = CombatStats(evasionModifier = 1f),
            hulls = emptyList(),
        ),
        initialPosition = position,
        teamId = teamId,
        targetProvider = targetProvider,
        aiModules = listOf(BasicAI()),
        shipSystems = BasicAITestShips.makeSystems(),
        turretsConfig = listOf(
            TurretConfig(offsetX = 0f, offsetY = 0f, pivotX = 0f, pivotY = 0f, gunData = BasicAITestShips.standardGun),
        ),
    )

    private fun ai(ship: Ship): BasicAI = ship.aiModules.filterIsInstance<BasicAI>().single()

    private fun dist(a: SceneOffset, b: SceneOffset) = hypot(a.x.raw - b.x.raw, a.y.raw - b.y.raw)

    /**
     * Build an engaged Assault squadron (player) locked onto a nearby enemy squadron, with the fleet
     * geometry's enemy centre — the division movement goal — placed far ahead at [goal]. The enemy
     * ship sits close (in weapon range) so the tick keeps the squadron Committed.
     */
    private class EngagedFixture(
        val playerBinding: SquadronBinding,
        val player: Ship,
        val enemyBinding: SquadronBinding,
        val geometry: FleetGeometry,
    )

    private fun engagedAssault(goal: SceneOffset, envelope: Float? = null): EngagedFixture {
        lateinit var enemy: Ship
        val player = aiShip(point(0f, 0f)) { listOf(enemy) }
        enemy = aiShip(point(400f, 0f), teamId = Ship.TEAM_ENEMY)
        val playerSquadron = Squadron(
            "sq", "cruiser", listOf(player.asSquadronMember("m0")),
            teamId = Ship.TEAM_PLAYER, deviationEnvelope = envelope,
        )
        playerSquadron.issue(StandingOrder.Assault)
        playerSquadron.engage("enemy-sq", OrbitDirection.CounterClockwise)
        val enemySquadron = Squadron("enemy-sq", "cruiser", listOf(enemy.asSquadronMember("e0")), teamId = Ship.TEAM_ENEMY)
        return EngagedFixture(
            playerBinding = SquadronBinding(playerSquadron, listOf(player)),
            player = player,
            enemyBinding = SquadronBinding(enemySquadron, listOf(enemy)),
            geometry = FleetGeometry(ownCenter = point(0f, 0f), enemyCenter = goal),
        )
    }

    // ---- Happy path: the movement intent survives contact (AE5 substrate) ----

    @Test
    fun engagedTick_keepsComputingAndPushingTheDivisionMovementIntent() {
        val goal = point(6000f, 0f)
        val f = engagedAssault(goal)

        applySquadronTick(f.playerBinding, opposingBindings = listOf(f.enemyBinding), geometry = f.geometry)

        val cmd = ai(f.player).command
        assertTrue(cmd is SquadronCommand.Committed, "still engaged ⇒ Committed, was $cmd")
        // PRE-U9 the engaged branch dropped the target: destination + lastMovementTarget were null and
        // the command carried no slot. U9: the intent PERSISTS through contact.
        assertEquals(goal.x.raw, f.playerBinding.lastMovementTarget!!.x.raw, tol, "division goal persists")
        val slot = cmd.formationSlot
        assertNotNull(slot, "engaged member now carries its formation slot")
        assertEquals(goal.x.raw, slot.x.raw, tol, "single-member slot forms up on the goal")
        assertEquals(
            SquadronController.NEUTRAL_DEVIATION_ENVELOPE_M, cmd.deviationEnvelope, tol,
            "no authored envelope ⇒ the neutral default (same code path as legacy presets)",
        )
        val dest = f.player.destination
        assertNotNull(dest, "the tick pushes the formation slot as the base movement intent")
        assertEquals(goal.x.raw, dest.x.raw, tol, "net progress: steered toward the division goal, not held")
    }

    @Test
    fun engagedTick_isDeterministic() {
        fun run(): SceneOffset {
            val f = engagedAssault(point(5000f, 2000f))
            applySquadronTick(f.playerBinding, opposingBindings = listOf(f.enemyBinding), geometry = f.geometry)
            return f.player.destination!!
        }
        val a = run()
        val b = run()
        assertEquals(a.x.raw, b.x.raw, 0f)
        assertEquals(a.y.raw, b.y.raw, 0f)
    }

    // ---- Edge: a saturating envelope bounds the deviation, goal retained ----

    @Test
    fun envelopeSaturatingThreat_boundsCombatDeviation_withoutDiscardingDivisionGoal() {
        val goal = point(6000f, 0f)
        val envelope = 200f
        val f = engagedAssault(goal, envelope = envelope)

        applySquadronTick(f.playerBinding, opposingBindings = listOf(f.enemyBinding), geometry = f.geometry)
        // Drive one frame so BasicAI computes the committed (bounded) manoeuvre.
        f.player.update(16)

        val slot = goal // single-member slot forms up on the goal
        val dest = f.player.destination!!
        // The ship yields LOCALLY toward the fight but stays inside the envelope of its slot — the
        // division goal is not abandoned (the intent is still the goal, only bounded-ly deviated).
        assertTrue(
            dist(dest, slot) <= envelope + tol,
            "combat deviation must stay within the ${envelope}m envelope of the slot (was ${dist(dest, slot)})",
        )
        // It DID deviate toward the enemy (−x from the slot) rather than sitting inertly on the slot.
        assertTrue(dest.x.raw < slot.x.raw, "the bounded deviation pulls toward the target (−x)")
        assertEquals(goal.x.raw, f.playerBinding.lastMovementTarget!!.x.raw, tol, "division goal retained mid-fight")
    }

    // ---- The deviation: BasicAI clamps the orbit point into the envelope ----

    @Test
    fun committedBranch_clampsOrbitPointToTheFormationEnvelope() {
        lateinit var enemy: Ship
        val shooter = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(1000f, 0f), teamId = Ship.TEAM_ENEMY)
        val slot = point(0f, 0f) // treat the ship's own position as its formation slot
        val envelope = 100f

        // The unclamped Phase-1 orbit point is ~0.65×800 = 520m off (target − range·dir + perp·side),
        // comfortably beyond the 100m envelope, so the clamp must bind.
        val ai = BasicAI().apply {
            setCommand(SquadronCommand.Committed(EngagementPosture.Default, formationSlot = slot, deviationEnvelope = envelope))
        }
        ai.update(shooter, deltaMs = 16)

        val dest = shooter.destination!!
        assertEquals(
            envelope, dist(dest, slot), tol,
            "the orbit point is pulled back onto the envelope boundary (bounded deviation, R9)",
        )
        // Direction preserved: the standoff point sits between ship and target (+x here), so the
        // clamped deviation still points that way — the ship manoeuvres toward the target, bounded.
        assertTrue(dest.x.raw > slot.x.raw, "clamp preserves the manoeuvre direction toward the target")
    }

    @Test
    fun committedBranch_nullSlot_isPreU9FreeOrbit_byteIdentical() {
        lateinit var enemy: Ship
        val shooter = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(1000f, 0f), teamId = Ship.TEAM_ENEMY)

        // No formation slot (degenerate geometry / fixtures) ⇒ the ship free-orbits exactly as pre-U9.
        val ai = BasicAI().apply { setCommand(SquadronCommand.Committed(EngagementPosture.Default)) }
        ai.update(shooter, deltaMs = 16)

        val dest = shooter.destination!!
        // Golden Phase-1 orbit point (range 0.65×800; perp side 0.3) — far from the ship, unclamped.
        val orbitRange = shooter.maxTurretEffectiveRangeM() * 0.65f
        assertEquals(1000f - orbitRange, dest.x.raw, 1f, "unclamped orbit x (target − range)")
        assertTrue(dist(dest, point(0f, 0f)) > 300f, "with no slot the deviation is unbounded (pre-U9)")
    }

    // ---- Re-formation: a committed ship with no live target returns to its slot ----

    @Test
    fun committedShip_withNoLiveTarget_reformsToItsFormationSlot() {
        val shooter = armedShip(position = point(0f, 0f)) // targetProvider defaults to empty ⇒ no target
        val slot = point(6000f, 0f)
        shooter.moveTo(slot) // the tick pushed the formation slot as the base intent this frame

        val ai = BasicAI().apply {
            setCommand(SquadronCommand.Committed(EngagementPosture.Default, formationSlot = slot, deviationEnvelope = 200f))
        }
        ai.update(shooter, deltaMs = 16)

        // Local engagement pressure has cleared (no valid target): BasicAI must NOT override with a
        // stale orbit — the ship re-forms to its formation slot (R9).
        assertEquals(slot.x.raw, shooter.destination!!.x.raw, tol, "re-forms to the formation slot (x)")
        assertEquals(slot.y.raw, shooter.destination!!.y.raw, tol, "re-forms to the formation slot (y)")
    }
}
