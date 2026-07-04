package jez.lastfleetprotocol.prototype.components.game.actors

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.systems.ShipSystems
import jez.lastfleetprotocol.prototype.components.gamecore.data.ArmourStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.CombatStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.HullDefinition
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemSpec
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import jez.lastfleetprotocol.prototype.components.gamecore.data.MovementConfig
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Phase 3 / U7: the precise inner-hull gate and canonical-frame mapping on [Ship] — a contact that
 * clears the broad-phase rectangle but lands outside the faithful hull is no hit, and a real hit
 * resolves the struck facing segment + its outward normal.
 */
class ShipFaithfulHullTest {

    // A faithful hull: long, narrow diamond pointing +X (forward). Wider on X than Y.
    private val canonicalDiamond = listOf(
        SceneOffset(20f.sceneUnit, 0f.sceneUnit),
        SceneOffset(0f.sceneUnit, 5f.sceneUnit),
        SceneOffset((-20f).sceneUnit, 0f.sceneUnit),
        SceneOffset(0f.sceneUnit, (-5f).sceneUnit),
    )

    private fun shipAt(position: SceneOffset) = Ship(
        spec = ShipSpec(
            totalMass = 100f,
            movementConfig = MovementConfig(0f, 0f, 0f, 0f),
            combatStats = CombatStats(evasionModifier = 1f),
            hulls = listOf(
                HullDefinition(
                    vertices = canonicalDiamond,
                    armour = ArmourStats(hardness = 5f, density = 8f),
                    mass = 50f,
                    canonicalVertices = canonicalDiamond,
                ),
            ),
        ),
        initialPosition = position,
        teamId = Ship.TEAM_ENEMY,
        shipSystems = ShipSystems(
            listOf(InternalSystemSpec(InternalSystemType.KEEL, maxHp = 100f, density = 8f, mass = 40f)),
        ),
    )

    @Test
    fun pointInsideFaithfulHull_isAHit() {
        val ship = shipAt(SceneOffset.Zero)
        assertTrue(ship.isWorldPointInFaithfulHull(SceneOffset(0f.sceneUnit, 0f.sceneUnit)))
        assertTrue(ship.isWorldPointInFaithfulHull(SceneOffset(15f.sceneUnit, 0f.sceneUnit)), "near the nose, inside")
    }

    @Test
    fun pointInRectangleSlopButOutsideFaithfulHull_fliesThrough() {
        // (0, 12) is well within a class rectangle's lateral span but far outside the narrow diamond
        // (which is only ±5 wide at the centre) — the precise gate rejects it.
        val ship = shipAt(SceneOffset.Zero)
        assertFalse(ship.isWorldPointInFaithfulHull(SceneOffset(0f.sceneUnit, 12f.sceneUnit)))
    }

    @Test
    fun worldToCanonicalLocal_translatesByShipCentre_atZeroRotation() {
        val ship = shipAt(SceneOffset(10f.sceneUnit, (-4f).sceneUnit))
        val local = ship.worldToCanonicalLocal(SceneOffset(15f.sceneUnit, (-4f).sceneUnit))
        assertTrue(kotlin.math.abs(local.x.raw - 5f) < 1e-3f)
        assertTrue(kotlin.math.abs(local.y.raw - 0f) < 1e-3f)
    }

    @Test
    fun struckSegment_atNose_hasForwardNormal() {
        val ship = shipAt(SceneOffset.Zero)
        val seg = ship.struckSegmentFor(SceneOffset(18f.sceneUnit, 1f.sceneUnit))
        // The long, thin diamond's nose edges face forward-and-outward, so the resolved segment has
        // a positive (forward) normal X — a nose hit never resolves a rear-facing segment.
        assertTrue(seg != null && seg.normalX > 0f, "a nose hit resolves a forward-facing segment")
    }
}
