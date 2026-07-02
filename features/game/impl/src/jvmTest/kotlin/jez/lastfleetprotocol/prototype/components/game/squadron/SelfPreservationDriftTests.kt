package jez.lastfleetprotocol.prototype.components.game.squadron

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.actors.ShipSpec
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAI
import jez.lastfleetprotocol.prototype.components.game.ai.BasicAITestShips
import jez.lastfleetprotocol.prototype.components.game.managers.SquadronBinding
import jez.lastfleetprotocol.prototype.components.game.managers.applySquadronTick
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig
import jez.lastfleetprotocol.prototype.components.gamecore.data.TurretConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit 5 — self-preservation drift (R11): a **damaged** member's station offset biases toward the
 * **disengaged side** (rear, −x local) of the formation axis; an **undamaged** member's offset is
 * unchanged. Pure geometry is exercised through [SquadronController]; the end-to-end bias (damage
 * → biased `moveTo`) through [applySquadronTick] on real [Ship]s.
 */
class SelfPreservationDriftTests {

    private fun point(x: Float, y: Float) = SceneOffset(x.sceneUnit, y.sceneUnit)

    // ---- Pure SquadronController geometry ------------------------------------

    @Test
    fun damagedOffset_biasedToRear_undamagedUnchanged() {
        // A ring member at +x: damaged drift pushes it back along −x by SELF_PRESERVATION_DRIFT_M.
        val base = SquadronController.stationOffset(index = 1, activeCount = 3)
        val biased = SquadronController.selfPreservationOffset(base)
        assertEquals(base.x.raw - SquadronController.SELF_PRESERVATION_DRIFT_M, biased.x.raw, 0.001f)
        assertEquals(base.y.raw, biased.y.raw, 0.001f, "drift is purely along the formation axis (no lateral bias)")
    }

    @Test
    fun repositionDestination_damagedFlag_shiftsTowardDisengagedSide() {
        // With no heading (un-rotated frame), the disengaged side is −x in world space too.
        val anchor = point(0f, 0f)
        val undamaged = SquadronController.repositionDestination(1, 3, anchor, heading = null, damaged = false)
        val damaged = SquadronController.repositionDestination(1, 3, anchor, heading = null, damaged = true)
        assertTrue(
            damaged.x.raw < undamaged.x.raw,
            "damaged member's destination is biased toward the rear (−x) vs undamaged",
        )
        assertEquals(undamaged.y.raw, damaged.y.raw, 0.001f)
    }

    @Test
    fun repositionDestination_undamaged_isExactlyTheBaseStation() {
        val anchor = point(500f, 200f)
        val expected = SquadronController.stationDestination(
            anchor, heading = null, SquadronController.stationOffset(2, 4),
        )
        val actual = SquadronController.repositionDestination(2, 4, anchor, heading = null, damaged = false)
        assertEquals(expected.x.raw, actual.x.raw, 0.001f)
        assertEquals(expected.y.raw, actual.y.raw, 0.001f)
    }

    // ---- End-to-end through applySquadronTick --------------------------------

    @Test
    fun damagedMemberRepositions_towardSafety_undamagedSquadmateDoesNot() {
        // Two ring members of a 3-ship cluster; damage member index 1 → its moveTo destination is
        // biased rearward, the undamaged member's is the plain station.
        val ships = listOf(aiShip(point(0f, 0f)), aiShip(point(100f, 0f)), aiShip(point(50f, 100f)))
        val members = ships.mapIndexed { i, s -> s.asSquadronMember("m$i") }
        val squadron = Squadron("sq", "frigate", members)
        val target = point(3000f, 0f)
        squadron.issue(StandingOrder.Assault)
        val geometry = jez.lastfleetprotocol.prototype.components.game.managers.FleetGeometry(
            ownCenter = point(0f, 0f),
            enemyCenter = target,
        )

        // Damage ship index 1 below the damaged threshold (drop a chunk of every system).
        damageBelowThreshold(ships[1])
        assertTrue(ships[1].shipSystems.isDamaged(), "precondition: ship 1 reads as damaged")
        assertTrue(!ships[2].shipSystems.isDamaged(), "precondition: ship 2 is undamaged")

        applySquadronTick(SquadronBinding(squadron, ships), geometry = geometry)

        // The cluster forms up on the DESTINATION point (not the live centroid) — see the movement fix.
        val heading = squadron.headingToward(target)
        // Active index == roster index here (all alive). Member 1 is damaged, member 2 is not.
        val expectedDamaged = SquadronController.repositionDestination(1, 3, target, heading, damaged = true)
        val expectedClean = SquadronController.repositionDestination(2, 3, target, heading, damaged = false)
        assertEquals(expectedDamaged.x.raw, ships[1].destination!!.x.raw, 0.001f, "damaged ship drifts toward safety")
        assertEquals(expectedClean.x.raw, ships[2].destination!!.x.raw, 0.001f, "undamaged squadmate holds its station")

        // And the damaged destination differs from what it WOULD be undamaged (proves the bias fired).
        val ifClean = SquadronController.repositionDestination(1, 3, target, heading, damaged = false)
        assertTrue(ships[1].destination!!.x.raw != ifClean.x.raw, "damaged destination is shifted vs the clean station")
    }

    // ---- helpers -------------------------------------------------------------

    private fun aiShip(position: SceneOffset): Ship {
        val spec = ShipSpec(
            totalMass = 100f,
            movementConfig = MovementConfig(forwardThrust = 0f, lateralThrust = 0f, reverseThrust = 0f, angularThrust = 0f),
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

    /** Drop aggregate health below the damaged threshold while keeping every system FUNCTIONAL. */
    private fun damageBelowThreshold(ship: Ship) {
        // U9: a *disabled* bridge / two disabled hard-criticals would trip Withdrawing. This test wants
        // a damaged-but-Active ship (the self-preservation reposition heuristic keys off aggregate
        // health, not lifecycle), so every system is chipped hard but stays above its ⅔-loss disable
        // threshold. Totals: (40 + 30 + 25 + 60) / 360 ≈ 0.43 ≤ DAMAGED_HEALTH_FRACTION, all functional.
        // armourPiercing <= system density ⇒ full damage absorbed (densities here are 3..10).
        ship.shipSystems.applyDamage(InternalSystemType.REACTOR, damage = 60f, armourPiercing = 1f) // 100 → 40
        ship.shipSystems.applyDamage(InternalSystemType.MAIN_ENGINE, damage = 50f, armourPiercing = 1f) // 80 → 30
        ship.shipSystems.applyDamage(InternalSystemType.BRIDGE, damage = 35f, armourPiercing = 1f) // 60 → 25
        ship.shipSystems.applyDamage(InternalSystemType.KEEL, damage = 60f, armourPiercing = 1f) // 120 → 60
        ship.updateLifecycle(16) // resolve lifecycle; every system functional ⇒ stays Active.
    }
}
