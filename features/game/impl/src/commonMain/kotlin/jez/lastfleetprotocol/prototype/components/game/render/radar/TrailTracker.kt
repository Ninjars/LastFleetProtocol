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
 * [advance] and reads buffers back via [trail].
 *
 * When a ship leaves the plot (destroyed/removed) its trail does **not** vanish
 * instantly: the buffer lingers, frozen, for [lingerMs] and is drawn at a
 * decaying [fadeFor], then evicted. Defaulting [lingerMs] to the ship-loss
 * marker's TTL makes a dead ship's trail fade out in step with its death marker.
 * (No leak: the buffer is removed once the linger window elapses.)
 *
 * Retention is bounded two ways: at most [maxSamples] points per ship (oldest
 * evicted first), sampled at most once per [sampleIntervalMs] of simulation time.
 * All three are tuning tokens (defaults in [RadarTrailDefaults] / the marker
 * defaults); the per-sample fade curve over a buffer is the drawer's job.
 */
class TrailTracker(
    private val sampleIntervalMs: Int = RadarTrailDefaults.SAMPLE_INTERVAL_MS,
    private val maxSamples: Int = RadarTrailDefaults.MAX_SAMPLES,
    private val lingerMs: Int = RadarMarkerDefaults.SHIP_LOSS_TTL_MS,
    private val isRunning: () -> Boolean = { true },
) {
    init {
        require(sampleIntervalMs > 0) { "sampleIntervalMs must be positive" }
        require(maxSamples > 0) { "maxSamples must be positive" }
        require(lingerMs > 0) { "lingerMs must be positive" }
    }

    private val buffers = LinkedHashMap<Any, ArrayDeque<SceneOffset>>()

    /** Per-key elapsed linger time for trails whose ship has left the plot. */
    private val lingeringMs = HashMap<Any, Int>()
    private var accumulatedMs = 0

    /** Keys currently holding a trail buffer (live + lingering). For tests/draw. */
    val trackedKeys: Set<Any> get() = buffers.keys

    /**
     * Advance simulation time by [deltaTimeMs] and sample [positions] (live ships
     * keyed by identity) if a sample interval has elapsed.
     *
     * - Paused ([isRunning] false): appends nothing and ages nothing —
     *   pause neither grows, ages, nor expires trails (matches the marker tracker).
     * - Keys absent from [positions] (ship destroyed/removed): the buffer is kept
     *   and aged; it fades over [lingerMs] (see [fadeFor]) and is then evicted.
     * - At most one sample is appended per call even if multiple intervals
     *   elapsed — intermediate positions don't exist to be sampled anyway.
     */
    fun advance(deltaTimeMs: Int, positions: Map<Any, SceneOffset>) {
        if (!isRunning()) return

        // Age trails whose ship has left the plot; evict once the linger window
        // elapses. Live keys clear any linger state (death is normally one-way).
        val iterator = buffers.keys.iterator()
        while (iterator.hasNext()) {
            val key = iterator.next()
            if (key in positions) {
                lingeringMs.remove(key)
            } else {
                val elapsed = (lingeringMs[key] ?: 0) + deltaTimeMs
                if (elapsed >= lingerMs) {
                    iterator.remove()
                    lingeringMs.remove(key)
                } else {
                    lingeringMs[key] = elapsed
                }
            }
        }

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

    /**
     * Draw-fade multiplier for [key]: 1.0 for a live trail, decaying linearly to
     * 0 over [lingerMs] once its ship has left the plot (so a dead ship's trail
     * fades out with its loss marker).
     */
    fun fadeFor(key: Any): Float {
        val elapsed = lingeringMs[key] ?: return 1f
        return (1f - elapsed.toFloat() / lingerMs).coerceIn(0f, 1f)
    }
}

/**
 * Trail tuning tokens (sample cadence / retention). Screen-side fade and stroke
 * come from `BattleTheme`; these two only control how much history exists.
 * Iterated visually under the checkpoint guard.
 */
object RadarTrailDefaults {
    /** Simulation milliseconds between trail samples. */
    const val SAMPLE_INTERVAL_MS = 250

    /**
     * Maximum retained samples per ship (~30 s of history at the default cadence).
     * Lengthened from 40 at the Phase 1 checkpoint — longer trails communicate
     * each ship's movement far more clearly on the plot.
     */
    const val MAX_SAMPLES = 120
}
