package jez.lastfleetprotocol.prototype.components.game.render.radar

import com.pandulapeter.kubriko.types.SceneOffset

/**
 * Bounded ring buffers of sampled ship positions for radar trails (R7).
 *
 * Owned by [RadarOverlay] (not per-ship state): one tracker per scene, dying with
 * the overlay on `clearScene`. Advanced on the *simulation* delta so trails age in
 * sim time — a paused game appends nothing (the [isRunning] gate mirrors `Bullet`'s
 * self-gate on `StateManager.isRunning`), and future sim-rate multipliers age
 * trails proportionally.
 *
 * Pure logic, no drawing: [RadarOverlay] feeds live ship positions each frame via
 * [advance] and reads buffers back via [trail]. Ships removed mid-scene are evicted
 * on the next [advance] call because they no longer appear in the positions map —
 * no leak, no stale trail draw.
 *
 * Retention is bounded two ways: at most [maxSamples] points per ship (oldest
 * evicted first), sampled at most once per [sampleIntervalMs] of simulation time.
 * Both are tuning tokens (defaults in [RadarTrailDefaults]); the fade curve over
 * the retained samples is the drawer's job.
 */
class TrailTracker(
    private val sampleIntervalMs: Int = RadarTrailDefaults.SAMPLE_INTERVAL_MS,
    private val maxSamples: Int = RadarTrailDefaults.MAX_SAMPLES,
    private val isRunning: () -> Boolean = { true },
) {
    init {
        require(sampleIntervalMs > 0) { "sampleIntervalMs must be positive" }
        require(maxSamples > 0) { "maxSamples must be positive" }
    }

    private val buffers = LinkedHashMap<Any, ArrayDeque<SceneOffset>>()
    private var accumulatedMs = 0

    /** Keys currently holding a trail buffer. Exposed for tests / diagnostics. */
    val trackedKeys: Set<Any> get() = buffers.keys

    /**
     * Advance simulation time by [deltaTimeMs] and sample [positions] (live ships
     * keyed by identity) if a sample interval has elapsed.
     *
     * - Paused ([isRunning] false): appends nothing and accumulates no time —
     *   pause neither grows nor ages trails.
     * - Keys absent from [positions] (ship destroyed/removed): buffer evicted.
     * - At most one sample is appended per call even if multiple intervals
     *   elapsed — intermediate positions don't exist to be sampled anyway.
     */
    fun advance(deltaTimeMs: Int, positions: Map<Any, SceneOffset>) {
        if (!isRunning()) return

        // Evict trails of ships no longer on the plot (removed mid-scene).
        buffers.keys.retainAll(positions.keys)

        accumulatedMs += deltaTimeMs
        if (accumulatedMs < sampleIntervalMs) return
        accumulatedMs %= sampleIntervalMs

        for ((key, position) in positions) {
            val buffer = buffers.getOrPut(key) { ArrayDeque(maxSamples) }
            buffer.addLast(position)
            while (buffer.size > maxSamples) {
                buffer.removeFirst()
            }
        }
    }

    /** Sampled positions for [key], oldest first. Empty if untracked. */
    fun trail(key: Any): List<SceneOffset> = buffers[key] ?: emptyList()
}

/**
 * Trail tuning tokens (sample cadence / retention). Screen-side fade and stroke
 * come from `BattleTheme`; these two only control how much history exists.
 * Iterated visually under the checkpoint guard.
 */
object RadarTrailDefaults {
    /** Simulation milliseconds between trail samples. */
    const val SAMPLE_INTERVAL_MS = 250

    /** Maximum retained samples per ship (~10 s of history at the default cadence). */
    const val MAX_SAMPLES = 40
}
