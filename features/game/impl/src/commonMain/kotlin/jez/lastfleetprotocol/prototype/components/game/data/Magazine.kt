package jez.lastfleetprotocol.prototype.components.game.data

/**
 * The burst-magazine ammunition state of a [Gun] (Spinal-Weapons U4a, R4). Factored out of [Gun] so
 * the round count + rearm bookkeeping is unit-testable without the engine — bullet spawning and the
 * fire/burst *timing* state machine stay in [Gun], which drives this via [spend]/[tickRearm] and
 * gates every call on its own `condition`.
 *
 * A magazine holds [capacity] rounds and rearms over [rearmMs]. When it runs dry [Gun] triggers a
 * full rearm; the AI can also command an *early* rearm on a partially-spent magazine
 * ([beginPrematureRearm]) — the attack craft rearms on the way out regardless of rounds left. That
 * rearm's duration is proportional to the rounds already *spent* (a full magazine's worth =
 * [rearmMs]); unspent rounds are kept, never blocking or lengthening the refill, which always tops
 * the magazine back up to [capacity].
 */
internal class Magazine(
    val capacity: Int,
    private val rearmMs: Int,
) {
    var rounds: Int = capacity
        private set

    /** Milliseconds left on an in-progress rearm; 0 when not rearming. */
    var remainingRearmMs: Int = 0
        private set

    /** True while a rearm timer is running. */
    val isRearming: Boolean get() = remainingRearmMs > 0

    fun isEmpty(): Boolean = rounds <= 0

    /** Consume one round (no-op on an empty magazine). */
    fun spend() {
        if (rounds > 0) rounds -= 1
    }

    /** Begin a full rearm — the automatic reload when the magazine runs dry. */
    fun beginFullRearm() {
        remainingRearmMs = rearmMs
    }

    /**
     * Begin an early rearm with a partially-spent magazine: duration proportional to rounds spent,
     * unspent rounds kept. No-op when already rearming or when nothing has been spent.
     */
    fun beginPrematureRearm() {
        if (remainingRearmMs > 0) return
        val spent = capacity - rounds
        if (spent <= 0) return
        remainingRearmMs = (rearmMs.toLong() * spent / capacity).toInt()
    }

    /**
     * Advance an in-progress rearm by [deltaMs]. Returns true — and refills to [capacity] — on the
     * tick it completes. Call only while rearming; [Gun] gates this on its `LOADING` condition, so
     * (matching the pre-refactor behaviour) a zero-duration rearm completes on the first tick.
     */
    fun tickRearm(deltaMs: Int): Boolean {
        remainingRearmMs -= deltaMs
        return if (remainingRearmMs <= 0) {
            rounds = capacity
            remainingRearmMs = 0
            true
        } else {
            false
        }
    }
}
