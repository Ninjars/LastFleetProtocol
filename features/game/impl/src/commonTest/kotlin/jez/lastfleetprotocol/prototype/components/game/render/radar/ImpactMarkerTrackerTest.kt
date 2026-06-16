package jez.lastfleetprotocol.prototype.components.game.render.radar

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import jez.lastfleetprotocol.prototype.components.game.actors.DestructionCause
import jez.lastfleetprotocol.prototype.components.game.combat.ImpactEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Marker TTL behaviour for the radar's impact/loss markers (U5, R10): markers
 * expire after their TTL on simulation time, pause freezes aging, ship losses
 * outlive impact flashes, and co-located simultaneous events stay bounded.
 * Mirrors `TrailTrackerTest` — same scene-scoped pure-class pattern.
 */
class ImpactMarkerTrackerTest {

    private val position = SceneOffset(5f.sceneUnit, 5f.sceneUnit)

    private fun deflect() = ImpactEvent.Deflect(position, "player", "enemy")

    private fun shipLost() = ImpactEvent.ShipLost(
        position = position,
        teamId = "enemy",
        shipClass = "cruiser",
        cause = DestructionCause.HULL,
    )

    // --- TTL expiry on simulation time ---

    @Test
    fun markerSurvivesUntilItsTtl_thenExpires() {
        val tracker = ImpactMarkerTracker(impactTtlMs = 500, shipLossTtlMs = 2000)
        tracker.record(deflect())

        tracker.advance(499)
        assertEquals(1, tracker.markers.size, "marker must live until its TTL elapses")

        tracker.advance(1) // 500ms total — remaining hits zero
        assertTrue(tracker.markers.isEmpty(), "marker must expire once its TTL elapses")
    }

    @Test
    fun shipLossMarkerOutlivesImpactMarkers() {
        val tracker = ImpactMarkerTracker(impactTtlMs = 500, shipLossTtlMs = 2000)
        tracker.record(deflect())
        tracker.record(shipLost())

        tracker.advance(500)
        assertEquals(1, tracker.markers.size, "impact flash expired; the loss lingers")
        assertTrue(tracker.markers.single().event is ImpactEvent.ShipLost)

        tracker.advance(1500)
        assertTrue(tracker.markers.isEmpty())
    }

    @Test
    fun fadeRunsFromOneAtBirthToZeroAtExpiry() {
        val tracker = ImpactMarkerTracker(impactTtlMs = 1000, shipLossTtlMs = 2000)
        tracker.record(deflect())
        assertEquals(1f, tracker.markers.single().fade)

        tracker.advance(750)
        assertEquals(0.25f, tracker.markers.single().fade)
    }

    // --- Pause gate: a paused game expires no markers ---

    @Test
    fun pausedGameAgesNoMarkers() {
        var running = true
        val tracker = ImpactMarkerTracker(
            impactTtlMs = 500,
            shipLossTtlMs = 2000,
            isRunning = { running },
        )
        tracker.record(deflect())

        running = false
        tracker.advance(10_000) // way past the TTL while paused
        assertEquals(1, tracker.markers.size, "TTLs are frozen while paused")
        assertEquals(1f, tracker.markers.single().fade, "no aging at all while paused")

        running = true
        tracker.advance(500)
        assertTrue(tracker.markers.isEmpty(), "aging resumes on unpause")
    }

    // --- Co-located simultaneous events: safe and bounded ---

    @Test
    fun simultaneousColocatedEvents_allRecorded_noCrash() {
        val tracker = ImpactMarkerTracker(impactTtlMs = 500, shipLossTtlMs = 2000)
        repeat(10) { tracker.record(deflect()) } // same frame, same position
        tracker.record(shipLost())

        assertEquals(11, tracker.markers.size)
        tracker.advance(100) // all age together without issue
        assertEquals(11, tracker.markers.size)
    }

    @Test
    fun markerCountIsBounded_oldestEvictedFirst() {
        val tracker = ImpactMarkerTracker(impactTtlMs = 500, shipLossTtlMs = 2000, maxMarkers = 3)
        tracker.record(shipLost()) // oldest — will be evicted
        repeat(3) { tracker.record(deflect()) }

        assertEquals(3, tracker.markers.size, "retention cap holds under event bursts")
        assertTrue(
            tracker.markers.none { it.event is ImpactEvent.ShipLost },
            "oldest marker is the one evicted",
        )
    }
}
