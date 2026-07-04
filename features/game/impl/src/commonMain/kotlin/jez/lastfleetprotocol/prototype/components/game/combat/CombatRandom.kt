package jez.lastfleetprotocol.prototype.components.game.combat

import kotlin.random.Random

/**
 * The battle's deterministic RNG seam (Phase 3 / U7, KTD8).
 *
 * A battle carries one [battleSeed]; every projectile derives a **deterministic sub-seed** from it
 * plus a per-projectile ordinal, and resolves all of its stochastic draws (to-hit, ricochet/
 * incidence, AP depth, HE depth, burst placement) from that one [Random]. Consequences:
 *
 * - **Replayable** — re-running a battle with the same [battleSeed] reproduces every impact, which
 *   underpins balance tooling and is a cheap multiplayer hedge.
 * - **Cross-platform identical** — `kotlin.random.Random(Long)` is a platform-independent XorWow in
 *   the common stdlib, so a fixed seed yields the same sequence on JVM and Android (KTD8's
 *   determinism guarantee). [CombatRandomTest] pins a concrete value so a divergence would fail.
 *
 * The per-projectile [Random] is created **once at spawn** (not per frame), so the per-frame hot
 * path allocates nothing; a battle creates one small [Random] per projectile, on a cold (collision)
 * path. Sub-seeds are decorrelated via a SplitMix64 finalizer so adjacent ordinals don't yield
 * near-identical streams.
 */
class CombatRandom(val battleSeed: Long) {

    private var nextProjectileOrdinal: Long = 0L

    /**
     * A fresh deterministic [Random] for the next projectile — call exactly once when a projectile
     * spawns. Ordinals are assigned in the (single-threaded, deterministic) spawn order, so a fixed
     * [battleSeed] replays identically.
     */
    fun nextProjectileRandom(): Random = randomForProjectile(nextProjectileOrdinal++)

    /**
     * The deterministic [Random] for a specific projectile [ordinal] — order-independent and
     * replayable (the same `(battleSeed, ordinal)` always yields the same stream).
     */
    fun randomForProjectile(ordinal: Long): Random = Random(mixSeed(battleSeed, ordinal))

    companion object {
        /**
         * Derive a decorrelated sub-seed from `(battleSeed, ordinal)` via the SplitMix64 finalizer.
         * Pure and platform-independent (integer ops only), so it is part of the determinism
         * guarantee. Even sequential ordinals produce well-separated streams.
         */
        fun mixSeed(battleSeed: Long, ordinal: Long): Long {
            var z = battleSeed + ordinal * 0x9E3779B97F4A7C15uL.toLong()
            z = (z xor (z ushr 30)) * 0xBF58476D1CE4E5B9uL.toLong()
            z = (z xor (z ushr 27)) * 0x94D049BB133111EBuL.toLong()
            return z xor (z ushr 31)
        }
    }
}
