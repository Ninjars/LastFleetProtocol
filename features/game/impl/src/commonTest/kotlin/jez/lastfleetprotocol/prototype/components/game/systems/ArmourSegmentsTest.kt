package jez.lastfleetprotocol.prototype.components.game.systems

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.gamecore.data.ArmourStats
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit 5 (R4/R5): runtime per-segment armour — directional baseline derived from edge normals, and
 * persistent two-rate weakening (defence value fast, hardness slow, monotonic).
 */
class ArmourSegmentsTest {

    private fun pt(x: Float, y: Float) = SceneOffset(x.sceneUnit, y.sceneUnit)

    // A class-rectangle hull (fighter-ish), centre origin, +X forward.
    private fun rectangleHull() = listOf(
        pt(12.5f, -2.5f), pt(12.5f, 2.5f), pt(-12.5f, 2.5f), pt(-12.5f, -2.5f),
    )

    private val directional = ArmourStats(
        hardness = 4f, density = 10f,
        frontMultiplier = 2f, sideMultiplier = 1f, rearMultiplier = 0.5f,
    )

    @Test
    fun fromHullPolygon_buildsOneExternalSegmentPerEdge() {
        val segments = ArmourSegments.fromHullPolygon(rectangleHull(), directional)
        assertEquals(4, segments.segments.size)
        assertTrue(segments.segments.all { it.isExternal }, "single hull piece → all edges external")
    }

    @Test
    fun fromHullPolygon_frontEdge_getsFrontScaledBaseline() {
        val segments = ArmourSegments.fromHullPolygon(rectangleHull(), directional)
        // The +X-facing edge (front) starts at the front-scaled hardness (4 × 2).
        val front = segments.bestAlignedExternal(1f, 0f)
        assertNotNull(front)
        assertEquals(8f, front.currentHardness, 0.01f)
        // The rear edge starts weaker (4 × 0.5).
        val rear = segments.bestAlignedExternal(-1f, 0f)
        assertNotNull(rear)
        assertEquals(2f, rear.currentHardness, 0.01f)
    }

    @Test
    fun weaken_dropsDensityFasterThanHardness_monotonically() {
        val segments = ArmourSegments.fromHullPolygon(rectangleHull(), directional)
        val front = segments.bestAlignedExternal(1f, 0f)!!
        val h0 = front.currentHardness
        val d0 = front.currentDensity

        front.weaken(2f)
        val hDrop = h0 - front.currentHardness
        val dDrop = d0 - front.currentDensity

        assertTrue(dDrop > 0f && hDrop > 0f, "both erode")
        assertTrue(dDrop > hDrop, "defence value (density) erodes faster than hardness: d=$dDrop h=$hDrop")

        // Monotonic: another hit only reduces further.
        val h1 = front.currentHardness
        front.weaken(2f)
        assertTrue(front.currentHardness < h1, "hardness keeps falling")
    }

    @Test
    fun weaken_persistsAndNeverRestores() {
        val segments = ArmourSegments.fromHullPolygon(rectangleHull(), directional)
        val seg = segments.segments.first()
        seg.weaken(1f)
        val after = seg.currentDensity
        // A zero/negative weaken is a no-op — armour does not recover.
        seg.weaken(0f)
        seg.weaken(-5f)
        assertEquals(after, seg.currentDensity, 0.0001f)
    }

    @Test
    fun weaken_clampsAtZero() {
        val segments = ArmourSegments.fromHullPolygon(rectangleHull(), directional)
        val seg = segments.segments.first()
        seg.weaken(10_000f)
        assertEquals(0f, seg.currentDensity, 0.0001f)
        assertEquals(0f, seg.currentHardness, 0.0001f)
    }

    @Test
    fun nearestExternal_findsTheStruckEdge() {
        val segments = ArmourSegments.fromHullPolygon(rectangleHull(), directional)
        // A point just outside the front edge resolves to the front segment (normal ≈ +X).
        val seg = segments.nearestExternal(pt(12.5f, 0f))
        assertNotNull(seg)
        assertTrue(seg.normalX > 0.9f, "nearest to the front edge → +X normal")
    }

    @Test
    fun bestAlignedExternal_skipsInternalSegments() {
        // An internal edge with a strongly +X normal must be ignored in favour of an external one.
        val internal = ArmourSegment(pt(0f, 0f), pt(0f, 1f), normalX = 1f, normalY = 0f, isExternal = false, baseline = directional)
        val external = ArmourSegment(pt(5f, 0f), pt(5f, 1f), normalX = 0.5f, normalY = 0.5f, isExternal = true, baseline = directional)
        val segments = ArmourSegments(listOf(internal, external))

        val best = segments.bestAlignedExternal(1f, 0f)
        assertTrue(best === external, "internal edge ignored even though better aligned")
    }

    @Test
    fun emptyOrDegeneratePolygon_yieldsNoSegments_noCrash() {
        assertTrue(ArmourSegments.fromHullPolygon(emptyList(), directional).segments.isEmpty())
        assertTrue(ArmourSegments.fromHullPolygon(listOf(pt(0f, 0f)), directional).segments.isEmpty())
        assertNull(ArmourSegments(emptyList()).bestAlignedExternal(1f, 0f))
    }
}
