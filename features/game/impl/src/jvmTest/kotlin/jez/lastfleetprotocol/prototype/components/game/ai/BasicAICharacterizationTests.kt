package jez.lastfleetprotocol.prototype.components.game.ai

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.armedShip
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.makeSystems
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.point
import jez.lastfleetprotocol.prototype.components.game.squadron.EngagementPosture
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * **Characterization tests — the golden Phase-1 orbit-and-engage behaviour.**
 *
 * Written and run GREEN *against the unchanged [BasicAI]* before the Unit 3 control inversion.
 * They pin the exact behaviour Phase 1 validated:
 *  - target-selection cadence (retarget every `retargetIntervalMs`),
 *  - the orbit/engagement position (`ORBIT_RANGE_FRACTION × maxTurretEffectiveRangeM` offset +
 *    perpendicular side-step), and
 *  - fire-in-range (`setTarget` to the chosen target / null when none).
 *
 * After the inversion these MUST stay green for the *committed* path (default posture) — that is
 * the proof the Phase-1 feel is preserved bit-for-bit. A committed `BasicAI` with default posture
 * reproduces this exact behaviour; the inversion changes only *who decides* to move-to-engage.
 *
 * Pre-refactor these ran with the bare `BasicAI` (no command concept). Post-inversion each AI is
 * first put into [SquadronCommand.Committed] (default posture) via [committed] — the seam Unit 4
 * will drive — so the assertions pin the *committed* behaviour against the golden values.
 *
 * The expected orbit position is computed here by replaying the documented orbit formula, so the
 * assertion is a concrete golden value, not a tautology against the production method.
 */
class BasicAICharacterizationTests {

    /** Float tolerance for orbit geometry (scene units carry float rounding). */
    private val tol = 0.5f

    /**
     * A committed AI with an **explicit** default posture (Orbit + Effective) — the seam Unit 4
     * drives. This pins the explicit-posture orbit geometry; the authored-default *fallback* path
     * (`Committed()` with no posture) is covered separately in [BasicAIPostureFallbackTests].
     */
    private fun committed(retargetIntervalMs: Int = 500): BasicAI =
        BasicAI(retargetIntervalMs = retargetIntervalMs).apply {
            setCommand(SquadronCommand.Committed(EngagementPosture.Default))
        }

    /**
     * Golden orbit position, recomputed independently from the documented orbit formula:
     * orbit range = 0.65 × maxTurretEffectiveRangeM (Spinal-Weapons U5 retune, was 0.8);
     * position = target − range·dir + perp·(range·0.3). The 0.3 side fraction is unchanged.
     */
    private fun expectedEngagementPosition(shooter: Ship, target: Ship): SceneOffset {
        val orbitRange = shooter.maxTurretEffectiveRangeM() * 0.65f
        val sx = shooter.body.position.x.raw
        val sy = shooter.body.position.y.raw
        val tx = target.body.position.x.raw
        val ty = target.body.position.y.raw
        val dx = tx - sx
        val dy = ty - sy
        val dist = sqrt(dx * dx + dy * dy)
        val dirX = dx / dist
        val dirY = dy / dist
        // perpendicular = (-dir.y, dir.x)
        val perpX = -dirY
        val perpY = dirX
        val side = orbitRange * 0.3f
        val ex = tx - dirX * orbitRange + perpX * side
        val ey = ty - dirY * orbitRange + perpY * side
        return point(ex, ey)
    }

    private fun assertOffsetEquals(expected: SceneOffset, actual: SceneOffset?) {
        assertNotNull(actual, "expected a moveTo destination but ship.destination was null")
        assertEquals(expected.x.raw, actual.x.raw, tol, "destination.x")
        assertEquals(expected.y.raw, actual.y.raw, tol, "destination.y")
    }

    // --- Characterization: single-ship orbit-and-engage position + fire ---

    @Test
    fun characterization_orbitsAndEngagesNearestTarget_atGoldenPosition() {
        lateinit var enemy: Ship
        val shooter = armedShip(position = point(0f, 0f), teamId = Ship.TEAM_PLAYER) {
            listOf(enemy)
        }
        enemy = armedShip(position = point(1000f, 0f), teamId = Ship.TEAM_ENEMY)

        val ai = committed()
        // First update: retargetTimer starts at 0, so it retargets immediately.
        ai.update(shooter, deltaMs = 16)

        assertSame(enemy, shooter.combatTarget, "fires at the nearest valid target")
        assertOffsetEquals(expectedEngagementPosition(shooter, enemy), shooter.destination)
    }

    @Test
    fun characterization_retargetCadence_onlyReselectsAfterInterval() {
        // Two enemies; the nearer one is selected. After it is destroyed, the AI keeps the (now
        // invalid) target until the retarget interval elapses, then reselects the farther one.
        lateinit var near: Ship
        lateinit var far: Ship
        val shooter = armedShip(position = point(0f, 0f)) { listOf(near, far) }
        val nearSystems = makeSystems()
        near = armedShip(position = point(500f, 0f), teamId = Ship.TEAM_ENEMY, systems = nearSystems)
        far = armedShip(position = point(2000f, 0f), teamId = Ship.TEAM_ENEMY)

        val ai = committed(retargetIntervalMs = 500)
        ai.update(shooter, deltaMs = 16) // t=0 retarget → near
        assertSame(near, shooter.combatTarget)

        // Advance time but not past the interval — target unchanged even though it stays nearest.
        ai.update(shooter, deltaMs = 100)
        assertSame(near, shooter.combatTarget, "no retarget before the interval elapses")

        // Destroy the near target (reactor kill → Destroyed on the next lifecycle tick, so it is
        // no longer a valid target). Within the same retarget interval the (now invalid) target is
        // dropped immediately by fire-control (setTarget(null)) — but a *re-selection* of the
        // farther enemy waits for the interval to elapse (E3).
        nearSystems.applyDamage(InternalSystemType.REACTOR, damage = 10_000f, armourPiercing = 20f)
        near.updateLifecycle(16)
        assertEquals(false, near.isValidTarget(), "near target should be destroyed/invalid")
        ai.update(shooter, deltaMs = 100) // still inside the 500ms interval
        assertNull(shooter.combatTarget, "dead target is dropped immediately, but not yet reselected")

        // Cross the retarget interval: the AI reselects the farther (now nearest valid) enemy.
        ai.update(shooter, deltaMs = 500)
        assertSame(far, shooter.combatTarget, "after the interval, reselects the farther surviving enemy")
    }

    @Test
    fun characterization_noValidTargets_holdsFireAndDoesNotMove() {
        val shooter = armedShip(position = point(0f, 0f)) { emptyList() }
        val ai = committed()
        ai.update(shooter, deltaMs = 16)

        assertNull(shooter.combatTarget, "no targets ⇒ setTarget(null)")
        assertNull(shooter.destination, "no targets ⇒ no moveTo")
    }

    // --- R6 posture wiring (B1): Close vs Effective range, Chase vs Orbit geometry ---

    private fun committedWith(posture: jez.lastfleetprotocol.prototype.components.game.squadron.EngagementPosture): BasicAI =
        BasicAI(retargetIntervalMs = 500).apply { setCommand(SquadronCommand.Committed(posture)) }

    @Test
    fun posture_closeRange_orbitsNearerThanEffective() {
        // Two identical shooters against the same enemy; one Effective, one Close. Close must end
        // up nearer the target (smaller distance from target to its standoff point).
        lateinit var enemy: Ship
        val effShooter = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        val closeShooter = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(1000f, 0f), teamId = Ship.TEAM_ENEMY)

        committedWith(
            jez.lastfleetprotocol.prototype.components.game.squadron.EngagementPosture(
                jez.lastfleetprotocol.prototype.components.game.squadron.MovementBehaviour.Orbit,
                jez.lastfleetprotocol.prototype.components.game.squadron.EngagementRange.Effective,
            ),
        ).update(effShooter, deltaMs = 16)
        committedWith(
            jez.lastfleetprotocol.prototype.components.game.squadron.EngagementPosture(
                jez.lastfleetprotocol.prototype.components.game.squadron.MovementBehaviour.Orbit,
                jez.lastfleetprotocol.prototype.components.game.squadron.EngagementRange.Close,
            ),
        ).update(closeShooter, deltaMs = 16)

        fun distToEnemy(s: Ship): Float {
            val d = s.destination!!
            val dx = d.x.raw - enemy.body.position.x.raw
            val dy = d.y.raw - enemy.body.position.y.raw
            return sqrt(dx * dx + dy * dy)
        }
        assertTrue(
            distToEnemy(closeShooter) < distToEnemy(effShooter),
            "Close (${distToEnemy(closeShooter)}) must orbit nearer than Effective (${distToEnemy(effShooter)})",
        )
    }

    @Test
    fun posture_chase_hasLessPerpendicularOffsetThanOrbit() {
        // Same range (Effective), Orbit vs Chase. Chase drops the perpendicular side-step, so its
        // standoff point lies on the shooter→target axis (perpendicular component ≈ 0), while Orbit
        // is offset to the side. We measure the perpendicular component of (target → standoff).
        lateinit var enemy: Ship
        val orbitShooter = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        val chaseShooter = armedShip(position = point(0f, 0f)) { listOf(enemy) }
        enemy = armedShip(position = point(1000f, 0f), teamId = Ship.TEAM_ENEMY)

        committedWith(
            jez.lastfleetprotocol.prototype.components.game.squadron.EngagementPosture(
                jez.lastfleetprotocol.prototype.components.game.squadron.MovementBehaviour.Orbit,
                jez.lastfleetprotocol.prototype.components.game.squadron.EngagementRange.Effective,
            ),
        ).update(orbitShooter, deltaMs = 16)
        committedWith(
            jez.lastfleetprotocol.prototype.components.game.squadron.EngagementPosture(
                jez.lastfleetprotocol.prototype.components.game.squadron.MovementBehaviour.Chase,
                jez.lastfleetprotocol.prototype.components.game.squadron.EngagementRange.Effective,
            ),
        ).update(chaseShooter, deltaMs = 16)

        // Enemy is along +X, so the perpendicular component is the destination's Y magnitude.
        val orbitPerp = kotlin.math.abs(orbitShooter.destination!!.y.raw)
        val chasePerp = kotlin.math.abs(chaseShooter.destination!!.y.raw)
        assertTrue(orbitPerp > 0f, "Orbit should carry a perpendicular offset, got $orbitPerp")
        assertTrue(chasePerp < orbitPerp, "Chase ($chasePerp) must have less perpendicular offset than Orbit ($orbitPerp)")
    }

    // --- Characterization: squadron-emergent geometry (cohesion neutralised) ---

    @Test
    fun characterization_squadronEmergentGeometry_eachMemberOrbitsIndependently() {
        // Phase 1 had no squadron tick: emergent fleet geometry was simply each BasicAI ship
        // independently orbiting its nearest target. With cluster cohesion neutralised (no
        // squadron object at all — every ship independent, "drift ∞"), a committed squadron
        // reproduces exactly this. We drive THREE shooters against a shared enemy set and assert
        // every member lands on its own golden orbit position — the fleet-level golden.
        lateinit var enemies: List<Ship>
        val shooters = listOf(
            armedShip(position = point(0f, 0f)) { enemies },
            armedShip(position = point(0f, 400f)) { enemies },
            armedShip(position = point(0f, -400f)) { enemies },
        )
        enemies = listOf(
            armedShip(position = point(1500f, 0f), teamId = Ship.TEAM_ENEMY),
            armedShip(position = point(1500f, 600f), teamId = Ship.TEAM_ENEMY),
        )

        val ais = shooters.map { committed() }
        shooters.forEachIndexed { i, s -> ais[i].update(s, deltaMs = 16) }

        shooters.forEach { s ->
            val tgt = s.combatTarget as Ship
            assertOffsetEquals(expectedEngagementPosition(s, tgt), s.destination)
        }
        // Each shooter picked its own nearest enemy — emergent, not coordinated.
        assertNotNull(shooters[0].combatTarget)
    }
}
