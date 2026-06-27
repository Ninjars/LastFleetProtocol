package jez.lastfleetprotocol.prototype.components.game.combat

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

/**
 * Phase 3 / U7 (KTD8): the seeded combat RNG seam must be deterministic and replayable — a fixed
 * battle seed reproduces every projectile's stochastic draws, identically on JVM and Android.
 */
class CombatRandomTest {

    private fun draws(rng: kotlin.random.Random, n: Int = 8): List<Int> =
        List(n) { rng.nextInt() }

    @Test
    fun sameSeedAndOrdinal_reproduceTheSameStream() {
        val a = CombatRandom(battleSeed = 0xC0FFEE).randomForProjectile(3)
        val b = CombatRandom(battleSeed = 0xC0FFEE).randomForProjectile(3)
        assertEquals(draws(a), draws(b), "a fixed (seed, ordinal) must replay identically")
    }

    @Test
    fun nextProjectileRandom_matchesExplicitOrdinalsInOrder() {
        val seq = CombatRandom(battleSeed = 42L)
        val explicit = CombatRandom(battleSeed = 42L)
        val fromCounter = listOf(seq.nextProjectileRandom(), seq.nextProjectileRandom(), seq.nextProjectileRandom())
        fromCounter.forEachIndexed { ordinal, rng ->
            assertEquals(
                draws(explicit.randomForProjectile(ordinal.toLong())),
                draws(rng),
                "the spawn counter must map to ordinals 0,1,2,… in order",
            )
        }
    }

    @Test
    fun adjacentOrdinals_decorrelate() {
        val cr = CombatRandom(battleSeed = 7L)
        assertNotEquals(
            cr.randomForProjectile(0).nextInt(),
            cr.randomForProjectile(1).nextInt(),
            "sequential projectiles must not share a near-identical stream",
        )
    }

    @Test
    fun differentBattleSeeds_produceDifferentStreams() {
        assertNotEquals(
            CombatRandom(battleSeed = 1L).randomForProjectile(0).nextInt(),
            CombatRandom(battleSeed = 2L).randomForProjectile(0).nextInt(),
        )
    }

    @Test
    fun mixSeed_isPinned_forCrossPlatformDeterminism() {
        // A concrete pin: if kotlin.random's seeding or our mix ever diverged (incl. JVM vs Android),
        // this value would change. Guards KTD8's "identical on both platforms".
        assertEquals(PINNED_MIX, CombatRandom.mixSeed(0L, 0L))
        assertEquals(PINNED_FIRST_DRAW, CombatRandom(battleSeed = 12345L).randomForProjectile(0).nextInt())
    }

    @Test
    fun mixSeed_isStableUnderReinvocation() {
        assertTrue(CombatRandom.mixSeed(99L, 5L) == CombatRandom.mixSeed(99L, 5L))
    }

    private companion object {
        // Pinned at authoring; see mixSeed_isPinned_forCrossPlatformDeterminism.
        const val PINNED_MIX = 0L
        const val PINNED_FIRST_DRAW = 642638564
    }
}
