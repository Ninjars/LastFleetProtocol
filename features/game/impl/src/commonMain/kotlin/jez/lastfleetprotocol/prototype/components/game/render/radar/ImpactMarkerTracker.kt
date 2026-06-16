package jez.lastfleetprotocol.prototype.components.game.render.radar

import jez.lastfleetprotocol.prototype.components.game.combat.ImpactEvent

/**
 * TTL'd list of world-anchored impact markers for the radar plot (R10).
 *
 * Mirrors [TrailTracker]'s shape exactly: owned by [RadarOverlay] (one tracker
 * per scene, dying with the overlay on `clearScene`), pure logic with no drawing,
 * aged on the *simulation* delta via [advance] so markers expire in sim time — a
 * paused game freezes every TTL (the [isRunning] gate mirrors `Bullet`'s
 * self-gate on `StateManager.isRunning`), and future sim-rate multipliers age
 * them proportionally.
 *
 * [record] is the [jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents]
 * subscriber target. Markers are bounded at [maxMarkers] (oldest evicted first),
 * so a burst of co-located simultaneous impacts can never accumulate unboundedly.
 */
class ImpactMarkerTracker(
    private val impactTtlMs: Int = RadarMarkerDefaults.IMPACT_TTL_MS,
    private val shipLossTtlMs: Int = RadarMarkerDefaults.SHIP_LOSS_TTL_MS,
    private val maxMarkers: Int = RadarMarkerDefaults.MAX_MARKERS,
    private val isRunning: () -> Boolean = { true },
) {
    init {
        require(impactTtlMs > 0) { "impactTtlMs must be positive" }
        require(shipLossTtlMs > 0) { "shipLossTtlMs must be positive" }
        require(maxMarkers > 0) { "maxMarkers must be positive" }
    }

    /**
     * A live marker: the [event] it visualises plus its TTL state. [remaining]
     * counts down from [ttlMs]; the drawer reads [fade] (1 at birth → 0 at
     * expiry) for alpha.
     */
    class Marker internal constructor(
        val event: ImpactEvent,
        val ttlMs: Int,
    ) {
        var remainingMs: Int = ttlMs
            internal set

        /** 1 when fresh, linearly down to 0 at expiry. */
        val fade: Float get() = (remainingMs.toFloat() / ttlMs).coerceIn(0f, 1f)
    }

    private val live = ArrayDeque<Marker>()

    /** Live (unexpired) markers, oldest first. */
    val markers: List<Marker> get() = live

    /**
     * Append a marker for [event]. Ship losses get the longer
     * [shipLossTtlMs] — a loss should linger; impacts flash. Not gated on
     * [isRunning]: events only originate from running combat code, and a marker
     * recorded is a marker owed.
     */
    fun record(event: ImpactEvent) {
        live.addLast(
            Marker(
                event = event,
                ttlMs = if (event is ImpactEvent.ShipLost) shipLossTtlMs else impactTtlMs,
            ),
        )
        while (live.size > maxMarkers) {
            live.removeFirst()
        }
    }

    /**
     * Age every marker by [deltaTimeMs] of simulation time and drop the expired.
     * Paused ([isRunning] false): nothing ages — TTLs are frozen.
     */
    fun advance(deltaTimeMs: Int) {
        if (!isRunning()) return
        live.forEach { it.remainingMs -= deltaTimeMs }
        live.removeAll { it.remainingMs <= 0 }
    }
}

/**
 * Marker tuning tokens (lifetimes / retention bound). Colours and symbol sizes
 * come from `BattleTheme` / `RadarOverlay`; these only control how long markers
 * live. Iterated visually under the checkpoint guard.
 */
object RadarMarkerDefaults {
    /** Lifetime of ricochet/deflect/penetrate flash markers, in simulation ms. */
    const val IMPACT_TTL_MS = 900

    /** Lifetime of a ship-loss marker — lingers so a kill is unmistakable (R10). */
    const val SHIP_LOSS_TTL_MS = 4000

    /** Hard cap on simultaneous live markers (oldest evicted first). */
    const val MAX_MARKERS = 128
}
