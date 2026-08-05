package jez.lastfleetprotocol.prototype.components.game.squadron

import com.pandulapeter.kubriko.helpers.extensions.rad
import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.actors.ShipSpec
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAI
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips
import jez.lastfleetprotocol.prototype.components.game.ai.SquadronCommand
import jez.lastfleetprotocol.prototype.components.game.managers.FleetCommand
import jez.lastfleetprotocol.prototype.components.game.managers.FleetGeometry
import jez.lastfleetprotocol.prototype.components.game.managers.FlankUnit
import jez.lastfleetprotocol.prototype.components.game.managers.SquadronBinding
import jez.lastfleetprotocol.prototype.components.game.managers.applySquadronTick
import jez.lastfleetprotocol.prototype.components.game.managers.movementTargetFor
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.TurretConfig
import kotlin.math.PI
import kotlin.math.hypot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit 4: cluster-and-move station keeping + order→destination/command translation.
 *
 * Geometry is exercised through [SquadronController] (pure, no Kubriko); the end-to-end
 * seam (command pushed to each member's [BasicAI]; `moveTo` pushed only while Repositioning;
 * NOT pushed while Committed) is exercised through [applySquadronTick] on real [Ship]s with a
 * [BasicAI] — `applySquadronTick` touches none of `Ship`'s `lateinit` managers, so it runs
 * without a Kubriko harness (same approach as the Unit 3 control-inversion tests).
 */
class ClusterAndMoveTests {

    private fun point(x: Float, y: Float) = SceneOffset(x.sceneUnit, y.sceneUnit)

    /** An armed ship carrying a [BasicAI], placed at [position]; observable via `destination`/`combatTarget`. */
    private fun aiShip(position: SceneOffset = SceneOffset.Zero): Ship {
        val spec = ShipSpec(
            totalMass = 100f,
            movementConfig = MovementConfig(
                forwardThrust = 0f, lateralThrust = 0f, reverseThrust = 0f, angularThrust = 0f,
            ),
            combatStats = CombatStats(evasionModifier = 1f),
            hulls = emptyList(),
        )
        return Ship(
            spec = spec,
            initialPosition = position,
            teamId = Ship.TEAM_PLAYER,
            targetProvider = { emptyList() },
            aiModules = listOf(BasicAI()),
            shipSystems = BasicAITestShips.makeSystems(),
            turretsConfig = listOf(
                TurretConfig(offsetX = 0f, offsetY = 0f, pivotX = 0f, pivotY = 0f, gunData = BasicAITestShips.standardGun),
            ),
        )
    }

    private fun ai(ship: Ship): BasicAI = ship.aiModules.filterIsInstance<BasicAI>().single()

    // ---- Pure cluster geometry (SquadronController) --------------------------

    @Test
    fun singleMemberClusterIsDegenerate_offsetIsZero() {
        // R8 degenerate: a 1-ship squadron's only member targets the anchor directly.
        val offset = SquadronController.stationOffset(index = 0, activeCount = 1)
        assertEquals(0f, offset.x.raw, 0.001f)
        assertEquals(0f, offset.y.raw, 0.001f)
        val anchor = point(500f, 500f)
        val dest = SquadronController.repositionDestination(0, 1, anchor, heading = null)
        assertEquals(anchor.x.raw, dest.x.raw, 0.001f)
        assertEquals(anchor.y.raw, dest.y.raw, 0.001f)
    }

    @Test
    fun multiMemberOffsets_areDistinctAndRingShaped() {
        // 3 members: slot 0 centre, slots 1-2 on the ring at CLUSTER_SPACING_M.
        val o0 = SquadronController.stationOffset(0, 3)
        val o1 = SquadronController.stationOffset(1, 3)
        val o2 = SquadronController.stationOffset(2, 3)
        assertEquals(0f, hypot(o0.x.raw, o0.y.raw), 0.001f)
        assertEquals(SquadronController.CLUSTER_SPACING_M, hypot(o1.x.raw, o1.y.raw), 0.5f)
        assertEquals(SquadronController.CLUSTER_SPACING_M, hypot(o2.x.raw, o2.y.raw), 0.5f)
        assertNotEquals(o1, o2)
    }

    @Test
    fun headingRotatesTheOffsetFrame() {
        // A pure +x local offset rotated by 90° (PI/2) becomes +y in world space.
        val offset = point(SquadronController.CLUSTER_SPACING_M, 0f)
        val anchor = point(0f, 0f)
        val dest = SquadronController.stationDestination(anchor, (PI / 2).toFloat().rad, offset)
        assertEquals(0f, dest.x.raw, 0.5f)
        assertEquals(SquadronController.CLUSTER_SPACING_M, dest.y.raw, 0.5f)
    }

    @Test
    fun offStation_detectedBeyondDriftTolerance() {
        val station = point(0f, 0f)
        val within = point(SquadronController.DRIFT_TOLERANCE_M - 10f, 0f)
        val beyond = point(SquadronController.DRIFT_TOLERANCE_M + 10f, 0f)
        assertTrue(!SquadronController.isOffStation(within, station))
        assertTrue(SquadronController.isOffStation(beyond, station))
    }

    // ---- End-to-end tick seam (applySquadronTick on real ships) --------------

    /**
     * Geometry whose enemy-fleet centre is [target], so an Unengaged Assault squadron's computed
     * movement target is exactly [target]. Own centre is irrelevant for Assault's target.
     */
    private fun assaultGeometry(target: SceneOffset) =
        jez.lastfleetprotocol.prototype.components.game.managers.FleetGeometry(
            ownCenter = point(0f, 0f),
            enemyCenter = target,
        )

    @Test
    fun threeShipAssault_movesAsCluster_eachDestinationFormsUpOnTarget() {
        val ships = listOf(aiShip(point(0f, 0f)), aiShip(point(100f, 0f)), aiShip(point(50f, 100f)))
        val members = ships.mapIndexed { i, s -> s.asSquadronMember("m$i") }
        val squadron = Squadron("sq", "frigate", members)
        val target = point(2000f, 0f)
        squadron.issue(StandingOrder.Assault)

        // Empty opposing bindings ⇒ no contact ⇒ stays Unengaged ⇒ moves to enemyCenter (= target).
        applySquadronTick(SquadronBinding(squadron, ships), geometry = assaultGeometry(target))

        val heading = squadron.headingToward(target)
        // Each Active member is steered to TARGET + its rotated offset (the cluster forms up on the
        // destination point, not the live centroid). Active index == roster index here.
        ships.forEachIndexed { i, ship ->
            val expected = SquadronController.repositionDestination(i, 3, target, heading)
            val dest = ship.destination!!
            assertEquals(expected.x.raw, dest.x.raw, 0.001f, "ship $i dest.x")
            assertEquals(expected.y.raw, dest.y.raw, 0.001f, "ship $i dest.y")
            // Regression (movement bug): the destination must be in the TARGET region, not the
            // squadron's current centroid near the origin — otherwise ships hold station.
            assertTrue(
                hypot(dest.x.raw - target.x.raw, dest.y.raw - target.y.raw) <= SquadronController.CLUSTER_SPACING_M + 1f,
                "ship $i should be sent toward the target, not held at its start (dest=$dest)",
            )
            // And each got the Repositioning command (fire-control only; no self-orbit).
            assertEquals(SquadronCommand.Repositioning, ai(ship).command)
        }
    }

    // ---- U2: flank geometry from gun-range overlap ---------------------------

    @Test
    fun flankDistance_isShipCountWeightedReachTowardTheFlank_plusPadding() {
        // Enemy centre (0,0); flank direction +y. Two units:
        //  - 3 light ships, range 1750, sitting +1000 on the flank side → reach 1750 + 1000 = 2750
        //  - 1 heavy ship, range 4667, at the centre → reach 4667 + 0 = 4667
        // ship-count-weighted mean = (3*2750 + 1*4667)/4 = 3229.25, + padding.
        val g = FleetGeometry(
            ownCenter = point(0f, -5000f),
            enemyCenter = point(0f, 0f),
            enemyUnits = listOf(
                FlankUnit(point(0f, 1000f), rangeM = 1750f, weight = 3f),
                FlankUnit(point(0f, 0f), rangeM = 4667f, weight = 1f),
            ),
        )
        val expected = (3f * 2750f + 1f * 4667f) / 4f + FleetCommand.FLANK_PADDING_M
        assertEquals(expected, g.flankDistance(0f to 1f), 1f)

        val noUnits = FleetGeometry(point(0f, 0f), point(0f, 5000f), enemyUnits = emptyList())
        assertEquals(FleetCommand.FLANK_FALLBACK_M, noUnits.flankDistance(0f to 1f), 0.001f)
    }

    @Test
    fun attackFlank_swingsToFlankPoint_thenAdvancesOnceFlankReached() {
        // Enemy centre at (5000,0); axis = +x ⇒ the flank offset is purely lateral (±y).
        val g = FleetGeometry(
            point(0f, 0f),
            point(5000f, 0f),
            enemyUnits = listOf(FlankUnit(point(5000f, 0f), rangeM = 2000f, weight = 1f)),
        )
        val nearestEnemy = point(4800f, 0f)
        val anchor = point(0f, 500f)

        // Not yet reached the flank ⇒ steer to the flank point: x stays at centre, |y| = stand-off.
        val flankTarget = movementTargetFor(StandingOrder.AttackFlank, anchor, g, nearestEnemy, flankReached = false)!!
        assertEquals(5000f, flankTarget.x.raw, 1f, "flank point is purely lateral (centre x)")
        assertEquals(g.flankDistance(0f to 1f), kotlin.math.abs(flankTarget.y.raw), 1f, "lateral offset = weighted flank stand-off")

        // Once the flank is reached (latched) ⇒ advance to the nearest enemy — not before, so the flank
        // is a genuine wide sweep rather than a beeline that triggers near the spawn stand-off radius.
        val advance = movementTargetFor(StandingOrder.AttackFlank, anchor, g, nearestEnemy, flankReached = true)!!
        assertEquals(nearestEnemy.x.raw, advance.x.raw, 0.001f)
        assertEquals(nearestEnemy.y.raw, advance.y.raw, 0.001f)
    }

    @Test
    fun flankSide_choosesOppositeFlanks_forCwVsCcw() {
        // Enemy centre (5000,0); axis +x ⇒ flank offset is lateral (±y). CW and CCW pick opposite sides.
        val g = FleetGeometry(
            point(0f, 0f),
            point(5000f, 0f),
            enemyUnits = listOf(FlankUnit(point(5000f, 0f), rangeM = 2000f, weight = 1f)),
        )
        val anchor = point(0f, 0f)
        val cw = movementTargetFor(
            StandingOrder.AttackFlank, anchor, g, nearestEnemyAnchor = null,
            flankReached = false, flankSide = OrbitDirection.Clockwise,
        )!!
        val ccw = movementTargetFor(
            StandingOrder.AttackFlank, anchor, g, nearestEnemyAnchor = null,
            flankReached = false, flankSide = OrbitDirection.CounterClockwise,
        )!!
        assertEquals(5000f, cw.x.raw, 1f)
        assertEquals(5000f, ccw.x.raw, 1f)
        assertTrue(cw.y.raw * ccw.y.raw < 0f, "CW and CCW flank to opposite sides of the axis")
    }

    /** A ship with REAL thrust so it can actually translate when driven over frames. */
    private fun thrustShip(
        position: SceneOffset = SceneOffset.Zero,
        initialVelocity: SceneOffset = SceneOffset.Zero,
        targetProvider: () -> List<Ship> = { emptyList() },
    ): Ship {
        val spec = ShipSpec(
            totalMass = 100f,
            movementConfig = MovementConfig(
                forwardThrust = 1_200f, lateralThrust = 0f, reverseThrust = 600f, angularThrust = 300f,
            ),
            combatStats = CombatStats(evasionModifier = 1f),
            hulls = emptyList(),
        )
        return Ship(
            spec = spec,
            initialPosition = position,
            teamId = Ship.TEAM_PLAYER,
            targetProvider = targetProvider,
            initialVelocity = initialVelocity,
            aiModules = listOf(BasicAI()),
            shipSystems = BasicAITestShips.makeSystems(),
            turretsConfig = listOf(
                TurretConfig(offsetX = 0f, offsetY = 0f, pivotX = 0f, pivotY = 0f, gunData = BasicAITestShips.standardGun),
            ),
        )
    }

    @Test
    fun assaultMultiShipWithCruiseAndTarget_translatesTowardPerpendicularPoint() {
        // Live-like conditions: 3 ships cruising +x, ordered to ASSAULT a far +y enemy centre.
        // Asserts the cluster anchor actually progresses toward the point. Empty opposing bindings
        // keep it Unengaged so it forms up on the computed target rather than orbiting.
        val ships = listOf(
            thrustShip(point(0f, 0f), initialVelocity = point(40f, 0f)),
            thrustShip(point(150f, 0f), initialVelocity = point(40f, 0f)),
            thrustShip(point(75f, 130f), initialVelocity = point(40f, 0f)),
        )
        val members = ships.mapIndexed { i, s -> s.asSquadronMember("m$i") }
        val squadron = Squadron("sq", "frigate", members)
        val target = point(75f, 6000f) // far in +y
        squadron.issue(StandingOrder.Assault)
        val binding = SquadronBinding(squadron, ships)
        val geometry = assaultGeometry(target)

        val startAnchorY = squadron.anchor()!!.y.raw
        repeat(600) {
            applySquadronTick(binding, geometry = geometry)
            ships.forEach { it.update(16) }
        }
        val movedY = (squadron.anchor()?.y?.raw ?: startAnchorY) - startAnchorY
        assertTrue(movedY > 300f, "cluster should progress toward the +y point, moved only $movedY")
    }

    @Test
    fun assaultSquadron_actuallyTranslatesTowardTarget_overFrames() {
        // End-to-end MOVEMENT: drive the real per-frame pipeline (squadron tick pushes the
        // destination, THEN the ship integrates navigation/thrust) and assert the ship makes
        // real progress toward the computed assault point.
        val ship = thrustShip(point(0f, 0f))
        val squadron = Squadron("sq", "frigate", listOf(ship.asSquadronMember("m0")))
        val target = point(5000f, 0f)
        squadron.issue(StandingOrder.Assault)
        val binding = SquadronBinding(squadron, listOf(ship))
        val geometry = assaultGeometry(target)

        val startX = ship.body.position.x.raw
        repeat(600) {
            applySquadronTick(binding, geometry = geometry)
            ship.update(16)
        }

        val movedX = ship.body.position.x.raw - startX
        assertTrue(movedX > 300f, "ship should travel toward target (accel ~thrust/mass), moved only $movedX")
    }

    @Test
    fun readySquadron_getsHoldAndFire_andNoMoveTo() {
        // Ready halts in place: no movement target → HoldAndFire, no cluster moveTo.
        val ship = aiShip(point(1000f, 1000f))
        val squadron = Squadron("sq", "frigate", listOf(ship.asSquadronMember("m0")))
        // Default order is Ready.

        applySquadronTick(SquadronBinding(squadron, listOf(ship)))

        assertEquals(SquadronCommand.HoldAndFire, ai(ship).command)
        assertNull(ship.destination)
    }

    @Test
    fun memberDestroyedMidMove_offsetsRecomputed_clusterReTightens() {
        val ships = listOf(aiShip(point(0f, 0f)), aiShip(point(100f, 0f)), aiShip(point(50f, 100f)))
        val members = ships.mapIndexed { i, s -> s.asSquadronMember("m$i") }
        val squadron = Squadron("sq", "frigate", members)
        squadron.issue(StandingOrder.Assault)
        val target = point(3000f, 0f)

        // Kill the middle member: destroy its reactor → Destroyed on the next lifecycle tick,
        // dropping it out of the Active roster.
        ships[1].shipSystems.applyDamage(InternalSystemType.REACTOR, damage = 10_000f, armourPiercing = 100f)
        ships[1].updateLifecycle(16)

        applySquadronTick(SquadronBinding(squadron, ships), geometry = assaultGeometry(target))

        // Now only 2 Active members → they re-pack as a 2-slot cluster (centre + one ring slot),
        // forming up on the target point.
        val heading = squadron.headingToward(target)
        // Surviving members are ships[0] (activeIndex 0) and ships[2] (activeIndex 1).
        val expected0 = SquadronController.repositionDestination(0, 2, target, heading)
        val expected1 = SquadronController.repositionDestination(1, 2, target, heading)
        assertEquals(expected0.x.raw, ships[0].destination!!.x.raw, 0.001f)
        assertEquals(expected1.x.raw, ships[2].destination!!.x.raw, 0.001f)
        // The dead ship was never pushed a destination this frame.
        assertNull(ships[1].destination)
    }

    @Test
    fun engagedSquadron_getsCommittedCommand_andMovementIntentPersists() {
        // U9 (R9): an engaged squadron STILL executes its division movement intent — the tick keeps
        // computing the movement target and pushes each member its formation slot (the base the
        // committed combat manoeuvre then deviates from, bounded by the envelope). This replaces the
        // pre-U9 behaviour where the engaged branch dropped the target (no cluster moveTo). We supply
        // an enemy binding it is locked onto and a fleet geometry with a movement goal.
        val ship = aiShip(point(0f, 0f))
        val squadron = Squadron("sq", "frigate", listOf(ship.asSquadronMember("m0")))
        squadron.issue(StandingOrder.Assault)
        squadron.engage("enemy-sq", OrbitDirection.CounterClockwise)
        val enemy = aiShip(point(50f, 0f))
        val enemySquadron = Squadron("enemy-sq", "frigate", listOf(enemy.asSquadronMember("e0")))
        val enemyBinding = SquadronBinding(enemySquadron, listOf(enemy))
        val goal = point(4000f, 0f)

        applySquadronTick(
            SquadronBinding(squadron, listOf(ship)),
            opposingBindings = listOf(enemyBinding),
            geometry = assaultGeometry(goal),
        )

        val cmd = ai(ship).command
        assertTrue(cmd is SquadronCommand.Committed, "expected Committed, was $cmd")
        assertTrue(cmd.formationSlot != null, "engaged member carries its formation slot (intent persists)")
        assertEquals(goal.x.raw, ship.destination!!.x.raw, 1f, "engaged tick pushes the formation slot toward the goal")
    }

    @Test
    fun engagedSquadron_withNoMovementGoal_freeOrbits_noClusterMoveTo() {
        // Degenerate: engaged with no movement target (default geometry ⇒ null enemy centre). There is
        // nothing to anchor the formation to, so the tick pushes no slot and the ship free-orbits
        // exactly as pre-U9 (byte-identical fallback — one code path, null slot ⇒ unclamped orbit).
        val ship = aiShip(point(0f, 0f))
        val squadron = Squadron("sq", "frigate", listOf(ship.asSquadronMember("m0")))
        squadron.issue(StandingOrder.Assault)
        squadron.engage("enemy-sq", OrbitDirection.CounterClockwise)
        val enemy = aiShip(point(50f, 0f))
        val enemySquadron = Squadron("enemy-sq", "frigate", listOf(enemy.asSquadronMember("e0")))
        val enemyBinding = SquadronBinding(enemySquadron, listOf(enemy))

        applySquadronTick(SquadronBinding(squadron, listOf(ship)), opposingBindings = listOf(enemyBinding))

        val cmd = ai(ship).command
        assertTrue(cmd is SquadronCommand.Committed, "expected Committed, was $cmd")
        assertNull(ship.destination, "no movement goal ⇒ no cluster moveTo (pre-U9 free orbit)")
    }

    @Test
    fun heldSquadron_getsHoldAndFire_andNoMoveTo() {
        val ship = aiShip(point(0f, 0f))
        val squadron = Squadron("sq", "frigate", listOf(ship.asSquadronMember("m0")))
        squadron.issue(StandingOrder.Hold)

        applySquadronTick(SquadronBinding(squadron, listOf(ship)))

        assertEquals(SquadronCommand.HoldAndFire, ai(ship).command)
        assertNull(ship.destination)
    }

    @Test
    fun tickIsDeterministic_identicalResultsAcrossRuns() {
        fun run(): SceneOffset {
            val ships = listOf(aiShip(point(0f, 0f)), aiShip(point(80f, 40f)), aiShip(point(-30f, 60f)))
            val members = ships.mapIndexed { i, s -> s.asSquadronMember("m$i") }
            val squadron = Squadron("sq", "frigate", members)
            squadron.issue(StandingOrder.Assault)
            applySquadronTick(SquadronBinding(squadron, ships), geometry = assaultGeometry(point(5000f, 2000f)))
            return ships[2].destination!!
        }
        val a = run()
        val b = run()
        assertEquals(a.x.raw, b.x.raw, 0.0f)
        assertEquals(a.y.raw, b.y.raw, 0.0f)
    }
}
