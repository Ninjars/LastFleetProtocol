package jez.lastfleetprotocol.prototype.components.game.combat

/**
 * The battle's **master-seed** seam (harness plan U2, R2; resolves design-doc I3).
 *
 * A battle is driven by one `masterSeed`; every stochastic subsystem draws from its **own**
 * deterministic sub-seed derived here, so `(scenario, masterSeed)` fully determines the battle and
 * two different master seeds diverge across *every* consumer at once (no accidental seed-sharing
 * that would collapse variance). The derivation reuses [CombatRandom.mixSeed] (a SplitMix64
 * finalizer) with a distinct, fixed per-consumer [Consumer.tag], so:
 *
 * - **Decorrelated** — the finalizer well-separates adjacent tags, so the combat stream and the
 *   admiral stream share no structure even though both come from the same master seed.
 * - **Platform-independent** — integer ops only (see [CombatRandom]'s cross-platform note), so a
 *   fixed master seed replays identically on JVM and Android.
 *
 * This is a pure derivation with **no default behaviour of its own**: the shipped game only reaches
 * it when a master seed is explicitly supplied (the harness path). With no master seed the game
 * keeps its existing per-battle RNG lifecycle untouched (R7).
 */
object BattleSeeds {

    /**
     * A stochastic subsystem that consumes a sub-seed. Each carries a fixed, arbitrary [tag] that
     * decorrelates its stream from every other consumer. **Never renumber a tag** — a value is part
     * of the replay contract (changing it re-rolls that subsystem for every recorded master seed).
     */
    enum class Consumer(val tag: Long) {
        /** Per-projectile impact resolution (to-hit, ricochet, AP/HE depth, burst) via [CombatRandom]. */
        COMBAT(0x01),

        /** The enemy [jez.lastfleetprotocol.prototype.components.game.squadron.RandomAdmiral]'s order stream. */
        ENEMY_ADMIRAL(0x02),

        /**
         * The **player**-side admiral's order stream, used only when the headless harness drives the
         * player side with a [jez.lastfleetprotocol.prototype.components.game.squadron.RandomAdmiral]
         * (harness plan U6, agency delta). Decorrelated from [ENEMY_ADMIRAL] so a mirrored fleet with
         * a random admiral on *each* side is genuinely symmetric, not two sides sharing an order
         * stream. The shipped game never reaches this — its player side has no admiral (R7).
         */
        PLAYER_ADMIRAL(0x03),

        /**
         * The **doctrine** RNG stream (Phase 4 — battleplans). Reserved for any stochastic choice a
         * [jez.lastfleetprotocol.prototype.components.game.squadron.BattleplanAdmiral] might draw;
         * decorrelated from the two admiral streams so a plan-driven side never shares structure with
         * a random one. The v0 executor is **deterministic** (geometry-reading, stable id tie-breaks),
         * so it currently draws nothing — this tag exists so the replay contract is stable when a
         * future doctrine choice does need randomness. Appended, never renumbered (replay contract).
         */
        DOCTRINE(0x04),

        /**
         * The **active-evasion jink-phase** stream (Autonomous Combat Foundation / U4, R10). Each ship
         * draws one deterministic phase offset from this sub-seed (by spawn ordinal) so squadron-mates
         * weave out of unison while replay stays byte-identical. Decorrelated from [COMBAT] so drawing
         * evasion phases never perturbs the impact stream — which is why authoring evasion on the
         * reference roster leaves the default-roster R7 golden unchanged. Appended, never renumbered
         * (replay contract).
         */
        EVASION(0x05),
    }

    /** The deterministic sub-seed for [consumer] under [masterSeed]. */
    fun derive(masterSeed: Long, consumer: Consumer): Long =
        CombatRandom.mixSeed(masterSeed, consumer.tag)
}
