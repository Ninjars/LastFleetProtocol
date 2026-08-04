package jez.lastfleetprotocol.prototype.components.game.combat

/**
 * Autonomous Combat Foundation — Unit 12. The deterministic, **team-local fire-reservation ledger**
 * (R13). Every in-flight salvo reserves a *discounted expected contribution* against its intended
 * target; fire control (`BasicAI` / `TargetSuitability`) reads the ledger at its retarget cadence so
 * a division avoids piling more fire onto a target whose destruction is already materially assured,
 * without abandoning targets whose destruction remains uncertain (the two-sided AE7 condition).
 *
 * **Driven ONLY from the shot-lifecycle funnel — never diffed per tick.** A reservation is added at
 * [ShotLifecycle.fire] ([reserve]) and released at [ShotLifecycle.resolve]/[ShotLifecycle.flushExpired]
 * ([release]) — the same single mutation funnel the [ShotFired]/[ShotResolved] events ride
 * (`emit-explicit-domain-events` learning). Because a shot resolves *exactly once* (U2 idempotency),
 * every reservation is released exactly once, so after all shots resolve the ledger is empty and
 * [totalReserved] is exactly `0f` (the leak invariant the tests assert).
 *
 * **Team-local + observable only (R7b).** A reservation carries the firing team, the intended
 * target's battle-stable id, and the *expected deposited damage* the shot will contribute — the
 * latter computed at fire time by [TargetSuitability.expectedDeposit] from **observable** state only
 * (enemy ship/armour class + facet layout are team-observable per the maintainer-settled Open
 * Question; current module damage / goals / thresholds stay privileged and are never read here). No
 * omniscient inputs, so both sides reason symmetrically.
 *
 * **Determinism.** The reservation store is an insertion-ordered [LinkedHashMap] keyed by the
 * monotonic shot id, so [reservedAgainst]/[totalReserved] fold their float sums in a replay-stable
 * order. No RNG. Reservation amounts are pure float functions of observable state.
 *
 * **Process-singleton lifecycle.** Like [ShotLifecycle] (which it shadows one-to-one), this is a
 * process-wide object cleared by [reset], called from [ShotLifecycle.reset] (itself invoked by
 * [BattleEvents.reset] at scene teardown and again at the top of a headless sweep). A battle — and a
 * sweep's per-battle run — therefore always begins with an empty ledger; no cross-battle leak.
 *
 * Single-threaded by design, like the Kubriko update loop that drives it.
 */
object FireReservationLedger {

    /**
     * A single in-flight shot's committed contribution: its firing [teamId], the intended
     * [targetId] (battle-stable ship id), and the discounted [amount] of expected deposited damage.
     */
    private class Reservation(val teamId: String, val targetId: String, val amount: Float)

    // Insertion-ordered (shot-id key, monotonic) so every fold is replay-stable.
    private val perShot = LinkedHashMap<Long, Reservation>()

    /** Live reservation count (== number of in-flight shots that reserved). Exposed for tests. */
    val reservationCount: Int get() = perShot.size

    /**
     * Reserve [amount] expected damage for shot [shotId], fired by [teamId] at [targetId]. Called
     * from [ShotLifecycle.fire]. A non-positive [amount] (or the disabled ablation, which passes 0f)
     * reserves nothing, so a flag-off run leaves the ledger empty and fire control untouched.
     */
    fun reserve(shotId: Long, teamId: String, targetId: String, amount: Float) {
        if (amount <= 0f) return
        perShot[shotId] = Reservation(teamId, targetId, amount)
    }

    /**
     * Release shot [shotId]'s reservation. Called from [ShotLifecycle.resolve]/[flushExpired] the
     * instant the shot reaches its terminal disposition (hit-intended / hit-other / miss / expiry /
     * termination flush). Idempotent — a shot that reserved nothing, or is released twice, is a no-op.
     */
    fun release(shotId: Long) {
        perShot.remove(shotId)
    }

    /**
     * Total expected damage [teamId]'s in-flight fire has committed against [targetId] — the sum over
     * every unresolved shot that reserved against that target. Folded in insertion (shot-id) order.
     */
    fun reservedAgainst(teamId: String, targetId: String): Float {
        var sum = 0f
        for (r in perShot.values) {
            if (r.teamId == teamId && r.targetId == targetId) sum += r.amount
        }
        return sum
    }

    /** Sum of every live reservation — the leak-invariant probe (exactly `0f` when nothing is in flight). */
    fun totalReserved(): Float {
        var sum = 0f
        for (r in perShot.values) sum += r.amount
        return sum
    }

    /** Drop every reservation. Called from [ShotLifecycle.reset] so the ledger rides the shot lifecycle. */
    fun reset() {
        perShot.clear()
    }

    /**
     * The **finishing margin** (R13, AE7): the fraction of a target's kill-equivalent durability of
     * *additional* expected damage that [isSufficientlyReserved] tolerates before it declares the
     * target already handled. A confidence buffer against the reservation being a discounted
     * *expectation* (not a guarantee): fire continues while committed damage has not yet covered
     * `(1 − FINISHING_MARGIN_FRACTION)` of the target's durability, so a materially-uncertain kill is
     * never abandoned. Tunable; the U12 default.
     */
    const val FINISHING_MARGIN_FRACTION = 0.2f

    /**
     * Whether [teamId]'s committed in-flight fire against a target of [killDurability] kill-equivalent
     * durability already **suffices** — i.e. `reservedExpectedDamage + margin ≥ remaining durability`
     * (the AE7 redirect condition). When true, fire control prefers to redirect the next salvo to a
     * target whose destruction is still uncertain; when false, the target's destruction is materially
     * uncertain and it keeps drawing fire. A non-positive [killDurability] (systemless fixture) is
     * never "sufficient", so such a target is always a live candidate (no starvation).
     *
     * Note fire control never *withholds* on this alone: a sole (or all-sufficient) target still
     * draws fire — this only steers the *choice between* targets (see `BasicAI.reservationAwareTarget`).
     */
    fun isSufficientlyReserved(teamId: String, targetId: String, killDurability: Float): Boolean {
        if (killDurability <= 0f) return false
        val reserved = reservedAgainst(teamId, targetId)
        return reserved + FINISHING_MARGIN_FRACTION * killDurability >= killDurability
    }
}
