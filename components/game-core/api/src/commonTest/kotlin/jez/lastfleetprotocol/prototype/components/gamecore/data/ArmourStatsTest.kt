package jez.lastfleetprotocol.prototype.components.gamecore.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit 5 (R4): the directional-armour blend. `forNormal` resolves the struck facing from the
 * outward normal, reading a pure facing at the cardinal directions and a smooth mix in between
 * (no exploitable hardness cliff at a facing boundary).
 */
class ArmourStatsTest {

    private val profile = ArmourStats(
        hardness = 4f,
        density = 10f,
        frontMultiplier = 2f,
        sideMultiplier = 1f,
        rearMultiplier = 0.5f,
    )

    @Test
    fun forNormal_headOn_usesFrontProfile() {
        val a = profile.forNormal(1f, 0f)
        assertEquals(8f, a.hardness, 0.001f)
        assertEquals(20f, a.density, 0.001f)
    }

    @Test
    fun forNormal_beam_usesSideProfile() {
        val a = profile.forNormal(0f, 1f)
        assertEquals(4f, a.hardness, 0.001f)
        val b = profile.forNormal(0f, -1f)
        assertEquals(4f, b.hardness, 0.001f, "side is symmetric in Y")
    }

    @Test
    fun forNormal_stern_usesRearProfile() {
        val a = profile.forNormal(-1f, 0f)
        assertEquals(2f, a.hardness, 0.001f)
    }

    @Test
    fun forNormal_oblique_blendsSmoothly_noCliff() {
        // A normal 45° between front and side reads strictly between the two facings.
        val diag = profile.forNormal(0.70710678f, 0.70710678f)
        assertTrue(diag.hardness < 8f && diag.hardness > 4f, "front-side blend between 8 and 4: ${diag.hardness}")
        // front=8, side=4, equal weights → 6.
        assertEquals(6f, diag.hardness, 0.01f)
    }

    @Test
    fun forNormal_normalisesNonUnitInput() {
        val a = profile.forNormal(5f, 0f) // same direction as (1,0)
        assertEquals(8f, a.hardness, 0.001f)
    }

    @Test
    fun forNormal_degenerateNormal_fallsBackToBase() {
        val a = profile.forNormal(0f, 0f)
        assertEquals(4f, a.hardness, 0.001f)
        assertEquals(10f, a.density, 0.001f)
    }

    @Test
    fun forNormal_uniformProfile_isIdentity() {
        val uniform = ArmourStats(hardness = 3f, density = 5f)
        val a = uniform.forNormal(1f, 0f)
        assertEquals(3f, a.hardness, 0.001f)
        assertEquals(5f, a.density, 0.001f)
    }
}
