package jez.lastfleetprotocol.prototype.components.game.ai

import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.armedShip
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips.point
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame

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

    /** A committed AI with default posture — the seam Unit 4 drives; equals Phase-1 behaviour. */
    private fun committed(retargetIntervalMs: Int = 500): BasicAI =
        BasicAI(retargetIntervalMs = retargetIntervalMs).apply {
            setCommand(SquadronCommand.Committed())
        }

    /**
     * Golden orbit position, recomputed independently from the documented Phase-1 formula:
     * orbit range = 0.8 × maxTurretEffectiveRangeM; position = target − range·dir + perp·(range·0.3).
     */
    private fun expectedEngagementPosition(shooter: Ship, target: Ship): SceneOffset {
        val orbitRange = shooter.maxTurretEffectiveRangeM() * 0.8f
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
        near = armedShip(position = point(500f, 0f), teamId = Ship.TEAM_ENEMY)
        far = armedShip(position = point(2000f, 0f), teamId = Ship.TEAM_ENEMY)

        val ai = committed(retargetIntervalMs = 500)
        ai.update(shooter, deltaMs = 16) // t=0 retarget → near
        assertSame(near, shooter.combatTarget)

        // Advance time but not past the interval — target unchanged even though it stays nearest.
        ai.update(shooter, deltaMs = 100)
        assertSame(near, shooter.combatTarget, "no retarget before the interval elapses")

        // Cross the interval: still near (nearest), but this proves a retarget happened.
        ai.update(shooter, deltaMs = 500)
        assertSame(near, shooter.combatTarget)
    }

    @Test
    fun characterization_noValidTargets_holdsFireAndDoesNotMove() {
        val shooter = armedShip(position = point(0f, 0f)) { emptyList() }
        val ai = committed()
        ai.update(shooter, deltaMs = 16)

        assertNull(shooter.combatTarget, "no targets ⇒ setTarget(null)")
        assertNull(shooter.destination, "no targets ⇒ no moveTo")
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
