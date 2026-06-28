package jez.lastfleetprotocol.prototype.components.game.combat

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.systems.ArmourSegments
import jez.lastfleetprotocol.prototype.components.game.systems.ShipSystems
import jez.lastfleetprotocol.prototype.components.gamecore.data.ArmourStats
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemSpec
import jez.lastfleetprotocol.prototype.components.gamecore.data.InternalSystemType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Phase 3 / U7 (KTD4/R3): the area-burst primitive — a circle in the canonical ship-local frame
 * damages every overlapped module and weakens every overlapped external armour segment.
 */
class AreaBurstTest {

    private fun square(cx: Float, cy: Float, h: Float) = listOf(
        SceneOffset((cx - h).sceneUnit, (cy - h).sceneUnit),
        SceneOffset((cx + h).sceneUnit, (cy - h).sceneUnit),
        SceneOffset((cx + h).sceneUnit, (cy + h).sceneUnit),
        SceneOffset((cx - h).sceneUnit, (cy + h).sceneUnit),
    )

    private fun systems() = ShipSystems(
        listOf(
            InternalSystemSpec(InternalSystemType.REACTOR, maxHp = 100f, density = 10f, mass = 5f, id = "near", bounds = square(0f, 0f, 5f)),
            InternalSystemSpec(InternalSystemType.MAIN_ENGINE, maxHp = 100f, density = 10f, mass = 5f, id = "far", bounds = square(50f, 0f, 5f)),
        ),
    )

    private val hull = ArmourSegments.fromHullPolygon(square(0f, 0f, 20f), ArmourStats(hardness = 5f, density = 8f))

    @Test
    fun burstDamagesOnlyOverlappedModules() {
        val sys = systems()
        val result = AreaBurst.apply(
            // armourPiercing ≤ module density (10) ⇒ full payload absorbed.
            AreaBurst.Spec(centerX = 0f, centerY = 0f, radius = 3f, payload = 40f, armourPiercing = 10f),
            sys, hull,
        )
        assertEquals(1, result.modulesDamaged, "only the module at the centre is overlapped")
        assertEquals(60f, sys.systemById("near")!!.currentHp, "near module took the payload")
        assertEquals(100f, sys.systemById("far")!!.currentHp, "far module untouched")
    }

    @Test
    fun pointBurst_radiusZero_hitsModuleContainingCentre() {
        val sys = systems()
        val result = AreaBurst.apply(
            AreaBurst.Spec(centerX = 0f, centerY = 0f, radius = 0f, payload = 40f, armourPiercing = 100f),
            sys, ArmourSegments(emptyList()),
        )
        assertEquals(1, result.modulesDamaged)
        assertTrue(sys.systemById("near")!!.currentHp < 100f)
    }

    @Test
    fun burstOverNothing_isANoOp() {
        val sys = systems()
        val result = AreaBurst.apply(
            AreaBurst.Spec(centerX = 200f, centerY = 200f, radius = 2f, payload = 40f, armourPiercing = 100f),
            sys, hull,
        )
        assertEquals(0, result.modulesDamaged)
        assertEquals(0, result.segmentsWeakened)
        assertEquals(100f, sys.systemById("near")!!.currentHp)
    }

    @Test
    fun burstWeakensOverlappedArmourSegments() {
        // Centre near the +X (front) edge of the 20-half square: that edge sits at x=20.
        val before = hull.bestAlignedExternal(1f, 0f)!!.currentDensity
        val result = AreaBurst.apply(
            AreaBurst.Spec(centerX = 19f, centerY = 0f, radius = 2f, payload = 0f, armourPiercing = 100f, weakenAmount = 3f),
            systems(), hull,
        )
        assertTrue(result.segmentsWeakened >= 1, "the struck facing's segment was weakened")
        assertTrue(hull.bestAlignedExternal(1f, 0f)!!.currentDensity < before, "front segment density dropped")
    }

    @Test
    fun burstAcrossManyModules_damagesAll() {
        // A wide burst spanning both module squares (0 and 50) damages both.
        val sys = systems()
        val result = AreaBurst.apply(
            AreaBurst.Spec(centerX = 25f, centerY = 0f, radius = 30f, payload = 10f, armourPiercing = 100f),
            sys, ArmourSegments(emptyList()),
        )
        assertEquals(2, result.modulesDamaged)
        assertTrue(sys.systemById("near")!!.currentHp < 100f && sys.systemById("far")!!.currentHp < 100f)
    }
}
