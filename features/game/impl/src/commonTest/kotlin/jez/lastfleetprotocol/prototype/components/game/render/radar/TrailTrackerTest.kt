package jez.lastfleetprotocol.prototype.components.game.render.radar

import com.pandulapeter.kubriko.helpers.extensions.sceneUnit
import com.pandulapeter.kubriko.types.SceneOffset
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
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

    // --- Ship removed mid-scene: trail lingers, fades, then evicts ---

    @Test
    fun destroyedShipTrailLingersFrozenThenEvicts() {
        val tracker = TrailTracker(sampleIntervalMs = 10, maxSamples = 10, lingerMs = 100)
        tracker.advance(10, positions(ship to scene(1f), otherShip to scene(9f)))
        assertEquals(setOf<Any>(ship, otherShip), tracker.trackedKeys)

        // otherShip gone (destroyed): its trail lingers (frozen, fading), not evicted.
        tracker.advance(10, positions(ship to scene(2f)))
        assertTrue(otherShip in tracker.trackedKeys, "dead ship's trail should linger, not vanish")
        assertEquals(listOf(scene(9f)), tracker.trail(otherShip), "lingering trail is frozen at its last samples")
        assertTrue(tracker.fadeFor(otherShip) < 1f, "a lingering trail fades")
        assertEquals(1f, tracker.fadeFor(ship), "a live ship's trail is full strength")
        assertEquals(listOf(scene(1f), scene(2f)), tracker.trail(ship)) // live ship keeps sampling

        // Once the linger window elapses (10 + 90 = 100ms), the dead trail evicts — no leak.
        tracker.advance(90, positions(ship to scene(3f)))
        assertFalse(otherShip in tracker.trackedKeys, "trail must evict after the linger window")
        assertEquals(emptyList(), tracker.trail(otherShip))
    }

    @Test
    fun lingeringTrailFadeDecaysLinearlyToZero() {
        val tracker = TrailTracker(sampleIntervalMs = 10, maxSamples = 10, lingerMs = 100)
        tracker.advance(10, positions(ship to scene(1f), otherShip to scene(9f)))
        tracker.advance(50, positions(ship to scene(2f))) // otherShip gone, 50/100 elapsed
        assertTrue(abs(tracker.fadeFor(otherShip) - 0.5f) < 1e-4f, "fade should be ~0.5 halfway through linger")
    }

    @Test
    fun pauseFreezesLingeringTrailFade() {
        var running = true
        val tracker = TrailTracker(sampleIntervalMs = 10, maxSamples = 10, lingerMs = 100, isRunning = { running })
        tracker.advance(10, positions(ship to scene(1f), otherShip to scene(9f)))
        tracker.advance(10, positions(ship to scene(2f))) // otherShip gone, 10ms lingered

        val fadeBeforePause = tracker.fadeFor(otherShip)
        running = false
        repeat(20) { tracker.advance(100, positions(ship to scene(2f))) }
        assertEquals(fadeBeforePause, tracker.fadeFor(otherShip), "pause must freeze the lingering fade")
        assertTrue(otherShip in tracker.trackedKeys, "paused linger must not expire")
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
