package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The L3 **battleplan** data model (Phase 4 — battleplans / doctrine layer).
 *
 * A battleplan is *authored data*: an ordered set of [Division]s (each bound to a [DivisionRole]
 * from the role library) plus a [PlanPhase] state machine. It carries no behaviour — the executor
 * (`BattleplanAdmiral`, `features/game/impl`) reads this data on a throttled decision cadence and
 * compiles it into the shipped Phase-2 squadron order surface (`Squadron.issue/engage/posture`).
 * Living in `game-core:api` (not the game `impl` `squadron` package) is deliberate: the sim-runner
 * harness, the in-game launcher, and the UI all need the plan/role/division *definitions*, while the
 * executing `Admiral` stays in `impl` — mirroring the existing [AdmiralKind] (api) / `RandomAdmiral`
 * (impl) split.
 *
 * Everything here is `@Serializable` pure data so a plan round-trips through [ScenarioJson] and a
 * headless sweep points at the *same* serialized form the game launches (R3 scenario parity, R7
 * determinism). The authored MVP plans live in [BattleplanPresets]; the plan-id registry is
 * [DoctrineKind].
 */
@Serializable
data class Battleplan(
    /** Stable, deterministic plan id (matches a [DoctrineKind.planId] for the authored plans). */
    val id: String,
    /** The divisions this plan fields, in authored order. */
    val divisions: List<Division> = emptyList(),
    /**
     * The plan's phase timeline, in authored order. Empty = a single implicit "commit everything"
     * phase. The executor walks these on its decision cadence; the terminal phase carries a null
     * [PlanPhase.advanceOn].
     */
    val phases: List<PlanPhase> = emptyList(),
)

/**
 * An L2 **division**: a named grouping of squadrons that executes one [DivisionRole]. Divisions
 * arrange *squadrons* (bound by stable [squadronIds], never index/name — slot-authoring learning),
 * not ships; named formation shapes within a squadron stay deferred.
 */
@Serializable
data class Division(
    /** Stable, deterministic division id (authored). */
    val id: String,
    /** The role whose [RoleProfile] this division executes. */
    val role: DivisionRole,
    /** Stable ids of the squadrons this division commands (see `SpawnSlotConfig.squadronId`). */
    val squadronIds: List<String> = emptyList(),
    /**
     * The opening **goal** this division pursues in the Foundation A opening-orders launch mode
     * ([AdmiralKind.OPENING_ORDERS], Unit 7). `null` for the legacy recurring-admiral path
     * ([BattleplanAdmiral]), which drives divisions from [role]/phases and ignores this field — so
     * every existing (mirror-ladder / B4) plan decodes and behaves unchanged (R7, additive/nullable).
     * A division compiled into a runtime `DivisionCommander` at `startScene` **requires** a non-null
     * goal; a `null` goal in opening-orders mode is a compilation error, not a mid-battle failure.
     */
    val goal: DivisionGoalKind? = null,
)

/**
 * The division-level **goal kind** an opening battleplan assigns to a division (Foundation A, Unit 7,
 * R2). A goal is *what the division is for*; it is distinct from its [DivisionRole] (how it fights)
 * and its [RiskPosture] (how much attrition it accepts). Compiled ONCE at `startScene` into a runtime
 * `DivisionCommander` that owns the division's tactical execution with no recurring admiral
 * coordination (R1–R3).
 *
 * Deliberately holds ONLY the two kinds the Foundation A gates exercise — further kinds wait for
 * Foundation B rather than growing this enum speculatively (slot-authoring learning). The R4
 * engage-or-preserve fallback is a goal **state** the commander enters after a goal completes or
 * becomes infeasible, NOT a goal kind, so it does not appear here.
 */
enum class DivisionGoalKind {
    /** Advance into and hold the engagement with the opposing line (Gate 1/2 line divisions). */
    ENGAGE_LINE,

    /** Swing off-axis to a flank and drive for the opposing heavy's rear (Gate 2 flank division). */
    FLANK_AND_ATTACK_REAR,
}

/**
 * The **role library** (R2b): the closed set of division roles the MVP plans assign, each bundling a
 * [RoleProfile] (movement directive + engagement policy + risk posture + default posture). The set is
 * kept deliberately small — only the roles the two MVP plans (Assault, Skirmish) actually field — per
 * the slot-authoring learning (no speculative doctrine slots before their plan lands). Line/Encircle/
 * Flank roles arrive in Phase B (Unit B1).
 *
 * A role is pure metadata; the executor maps [RoleProfile] onto the concrete Phase-2 order types
 * (`StandingOrder` / `EngagementRange` / `MovementBehaviour`) in `impl` — the api never references
 * those impl types.
 */
enum class DivisionRole(val profile: RoleProfile) {
    /** Assault plan: the fixing element — press the enemy centre at close range, aggressively. */
    VAN(
        RoleProfile(
            movement = MovementDirective.ADVANCE_CENTRE,
            engagement = EngagementPolicy.CLOSE,
            risk = RiskPosture.AGGRESSIVE,
            posture = EngagementStance.CHASE,
        ),
    ),

    /** Assault plan: the decisive element — envelop the weakest enemy wing once the van fixes it. */
    HAMMER(
        RoleProfile(
            movement = MovementDirective.ENVELOP_WEAK_WING,
            engagement = EngagementPolicy.EFFECTIVE,
            risk = RiskPosture.MEASURED,
            posture = EngagementStance.ORBIT,
        ),
    ),

    /** Skirmish plan: dispersed screen — hold at max range, kite, never commit (the clock win path). */
    SCREEN(
        RoleProfile(
            movement = MovementDirective.SCREEN_DISPERSE,
            engagement = EngagementPolicy.FAR,
            risk = RiskPosture.CAUTIOUS,
            posture = EngagementStance.ORBIT,
        ),
    ),
}

/**
 * The bundle a [DivisionRole] resolves to (R2b). Expressed in api-level terms so it carries no
 * dependency on the `impl` squadron order types; the executor maps each field onto the shipped
 * Phase-2 surface.
 */
@Serializable
data class RoleProfile(
    /** Where the division goes relative to the inter-fleet axis (→ `StandingOrder`). */
    val movement: MovementDirective,
    /** Preferred engagement range band (→ `EngagementRange`; [EngagementPolicy.FAR] needs Unit A3). */
    val engagement: EngagementPolicy,
    /** How much attrition the role tolerates before falling back (an impl-side withdraw knob). */
    val risk: RiskPosture,
    /** Movement once locked on (→ `MovementBehaviour`). */
    val posture: EngagementStance,
)

/** Movement intent of a role relative to the inter-fleet axis. Maps to `StandingOrder` in `impl`. */
enum class MovementDirective { ADVANCE_CENTRE, ENVELOP_WEAK_WING, HOLD_STATION, SCREEN_DISPERSE }

/** Preferred engagement range band. Maps to `EngagementRange` in `impl`; `FAR` is the Unit-A3 band. */
enum class EngagementPolicy { EFFECTIVE, CLOSE, FAR }

/** Attrition tolerance before a division disengages. An impl-side knob, not a Phase-2 order verb. */
enum class RiskPosture { AGGRESSIVE, MEASURED, CAUTIOUS }

/** Movement behaviour once a division is locked on. Maps to `MovementBehaviour` in `impl`. */
enum class EngagementStance { ORBIT, CHASE }

/**
 * One authored phase of a [Battleplan]. A phase names which [DivisionRole]s are *committed* (released
 * to their full role directive); roles not listed stage (hold `Ready`) until a later phase commits
 * them — this is how Assault fixes with the van before the hammer envelops. [advanceOn] is the
 * condition that ends the phase; the terminal phase carries `null`.
 */
@Serializable
data class PlanPhase(
    /** Stable, deterministic phase id (authored). */
    val id: String,
    /** Roles released to their full directive this phase; others hold at a staging order. */
    val committedRoles: List<DivisionRole> = emptyList(),
    /** The trigger that advances the plan out of this phase; `null` on the terminal phase. */
    val advanceOn: PhaseTrigger? = null,
)

/**
 * Per-side battleplan assignment for a [Scenario] (the optional doctrine block). Either side may be
 * `null` = no doctrine for that side (the shipped passive/human-commanded default). Additive and
 * nullable so a legacy `formatVersion`-2 scenario with no doctrine decodes unchanged (R7) — no
 * `formatVersion` bump.
 */
@Serializable
data class BattleplanAssignment(
    /** The plan the player side executes, or `null` for the shipped human-commanded/passive default. */
    val player: Battleplan? = null,
    /** The plan the enemy side executes, or `null`. Phase A always runs a passive enemy (`null`). */
    val enemy: Battleplan? = null,
)

/**
 * A phase-transition trigger (R2 phase state machine). A sealed hierarchy so the executor's phase
 * machine (`PlanPhaseMachine`, `impl`) can evaluate each exhaustively on the decision cadence. New
 * trigger kinds append here; polymorphic serialization is closed (no `serializersModule` needed).
 */
@Serializable
sealed interface PhaseTrigger {
    /** Advance after a fixed elapsed sim-time (ms) in the current phase. */
    @Serializable
    @SerialName("afterElapsed")
    data class AfterElapsed(val ms: Long) : PhaseTrigger

    /** Advance as soon as any of this plan's squadrons has made contact (engaged). */
    @Serializable
    @SerialName("onContact")
    data object OnContact : PhaseTrigger

    /**
     * Advance when an enemy wing has been reduced below [fraction] of its starting strength — the
     * "the wing has collapsed, commit the hammer" trigger.
     */
    @Serializable
    @SerialName("onEnemyWingCollapsed")
    data class OnEnemyWingCollapsed(val fraction: Float) : PhaseTrigger
}
