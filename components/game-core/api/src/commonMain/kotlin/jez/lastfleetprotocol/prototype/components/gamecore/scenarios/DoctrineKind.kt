package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

/**
 * The plan-id registry for the authored battleplans, sibling to [AdmiralKind]. A coarse selector the
 * harness CLI (`--plan assault`), the in-game launcher, and `startScene` share; `impl` never needs
 * a new enum because the executor (`BattleplanAdmiral`) reads the [Battleplan] *data* threaded from
 * the [Scenario].
 *
 * Kept deliberately small — only the two MVP plans — per the slot-authoring learning (no speculative
 * plan ids before their doctrine lands). Line / Encircle / Flank append here in Phase B (Unit B1).
 *
 * [planId] is the stable string an authored [Battleplan.id] carries, so `--plan <planId>` and a
 * serialized scenario agree on the same key.
 */
enum class DoctrineKind(val planId: String) {
    /** Concentrate-and-defeat-in-detail: a Van fixes the enemy centre while a Hammer envelops the
     *  weakest wing. Tests the concentration + intervention half of the agency thesis. */
    ASSAULT("assault"),

    /** Dispersed screen holding at max (`Far`) range — the clock-win / hit-and-run path. */
    SKIRMISH("skirmish"),
    ;

    companion object {
        /** The [DoctrineKind] with this [planId], or `null` if none (unknown `--plan` arg → caller errors). */
        fun byId(planId: String): DoctrineKind? = entries.firstOrNull { it.planId == planId }
    }
}

/**
 * The authored MVP battleplans as pure data. These are *templates* bound to squadron ids: the
 * builders ([assault], [skirmish]) let a scenario preset field the plan against its own squadron ids,
 * while [ASSAULT] / [SKIRMISH] are self-contained examples (a fixed squadron-id convention) used for
 * round-trip tests and as the default assignment when a caller only names a [DoctrineKind].
 *
 * The plan is authored here (api) as data; the *execution* of these plans — the geometry that turns
 * roles/phases into Phase-2 orders — lives in `BattleplanAdmiral` (`features/game/impl`, Unit A2).
 */
object BattleplanPresets {

    /** Squadron-id convention for the self-contained example plans. Scenario presets that want to run
     *  an example plan unchanged author squadrons with these ids. */
    const val VAN_SQUADRON: String = "van"
    const val HAMMER_SQUADRON: String = "hammer"
    const val SCREEN_SQUADRON_PREFIX: String = "screen-"

    /**
     * Build an Assault plan: [vanSquadrons] fix the enemy centre (committed from the start),
     * [hammerSquadrons] stage until the van makes contact, then envelop the weakest enemy wing.
     */
    fun assault(vanSquadrons: List<String>, hammerSquadrons: List<String>): Battleplan = Battleplan(
        id = DoctrineKind.ASSAULT.planId,
        divisions = listOf(
            Division(id = "van", role = DivisionRole.VAN, squadronIds = vanSquadrons),
            Division(id = "hammer", role = DivisionRole.HAMMER, squadronIds = hammerSquadrons),
        ),
        phases = listOf(
            // Single active phase: the whole fleet advances at once — the van presses the centre while
            // the hammer flanks (on its own lane) and concentrates fire on the weakest wing. (The earlier
            // approach→commit hold left the hammer idle at spawn until contact — bad at range and it hid
            // the flank; the phase machine still supports staged multi-phase plans, this preset just
            // doesn't use one.)
            PlanPhase(id = "engage", committedRoles = listOf(DivisionRole.VAN, DivisionRole.HAMMER), advanceOn = null),
        ),
    )

    /** Build a Skirmish plan: [screenSquadrons] disperse and hold at `Far` range, never committing. */
    fun skirmish(screenSquadrons: List<String>): Battleplan = Battleplan(
        id = DoctrineKind.SKIRMISH.planId,
        divisions = listOf(
            Division(id = "screen", role = DivisionRole.SCREEN, squadronIds = screenSquadrons),
        ),
        phases = listOf(
            PlanPhase(id = "screen", committedRoles = listOf(DivisionRole.SCREEN), advanceOn = null),
        ),
    )

    /** Self-contained Assault example (convention squadron ids). */
    val ASSAULT: Battleplan = assault(
        vanSquadrons = listOf(VAN_SQUADRON),
        hammerSquadrons = listOf(HAMMER_SQUADRON),
    )

    /** Self-contained Skirmish example (convention squadron ids). */
    val SKIRMISH: Battleplan = skirmish(
        screenSquadrons = listOf("${SCREEN_SQUADRON_PREFIX}a", "${SCREEN_SQUADRON_PREFIX}b"),
    )

    /** The authored example plan for [kind]. */
    fun example(kind: DoctrineKind): Battleplan = when (kind) {
        DoctrineKind.ASSAULT -> ASSAULT
        DoctrineKind.SKIRMISH -> SKIRMISH
    }
}

/**
 * Build the [Battleplan] for [kind] bound to one side's own squadron ids in [scenario], so any
 * composition works without the scenario hard-coding a plan (used by the agency sweep and the in-game
 * test-scenario launcher). Assault splits that side's squadrons into a van (first half) and a hammer
 * (rest); Skirmish assigns them all to the dispersed screen. The split is a stable, deterministic
 * function of the authored slot order. [teamId] matches [SpawnSlotConfig.teamId] (`"player"`/`"enemy"`).
 */
fun buildBattleplan(kind: DoctrineKind, scenario: Scenario, teamId: String): Battleplan {
    val squadronIds = scenario.slots
        .asSequence()
        .filter { it.teamId == teamId }
        .mapNotNull { it.squadronId }
        .distinct()
        .toList()
    return when (kind) {
        DoctrineKind.ASSAULT -> {
            val vanCount = (squadronIds.size / 2).coerceAtLeast(1)
            BattleplanPresets.assault(vanSquadrons = squadronIds.take(vanCount), hammerSquadrons = squadronIds.drop(vanCount))
        }
        DoctrineKind.SKIRMISH -> BattleplanPresets.skirmish(squadronIds)
    }
}
