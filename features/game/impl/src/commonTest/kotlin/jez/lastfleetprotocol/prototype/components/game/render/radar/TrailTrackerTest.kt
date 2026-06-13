package jez.lastfleetprotocol.prototype.components.game.render.radar

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TrailTrackerTest {

    private val ship = "ship-a"
    private val otherShip = "ship-b"

    private fun scene(x: Float, y: Float = 0f) = SceneOffset(x.sceneUnit, y.sceneUnit)

    private fun positions(vararg entries: Pair<Any, SceneOffset>) = mapOf(*entries)

    // --- Sampling at the configured interval ---

    @Test
    fun noSampleBeforeTheIntervalElapses() {
        val tracker = TrailTracker(sampleIntervalMs = 100, maxSamples = 10)
        tracker.advance(99, positions(ship to scene(1f)))
        assertEquals(emptyList(), tracker.trail(ship))
    }

    @Test
    fun samplesOnceTheIntervalElapses_includingAcrossCalls() {
        val tracker = TrailTracker(sampleIntervalMs = 100, maxSamples = 10)
        tracker.advance(60, positions(ship to scene(1f)))
        tracker.advance(40, positions(ship to scene(2f))) // 100ms accumulated
        assertEquals(listOf(scene(2f)), tracker.trail(ship))

        tracker.advance(99, positions(ship to scene(3f)))
        assertEquals(1, tracker.trail(ship).size) // still inside the next interval
        tracker.advance(1, positions(ship to scene(4f)))
        assertEquals(listOf(scene(2f), scene(4f)), tracker.trail(ship))
    }

    @Test
    fun oversizedDeltaAppendsOnlyOneSample() {
        // Intermediate positions don't exist to be sampled; a long frame must not
        // flood the buffer with duplicates of the current position.
        val tracker = TrailTracker(sampleIntervalMs = 100, maxSamples = 10)
        tracker.advance(450, positions(ship to scene(1f)))
        assertEquals(listOf(scene(1f)), tracker.trail(ship))
    }

    // --- Retention cap ---

    @Test
    fun retentionCapEvictsOldestFirst() {
        val tracker = TrailTracker(sampleIntervalMs = 10, maxSamples = 3)
        for (i in 1..5) {
            tracker.advance(10, positions(ship to scene(i.toFloat())))
        }
        assertEquals(listOf(scene(3f), scene(4f), scene(5f)), tracker.trail(ship))
    }

    // --- Ship removed mid-scene ---

    @Test
    fun shipRemovedMidSceneHasItsBufferEvicted() {
        val tracker = TrailTracker(sampleIntervalMs = 10, maxSamples = 10)
        tracker.advance(10, positions(ship to scene(1f), otherShip to scene(9f)))
        assertEquals(setOf<Any>(ship, otherShip), tracker.trackedKeys)

        // otherShip no longer reported (destroyed/removed): evicted, no stale trail.
        tracker.advance(10, positions(ship to scene(2f)))
        assertEquals(setOf<Any>(ship), tracker.trackedKeys)
        assertEquals(emptyList(), tracker.trail(otherShip))
        assertEquals(listOf(scene(1f), scene(2f)), tracker.trail(ship))
    }

    // --- Zero-velocity ship ---

    @Test
    fun zeroVelocityShipIsSafe_repeatedIdenticalPositionsStayBounded() {
        val tracker = TrailTracker(sampleIntervalMs = 10, maxSamples = 4)
        repeat(20) {
            tracker.advance(10, positions(ship to scene(5f, 5f)))
        }
        val trail = tracker.trail(ship)
        assertEquals(4, trail.size)
        assertTrue(trail.all { it == scene(5f, 5f) })
    }

    // --- Pause gate (mirrors Bullet's StateManager.isRunning self-gate) ---

    @Test
    fun pausedGameAppendsNoSamplesAndAccumulatesNoTime() {
        var running = true
        val tracker = TrailTracker(sampleIntervalMs = 100, maxSamples = 10, isRunning = { running })
        tracker.advance(100, positions(ship to scene(1f)))
        assertEquals(1, tracker.trail(ship).size)

        running = false
        repeat(10) {
            tracker.advance(100, positions(ship to scene(2f)))
        }
        assertEquals(listOf(scene(1f)), tracker.trail(ship)) // nothing appended while paused

        // Paused time must not count toward the next sample either: resuming
        // requires a full fresh interval before the next append.
        running = true
        tracker.advance(99, positions(ship to scene(3f)))
        assertEquals(1, tracker.trail(ship).size)
        tracker.advance(1, positions(ship to scene(3f)))
        assertEquals(listOf(scene(1f), scene(3f)), tracker.trail(ship))
    }
}
