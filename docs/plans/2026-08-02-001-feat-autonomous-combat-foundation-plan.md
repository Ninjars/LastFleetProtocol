---
title: Autonomous Combat Foundation - Plan
type: feat
date: 2026-08-02
topic: autonomous-combat-foundation
artifact_contract: ce-unified-plan/v1
artifact_readiness: plan-ready
product_contract_source: ce-brainstorm
execution: code
status: complete
---

# Autonomous Combat Foundation - Plan

## Goal Capsule

- **Objective:** Establish Foundation A: autonomous ship, squadron, and division combat that is tactically coherent and readable before any player or AI admiral intervenes.
- **Product authority:** This plan owns the combat foundation and its two reference-scenario gates; Fleet Admiral agency and sophisticated inter-division choreography are surrounding work, not active scope.
- **Open blockers:** None. Exact tuning thresholds and implementation choices are deferred to planning and characterization, without reopening the product behaviour settled here.

---

## Product Contract

### Summary

Foundation A is a causal scenario ladder that co-develops a small real reference roster with the autonomous behaviours its roles require.
It progresses from a light-squadron raid on an isolated heavy into a staged condition-change battle:
two line divisions engage, then a separately ordered light division arrives on a flank and forces the
defender to alter its local tactics. It ends when divisions follow distinct opening goals, react
coherently to changing conditions without player intervention, and expose clear decision events for
future admirals.

### Problem Frame

The battleplan layer currently sits above combat behaviours and balance that do not yet support its intended meaning.
On contact, engaged squadrons drop their cluster movement target and hand movement to per-ship orbit or chase behaviour, so division path intent stops governing the engagement.
Starting doctrine formations use simple spread, depth, and authored slot-order rules rather than role, armour, range, mobility, or threat.
Fire control selects targets independently per ship without considering damage already committed by friendly salvos, leaving obvious overkill and target-saturation failures possible.

Combat pacing also violates the established reaction-time contract.
The core design targets 30–90 seconds from a ship beginning to lose a fight to being lost, while a recorded heavy baseline measured about five seconds of sustained fire from first contact to annihilation.
That makes strategic movement, preservation, reinforcement, and admiral response largely irrelevant.

Outcome tuning cannot repair these missing behaviours.
Projectile deviation has already demonstrated this distinction: it remains useful as a range-dependent weapon property, but a global deviation spike changed the Assault-versus-Skirmish matchup in opposite directions at different scales.
Foundation A therefore validates each mechanic against a specific readable behaviour before doctrine win rates are considered.

### Key Decisions

- **Fleet Admiral remains the product identity.** (session-settled: user-directed — chosen over squadron-command or traditional RTS control: autonomous intelligence should carry tactical execution rather than transferring missing competence to player micro.) Governs R1, R22.
- **Foundation A is the sole active work unit.** (session-settled: user-directed — chosen over scoping the combat foundation and admiral agency together: the autonomous substrate must be credible before the agency layer can be judged.) Governs R21, R22.
- **Use a causal scenario ladder.** (session-settled: user-directed — chosen over an integrated formation-first slice and a nonlethal-first laboratory: isolated mechanics need diagnosable gates before full-battle integration.) Governs R17–R21.
- **Use a curated real reference roster.** (session-settled: user-directed — chosen over balancing the complete current roster or using artificial fixtures: mechanics and battlefield roles must be co-designed without expanding into a full content rebalance.) Governs R16–R19.
- **A battleplan is an opening order set.** (session-settled: user-directed — chosen over a standing automated coordinator or pre-authored contingency engine: recurring inter-division coordination belongs to an admiral.) Governs R2, R4.
- **Divisions own tactical execution within an admiral-set goal.** (session-settled: user-directed — chosen over battleplan-controlled commitment timing: local paths, targets, squadron commitment, recall, and preservation should respond to each division's circumstances.) Governs R3–R7.
- **Division command decisions are deterministic and visible in Foundation A.** (session-settled: user-directed — chosen over implementing commander temperament now or reducing the response vocabulary to a single fallback: the response meanings must be proven before personality or faction bias changes their likelihood.) Governs R5–R7.
- **Lights create a soft isolation punishment for heavies.** (session-settled: user-directed — chosen over a conditionally even duel or heavy dominance: coordinated lights should eventually defeat an unsupported heavy through slow rear attrition without becoming a guaranteed hard counter in mixed formations.) Governs R14, R15, R17.

<!-- ce-section: work-relationships -->
### How This Work Fits Together

This plan owns Foundation A only.
The ordering below is the current product roadmap established in `docs/game_design.md` §9. It commits
the validation sequence, not the detailed scope of later implementation plans.

- **Foundation B — Fleet Admiral agency**
  - **Depends on** Foundation A's division goals, decision events, visible reasoning, and tactically meaningful response windows.
  - **Adds** human and AI admiral goal-setting, inter-division coordination, action/reaction, and felt-agency validation.
- **Foundation C — sophisticated doctrine choreography**
  - **Depends on** Foundation B plus the intervening mechanics/content expansion that creates multiple useful coordination tools.
  - **Adds** staged multi-division operations such as fixing one enemy force while another regroups or drawing a pursuer out of position for exploitation.
- **Commander character and faction doctrine**
  - **Depends on** the deterministic response vocabulary in this plan.
  - **May later bias** response selection by temperament, attitude to command, crew-preservation preference, or faction culture without changing response semantics.
- **Full roster and doctrine balance**
  - **Depends on** the behaviour gates in this plan.
  - **Can expand later** from the curated reference roster once the interactions being balanced are expressible and readable.

### Actors

- A1. **Team-relative observer:** represents the information available to a human or AI admiral on
  either team: complete allied command state and only externally observable enemy state. The observer
  issues no battle-time command in these gates.
- A2. **Opening battleplan:** assigns each division its initial goal, battlefield role, and risk posture, then stops coordinating the fleet.
- A3. **Division commander:** interprets one assigned goal, evaluates local opportunity and risk, manages its squadrons, and emits decisions when the goal completes or becomes infeasible.
- A4. **Squadron controller:** maintains squadron cohesion and executes division-level tactical movement, commitment, recall, and target intent.
- A5. **Ship intelligence:** pilots within squadron intent, manages physical evasion and facing, selects fire within assigned intent, and returns to formation after local manoeuvres.
- A6. **Validation observer:** may inspect omniscient deterministic telemetry after or alongside a run
  to diagnose and score it, but no ship, division, battleplan, or human/AI admiral behaviour may consume
  that privileged state.

### Authority Model

```mermaid
flowchart TB
  BP[Opening battleplan: goal, role, risk posture] --> D1[Division commander]
  BP --> D2[Division commander]
  D1 --> S1[Squadron controller]
  D1 --> S2[Squadron controller]
  D2 --> S3[Squadron controller]
  S1 --> L1[Ship intelligence]
  S1 --> L2[Ship intelligence]
  S2 --> L3[Ship intelligence]
  S3 --> L4[Ship intelligence]
  D1 --> E[Goal complete, infeasible, or command decision event]
  D2 --> E
  E --> F[Local fallback: engage opportunistically or preserve]
  E -. Future Foundation B .-> ADM[Human or AI admiral re-task]
```

There is no cross-division authority inside Foundation A.
A division may change tactics within its current goal, but it may not assign itself a new strategic goal, redistribute another division's forces, or coordinate a fleet-level scheme.

### Requirements

**Command authority and decision signals**

- R1. A Foundation A battle must continue coherently after its opening orders without battle-time input from a human or AI admiral.
- R2. The opening battleplan must assign each division an initial goal, role, and risk posture without issuing recurring inter-division coordination during the battle.
- R3. Each division must own tactical path selection, local target priority, squadron commitment, recall, regrouping, and re-formation while pursuing its assigned goal.
- R4. A division must signal when its goal is complete or infeasible, then continue with a local engage-or-preserve fallback until a future admiral re-tasks it.
- R5. While its goal remains active, a division facing a material opportunity or risk must select the
  applicable Full Commit, Regroup and Reattempt, or Take the Initiative response deterministically from
  tactical state and risk posture. When it determines that the goal is infeasible, it must enter
  Preserve and Request Reassignment. Goal completion is a separate transition into the R4 local
  fallback rather than a forced tactical response.
- R6. Take the Initiative must remain local to the assigned goal and must not create a new strategic goal or coordinate another division.
- R7. Every goal transition and structured response must update machine-readable division state and
  emit a deterministic event carrying division identity, prior and current goal state, selected
  response, reason codes, and the tactical conditions that triggered it. Player-facing cues and log
  text must derive from this event rather than forming a separate source of truth.
- R7a. Material squadron commitment, recall, target-intent, tactical-path, regrouping, and re-formation
  changes must update the division's current tactical intent and readable reason. Consequential
  transitions must remain recoverable in attributed log history, including after simultaneous events
  or the division's destruction or withdrawal.
- R7b. Information must be filtered symmetrically for human and AI admirals on either team: each
  receives full allied command state and only externally observable enemy behaviour. Omniscient
  validation telemetry must never feed simulation or admiral decisions.
- R7c. A selected response must persist until a meaningful state change or minimum commitment interval;
  deterministic hysteresis must prevent repeated switching near a decision boundary. Foundation A must
  exercise and distinguish all four responses before their selection can later be personality-weighted.

The response vocabulary has these stable semantics:

| Response | Tactical meaning | Observable effect | Completion or exit |
|---|---|---|---|
| **Full Commit** | Accept elevated risk to finish the current goal. | Commit every suitable combat-capable squadron still relevant to the goal. | Goal completes or becomes infeasible, or the risk posture's hard preservation boundary is crossed. |
| **Regroup and Reattempt** | The method failed, but the assigned goal remains feasible. | Disengage locally, recover cohesion and formation, then retry the same goal. | Re-formation makes a retry viable, or new evidence makes the goal infeasible. |
| **Preserve and Request Reassignment** | Continuing the goal is no longer justified at the assigned risk. | Withdraw to a safer posture, preserve combat strength, and keep a reassignment request pending. | A future admiral re-tasks the division; without one, it continues its preserve fallback. |
| **Take the Initiative** | A local opportunity improves pursuit of the current goal. | Change target, path, or squadron commitment within the goal's authority boundary. | The opportunity resolves or disappears, then ordinary goal pursuit resumes. |

The cue surfaces are directional; planning owns their exact placement and styling. Allied reasoning is
explicit, enemy intent is communicated only through observable behaviour and deliberate external tells,
and validation tooling may inspect the full event stream without changing either side's decisions.

```mermaid
flowchart TB
  Screen[Battle screen] --> Marker[Division-anchored decision cue]
  Screen --> Log[Battle log: division, decision, reason]
  Screen --> Detail[Selected division: goal and current response]
```

**Autonomous combat behaviour**

- R8. Reference formations must place ships and squadrons by battlefield role, armour, effective weapon range, mobility, and threat relationship rather than authored slot order alone.
- R9. Division and squadron movement intent must persist through contact, with local attacks and evasive deviations occurring inside an explainable formation envelope followed by re-formation when conditions permit.
- R10. Ships must use bounded speed and heading changes against incoming distant fire without
  abandoning formation intent or their division objective, with the magnitude and frequency constrained
  by mobility, role, and threat. Light ships are the primary acceptance case and must combine this
  active physical evasion with inherent target difficulty.
- R11. A heavy ship that cannot escape faster attackers must attempt to keep its strongest armour and usable firing arcs toward the dominant threat while denying sustained access to its rear.
- R12. Projectile accuracy must include weapon-authored, range-dependent geometric uncertainty that interacts with target size and motion; its acceptance is the resulting approach behaviour, not a doctrine win-rate target.
- R13. Fire control must respect division target intent, weapon suitability, and probabilistic expected
  damage already committed to a target. Each in-flight salvo must reserve an intended-target
  contribution discounted by hit likelihood, range, deviation, target size and motion, armour facet,
  penetration, and over-penetration; the reservation must be released when the shot misses, strikes
  elsewhere, expires, becomes irrelevant, or the target dies. Fire control must avoid obvious overkill
  without abandoning targets whose destruction remains materially uncertain.
- R14. The curated interactions must preserve the established 30–90 second losing-to-lost reaction
  window. In the condition-change gate, the primary engagement must remain unresolved long enough for
  the light division to arrive, the threatened division to recognise it, and medium squadrons to make
  an effective screening response.
- R15. Heavy fire must tend to over-penetrate light armour for limited deposited damage, while heavy front armour strongly resists light fire, side armour sustains prolonged pressure, and rear armour yields to sustained coordinated light fire.

**Reference roster and scenario gates**

- R16. Foundation A must use a curated real light, medium, and heavy reference roster whose weapon, armour, mobility, and role choices are authored to express the required interactions without balancing the full content catalogue.
- R17. The first scenario gate must pit one light squadron against one isolated heavy and validate evasive approach, heavy defensive facing, rear-arc access, slow rear attrition, and eventual light advantage without player input.
- R18. The second scenario gate must test a staged change in battlefield conditions. Each side begins
  with one primary line division containing one heavy and two medium squadrons. One side also fields a
  separately ordered light division positioned on a flank so that following its opening goal brings it
  into the engagement after the line divisions make contact. It must attempt to reach the opposing
  heavy's rear; the threatened line division must recognise the new condition and redirect suitable
  medium squadrons to screen, accepting the resulting loss of pressure in its original engagement.
- R19. Both gates must vary starting range, bearing, formation offset, and deterministic battle seed.
  The second gate must mirror which team fields the flanking division and vary flank/arrival geometry.
  The staged arrival must follow from opening placement, movement, and goal execution rather than a
  hardcoded battle timer. The qualitative behaviours must recur without prescribing one trajectory or
  winner.
- R20. The condition-change gate must be reached through diagnostic sub-gates: line engagement without
  reinforcements; light-division flank execution; defending threat recognition and screening response;
  full real-damage integration; and an opening-order contrast using equivalent initial states. Nonlethal
  or reduced-damage runs may isolate faults, but every behaviour must pass under the real reference
  combat model.
- R20a. Each gate must state its qualitative pass condition and unacceptable failure modes before
  characterization. Characterization establishes metric scale and reachability; it must not redefine
  visibly failed behaviour as acceptable.
- R20b. Geometry and seeds must be divided into a tuning corpus and locked acceptance holdout. The
  implementation and roster values freeze before a holdout run; tuning after a failure starts a new
  recorded validation round.
- R20c. Each major mechanic must record a targeted enabled-versus-baseline ablation with identical
  roster values and scenario inputs before roster tuning resumes, then pass again in the integrated
  real-combat gate.
- R20d. Mechanics affected by local formation density, especially projectile deviation and expected
  fire allocation, must also pass low- and high-density diagnostic variants.
- R21. Doctrine win-rate tuning must begin only after the behaviour gates pass.
- R22. Foundation A succeeds on autonomous coherence, legibility, and reaction time, while Foundation B owns the claim that admiral intervention is substantially impactful.

### Key Flows

- F1. **Opening orders become autonomous division action**
  - **Trigger:** A Foundation A scenario begins.
  - **Actors:** A2, A3, A4, A5
  - **Steps:** The battleplan assigns a goal, role, and risk posture; the division chooses a tactical path and manages squadron execution; ships pilot and fight within that intent.
  - **Outcome:** The fleet remains combat-capable without an active admiral, but no actor performs cross-division re-tasking.
  - **Covers R1–R4, R8–R11.**
- F2. **Light squadron raids an isolated heavy**
  - **Trigger:** A faster light squadron approaches a heavy that cannot outrun it.
  - **Actors:** A3, A4, A5
  - **Steps:** The lights combine inherent and active evasion on approach; the heavy protects its rear and maintains useful fire arcs; the lights split or reposition to gain rear access; sustained rear fire gradually defeats the unsupported heavy.
  - **Outcome:** The geometry produces an eventual light advantage with enough elapsed time and visible state for supporting ships to have intervened in a mixed battle.
  - **Covers R10–R17.**
- F3. **A flanking division changes an established engagement**
  - **Trigger:** Two evenly matched line divisions are engaged when a separately ordered light division arrives on a flank.
  - **Actors:** A2, A3, A4, A5
  - **Steps:** The opening battleplan gives each division a distinct goal; the line divisions establish
    a role-aware heavy/medium engagement; the light division follows its off-axis goal and threatens the
    opposing heavy's rear; the defending line division redirects mediums to screen, weakening its
    original pressure; every division continues to own its local execution.
  - **Outcome:** The engagement visibly changes because an independently executing division created a
    new condition and another division reacted within its existing goal, without battle-time admiral
    coordination or a prescribed trajectory.
  - **Covers R2–R15, R18–R21.**
- F4. **A division reaches a command decision**
  - **Trigger:** A division encounters a material opportunity or risk, completes its goal, loses the
    conditions that made it relevant, or judges continued execution unsafe.
  - **Actors:** A3, A1
  - **Steps:** While the goal is active, the division enters the applicable stable structured response,
    updates machine-readable intent and team-relative presentation, then completes or exits that
    response under its defined semantics. Goal completion emits its own transition; infeasibility enters
    Preserve and Request Reassignment. In either terminal goal state the division continues the R4 local
    fallback if no admiral re-tasks it.
  - **Outcome:** The decision moment is legible and future-admiral-actionable without granting the division a new strategic goal.
  - **Covers R4–R7.**

### Acceptance Examples

- AE1. **Evasive approach**
  - **Covers R10, R12, R17.**
  - **Given:** A light squadron begins outside the isolated heavy's effective engagement distance.
  - **When:** The heavy fires distant salvos during the approach.
  - **Then:** Inherent target difficulty and bounded course corrections keep most lights combat-capable while their movement remains recognisably directed at the heavy.
- AE2. **Heavy fire against lights**
  - **Covers R12, R15, R17.**
  - **Given:** A heavy weapon successfully hits a light ship.
  - **When:** The projectile defeats the light armour with a large penetration margin.
  - **Then:** Over-penetration limits deposited damage often enough that one hit is threatening without making heavy fire an efficient anti-light answer.
- AE3. **Heavy threat-facing**
  - **Covers R11, R15, R17.**
  - **Given:** Multiple lights attempt to reach different rear quarters of an isolated heavy.
  - **When:** The heavy cannot outrun them all.
  - **Then:** It chooses an explainable facing that protects its rear and preserves useful arcs, while coordinated lights can eventually force a vulnerable angle.
- AE4. **Rear attrition leaves a rescue window**
  - **Covers R14, R15, R17.**
  - **Given:** The lights establish sustained fire on the heavy's rear.
  - **When:** Rear armour begins to fail.
  - **Then:** The heavy degrades over the reaction window rather than disappearing immediately, so a nearby medium or light screen would have time to respond.
- AE5. **Formation intent survives contact**
  - **Covers R8–R10, R18.**
  - **Given:** The two primary line divisions enter weapon range.
  - **When:** Squadrons acquire targets and individual ships evade or adjust facing.
  - **Then:** Each deviation has a visible tactical reason, the division's intended geometry remains recognisable, and ships re-form when the local need ends.
- AE6. **Opening flank order produces staged arrival**
  - **Covers R2, R3, R8, R18–R20.**
  - **Given:** The light division starts off-axis with a flank/reinforcement goal while the primary divisions have line-engagement goals.
  - **When:** All divisions execute without battle-time admiral input.
  - **Then:** The primary divisions make contact first and the light division later reaches a threatening flank through its path and tactical judgement, not a hardcoded timer.
- AE7. **Coordinated fire balances over- and under-commitment**
  - **Covers R13, R18.**
  - **Given:** One target has probabilistic expected damage in flight and another suitable target is available.
  - **When:** Fire control assigns the next salvo.
  - **Then:** The salvo is redirected or withheld when the reserved expected contribution plus finishing margin is sufficient, but the target continues to receive fire when destruction remains materially uncertain. Reservations clear when their underlying shot can no longer contribute.
- AE8. **Goal becomes infeasible**
  - **Covers R4–R7.**
  - **Given:** A division's assigned position or target can no longer be reached at an acceptable risk posture.
  - **When:** The division reaches its command decision.
  - **Then:** It selects a deterministic structured response, surfaces the reason, and does not invent a new fleet-level goal.
- AE9. **No admiral remains functional but uncoordinated**
  - **Covers R1–R4, R22.**
  - **Given:** No human or AI admiral responds to division events after opening orders.
  - **When:** One division completes its goal while another is under pressure.
  - **Then:** Both continue sensible local behaviour, but neither reassigns forces or constructs a cross-division manoeuvre.
- AE10. **A line division responds to a new flanking threat**
  - **Covers R3, R8, R13, R14, R18.**
  - **Given:** The primary divisions remain engaged when the flanking light division threatens the defending heavy's rear.
  - **When:** The defending line division assesses the new threat within its existing goal and risk posture.
  - **Then:** It redirects suitable medium squadrons within the reaction window; under a pre-registered favourable screening condition this materially interrupts the rear attack, while the redirection visibly reduces pressure in the original line engagement and does not guarantee the heavy's survival.
- AE11. **Every structured response has distinct observable semantics**
  - **Covers R4–R7c.**
  - **Given:** Gate variants create the documented trigger condition for each structured response.
  - **When:** The same tactical state and seed recur.
  - **Then:** The same response recurs with its specified squadron effect, reason, stable duration, exit condition, and authority boundary; all four responses are observed before Foundation A passes.
- AE12. **Opening orders are behaviour-bearing**
  - **Covers R2, R3, R18, R20.**
  - **Given:** Equivalent deterministic initial states receive two different pre-authored division goal/role/risk sets.
  - **When:** Both battles run without further admiral input.
  - **Then:** They develop through different, explainable paths or commitments while remaining autonomously coherent; no particular winner is required.
- AE13. **Behaviour generalises beyond the tuning corpus**
  - **Covers R19–R20d.**
  - **Given:** A frozen implementation and roster have passed the visible tuning corpus and targeted ablations.
  - **When:** The locked geometry/seed holdout, mirrored-team cases, and applicable density variants run.
  - **Then:** The same qualitative behaviours recur with different concrete manoeuvres; a holdout failure begins a new recorded validation round rather than post-hoc threshold revision.
- AE14. **Battlefield behaviour remains legible without verbose explanation**
  - **Covers R7–R7b, R22.**
  - **Given:** An observer watches a recorded battle through one team's ordinary information boundary with detailed reason text initially hidden.
  - **When:** The observer identifies allied goals/responses and the broad tactical purpose of observable enemy manoeuvres before structured events are revealed.
  - **Then:** Agreement with recorded decisions clears a pre-registered planning-owned bar without requiring the observer to infer hidden enemy thresholds.
- AE15. **Information symmetry excludes omniscient behaviour**
  - **Covers R7–R7b.**
  - **Given:** The same scenario is run once with a human-facing team observer and once with an AI admiral consumer on either team.
  - **When:** Allied and enemy division states change.
  - **Then:** Both consumers receive the same team-relative state contract; only validation tooling sees both sides' privileged state, and enabling that tooling does not change the deterministic battle record.

### Success Criteria

- From either team's ordinary information boundary, an observer can identify allied division goals and
  responses plus the broad tactical purpose of visible enemy manoeuvres before detailed reason events
  are revealed; the structured event history then confirms or corrects that reading.
- The light-raid gate produces a repeatable but non-scripted story: evasive approach, heavy threat-facing, rear access, and slow isolation defeat across varied initial geometry and seeds.
- The staged condition-change gate produces a recognisable line engagement, a separately ordered flank,
  and a defender response in which mediums screening the heavy materially interrupt the light attack at
  the visible cost of pressure elsewhere; no battleplan timer dictates local commitment.
- Losing ships remain actionable within the 30–90 second reaction window often enough for recall, regrouping, screening, or future admiral support to matter.
- Distinct opening goals produce distinct, explainable behaviour, and all four structured division
  responses exhibit their documented effects, persistence, and exit conditions.
- Behaviour gates are recorded before doctrine outcome tuning, and a failed behaviour is not compensated for by weapon or plan win-rate adjustments.
- Gate behaviour survives mirrored roles and a locked seed/geometry holdout after tuning; ablations and
  density variants establish which mechanics caused the result rather than merely correlating with it.
- Foundation B can consume machine-readable division goal, response, commitment, and request events
  without having to infer state transitions from movement snapshots.

### Scope Boundaries

**Deferred for later**

- Human and AI admiral goal-setting, inter-division coordination, intervention commands, agency measurement, and their UI belong to Foundation B.
- Sophisticated multi-division plans and choreography belong to Foundation C after more mechanics and content create useful coordination tools.
- Commander temperament, alignment, attitude to command, crew-preservation bias, and faction response weighting will extend the stable response vocabulary later.
- Full-roster ship and weapon balance, additional doctrine matchups, and five-plan balance validation follow the reference interactions.
- Exact visual styling and placement of division badges, decision cues, and battle-log surfaces are deferred to planning and later polish; Foundation A owns the team-relative information they must communicate.

**Outside this product's identity**

- Per-ship control and continuous squadron-level move-and-attack micro are not substitutes for autonomous competence.
- A standing battleplan system must not perform the recurring cross-division goal-setting reserved for human or AI admirals.
- Doctrine win-rate tuning must not conceal missing or unreadable lower-layer behaviour.

### Dependencies and Assumptions

- The existing deterministic simulation, directional armour, module damage, projectile flight, turret arcs, and headless harness remain available as foundations, though their current behaviour and tuning are not acceptance authorities.
- The reference roster may intentionally replace early ad hoc ship and weapon numbers where those values prevent the required interactions.
- Existing battleplan and B4 work may provide reusable definitions, events, or control seams, but Foundation A does not preserve its active-coordinator authority model.
- Current runtime divisions are primarily authored groupings while `BattleplanAdmiral` performs recurring
  coordination; implementation planning must identify an explicit handoff that makes each division the
  owner of its tactical state without creating a second hidden admiral.
- Current `underFire` state begins at hull impact and projectiles do not expose a durable intended-target
  commitment. Pre-impact evasion and expected-damage reservation therefore require explicit,
  deterministic threat and shot-lifecycle signals rather than inference from presentation objects.
- Qualitative targets and failure modes are fixed before characterization. Characterization establishes
  scale and reachability for numeric bars; tuning uses a visible corpus, then a frozen implementation and
  roster face a locked holdout. A failed holdout begins a new documented validation round.

### Outstanding Questions

**Resolve Before Planning:** None.

**Deferred to Planning:**

- Which existing reference ships are retained, revised, or replaced to form the curated light, medium, and heavy set.
- The exact ship count and curated loadout represented by each light, medium, and heavy squadron in both gates.
- Which measurements best operationalise formation adherence, threat-facing, approach survivability, in-flight overkill, and response timing.
- The operational definition of the line division "beginning to lose" and the arrival/geometry ranges
  that create a genuine but recoverable change in condition.
- The trigger evidence, minimum commitment interval, hysteresis, and exit criteria for each structured response.
- The expected-damage estimator, finishing margin, and reservation-release lifecycle, including how
  intended targets and pre-impact threats are represented deterministically.
- Numeric acceptance bars after qualitative targets are fixed: observer sample/agreement, formation and
  facing tolerance, approach losses, screening effect, response timing, overkill, and under-commitment.
- How the battle presentation lets an observer reveal and compare structured events after the masked
  legibility pass without exposing privileged enemy state.
- How reduced/nonlethal diagnostics reuse the existing scenario harness without becoming a gameplay
  subsystem or an alternative acceptance model.

### Sources and Research

- `docs/game_design.md` — authoritative Fleet Admiral identity, decision cadence, autonomous-intelligence promise, and 30–90 second reaction-time target.
- `docs/game_design.md` §9 — authoritative Foundation A → B → mechanics/content → C validation roadmap.
- `docs/fleet_design.md` — counter relationships, armour and weapon roles, over-penetration intent, TTK bands, and speed-scaled evasion direction.
- `docs/ship.md` and `docs/weapons.md` — current movement, impact, armour, evasion, projectile, and weapon semantics.
- `docs/plans/2026-07-12-001-feat-battleplans-doctrine-plan.md` — superseded historical authority model, B4 state, and potentially reusable formation/evasion/deviation/resilience seams.
- `docs/playtest-notes/2026-07-05-headless-sim-harness-u6-baseline-agency.md` — measured heavy lethality far below the design reaction window.
- `docs/playtest-notes/2026-07-26-deviation-balance-spike.md` — deviation scale reversal and turret-arc comparison.
- `docs/playtest-notes/2026-07-29-battleplans-b3-agency-regate.md` — evidence that physical mass concentration, not focus-fire retargeting alone, changed outcomes at scale.
- `features/game/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/game/managers/GameStateManager.kt` — current engagement handoff from cluster movement to per-ship combat movement.
- `features/game/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/game/squadron/BattleplanAdmiral.kt` — current plan-phase commitment and intervention semantics.
- `features/game/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/game/ai/BasicAI.kt` and `features/game/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/game/ai/TargetSuitability.kt` — current per-ship target-selection boundary.

---

# Implementation Plan

Path aliases used throughout (repo-relative):

- `game/…` = `features/game/impl/src/commonMain/kotlin/jez/lastfleetprotocol/prototype/components/game/…`
- `game-test/…` = `features/game/impl/src/jvmTest/kotlin/jez/lastfleetprotocol/prototype/components/game/…`
- `core-api/…` = `components/game-core/api/src/commonMain/kotlin/…/gamecore/…`
- `sim/…` = `tools/sim-runner/src/jvmMain/kotlin/…`

## Overview

Foundation A lands in three phases that follow the product contract's causal scenario ladder:

1. **Phase 1 — Combat substrate and the light-raid gate.** Curated reference roster with reaction-window pacing, deterministic shot lifecycle and pre-impact threat signals, weapon-authored deviation and the over-penetration class matrix, bounded active evasion, heavy threat-facing — validated by Gate 1 (light squadron vs isolated heavy, R17).
2. **Phase 2 — Division command architecture.** A runtime division commander that receives opening orders and then owns tactical execution: role-aware formations, movement intent that survives contact, the squadron commitment/recall/screening toolkit, the four structured responses with deterministic decision events, expected-damage fire reservations, and minimal legibility surfaces.
3. **Phase 3 — Condition-change gate and validation.** Gate 2's diagnostic sub-gate ladder (R20), then the locked holdout, ablations, density variants, and the masked legibility pass that close Foundation A (R19–R22).

## Context & Research

### Relevant Code and Patterns

- `game/squadron/BattleplanAdmiral.kt` — current recurring coordinator (10s cadence, `PlanPhaseMachine`, B4 `manualIntervening` latch). Its role compilation onto the squadron order surface (`Squadron.issue/setPosture/designateFocusFire/setFlankOverride`) is the reusable seam; its recurring authority is what Foundation A retires for gate scenarios.
- `core-api/scenarios/Battleplan.kt` — `@Serializable Battleplan` → divisions → `DivisionRole` → `RoleProfile(movement, engagement, risk, posture)`. Divisions are authored data today; there is **no runtime division commander** — that is the central new component.
- `game/managers/GameStateManager.kt` — `applySquadronTick` is deliberately Kubriko-pure; the `Engaged → command Committed, push no cluster moveTo ("BasicAI owns the orbit")` branch is the exact movement-intent drop named in the Problem Frame. `startScene(slots, masterSeed, battleplans, planMode, AdmiralKind)` is the launch seam; tick order admiral → squadron → ship is the determinism contract.
- `game/ai/BasicAI.kt` (500ms retarget, per-ship orbit/chase via `Ship.moveTo`) and `game/ai/TargetSuitability.kt` (`hitChance × leadFactor × expectedDamage`, deterministic tie-breaks) — per-ship independent targeting; `expectedDamage` is the natural anchor for the reservation ledger.
- `game/combat/KineticImpactResolver.kt` — existing deviation → to-hit → ricochet → AP/HE pipeline with `AP_OVERPEN_DAMAGE_FRACTION = 0.1f`; all randomness via injected `Random`. Extend, don't replace.
- `game/combat/BattleEvents.kt` — process-wide bus (`reset()` between battles) with `PlanPhaseChanged`, `UnderFireChanged`, `EngagementChanged`, `PositionSample`; `sim/…/harness/BattleRecorder.kt` consumes it; R7 = byte-identical event digest per `(scenario, masterSeed)` with golden-digest tests (`MasterSeedDeterminismTest`).
- `game/squadron/Squadron.kt` `underFire` (`UnderFire.None/Taking`, decay machine, impact-triggered) — the pre-impact gap named in Dependencies and Assumptions.
- Roster: bundled `default_ships/*.json` + `turret_guns.json` assets via `game-core` data classes (`ShipConfig`, `CombatStats`, `ArmourStats`, `ProjectileStats`, `GunData`) and `shipdesign/ShipDesignConverter`.
- Harness: `sim/…/Main.kt` CLI (`--scenario`, `--seeds`, `--ticks`, `--out`, `--player-admiral`, `--plan/--enemy-plan`), `HeadlessBattleHarness`, versioned `summary.jsonl` + `battles/<seed>.jsonl` ("the logs are the API"); in-game `ScenarioCatalog.PICKABLE` / `PendingScenario` launcher for live viewing.
- B4 UI pattern: `game/managers/DoctrineCommandManager.kt` + `game/ui/DoctrineCommandBar.kt` — manager + StateFlow + intent dispatch; the template for legibility surfaces.

### Institutional Learnings

- `docs/solutions/best-practices/emit-explicit-domain-events-instead-of-diffing-state-2026-07-05.md` — emit named domain events at the single mutation funnel; never diff live state per tick. Governs all new telemetry (division decisions, shot lifecycle).
- `docs/solutions/best-practices/kotlin-inject-manager-singleton-scoping-2026-06-19.md` — any new manager injected at >1 site must be `@Singleton` or state silently diverges. Applies to legibility managers wired in both composition roots.
- `docs/solutions/best-practices/plan-deepening-patterns-2026-04-17.md` — sealed-state hooks + exhaustive `when` for order/state machines. Governs the division goal/response state machine.
- `docs/solutions/best-practices/slot-system-authoring-patterns-2026-05-09.md` and `physics-tuning-patterns-kubriko-ship-movement-2026-04-17.md` — formation slot authoring and movement-tuning patterns (prefer closed-form over per-tick loops).
- `docs/ai_kubriko_constraints.md` — collision `List<Collidable>` is a reused buffer valid only during the call; single-worker scheduler is what makes fixed-seed replay byte-identical.
- Playtest evidence baked into the approach: heavy TTK ≈ 5s vs the 30–90s anchor (2026-07-05); deviation reverses across scale, so it is a behaviour property, never a balance lever (2026-07-26); behavioural difference ≠ outcome difference — gates must score behaviour from events with per-seed forensics, not win rates (2026-07-29).

## Key Technical Decisions

- **Division commander is a new deterministic runtime component, not an extension of `BattleplanAdmiral`.** A `DivisionCommander` per division ticks between admiral and squadron in `applySquadronTick`'s ordering, is Kubriko-pure for unit testing, and holds the goal/response state machine. `BattleplanAdmiral`'s recurring coordination is not used in Foundation A scenarios; the opening battleplan is compiled once at `startScene` into per-division goals. Existing plan-active/B4 scenarios keep working unchanged until Foundation B reworks the admiral layer.
- **Authority boundaries are enforced by the API surface, not convention.** A `DivisionCommander` receives only: its own goal/role/risk, its own squadrons' state, and a team-relative observation of enemy behaviour. It has no reference to other divisions' commanders or goals and no accessor for enemy privileged state — the "second hidden admiral" risk (see Dependencies and Assumptions) is closed structurally.
- **All new telemetry is named domain events on `BattleEvents`, additively.** New event types (division decision, shot fired/resolved, sampled formation/facing telemetry) extend the bus and the recorder schema (version bump); metrics are computed post-hoc from JSONL per Workflow 6. R7 golden digests will re-pin at several units — each re-pin is documented in the test companion object per the established convention, and each unit's verification includes confirming determinism (same seed → same digest) after the re-pin.
- **Shot lifecycle is the shared substrate for evasion and fire reservations.** `Bullet` carries a durable intended-target/salvo identity; the resolver emits exactly one resolution event per shot (hit intended / hit other / miss / expired). Pre-impact threat is computed from live projectile geometry — observable world state, so R7b symmetry holds by construction.
- **Reservation ledger is team-local.** Expected-damage reservations use only a team's own committed fire plus observable target state; no omniscient inputs.
- **Gates score behaviour, not outcomes.** Pass conditions are pre-registered qualitative behaviours measured from the event stream (approach survivability, facing adherence, screening response timing, overkill rate), with per-seed forensics; win rates are explicitly not acceptance signals (R21).
- **Nonlethal diagnostics are a harness flag, not a gameplay subsystem.** A sim-runner damage-scale option supports R20 fault isolation; it never ships in game UI and never substitutes for real-damage passes.
- **Randomness discipline.** Every new stochastic element (evasion jink phase, deviation draws) derives its stream via `BattleSeeds.derive` with a dedicated consumer, keeping streams independent and replay byte-identical.

## Open Questions

### Resolved During Planning

- **Roster structure:** the curated reference set is three new authored designs (`reference-light`, `reference-medium`, `reference-heavy`) in the bundled ship-design assets alongside `default_ships/`, plus gate-specific `ScenarioCatalog`/sim-runner presets. Existing designs are untouched; the reference set may freely diverge from them (per Dependencies and Assumptions).
- **Initial gate compositions:** Gate 1 = one light squadron (4 lights) vs 1 isolated heavy. Gate 2 = per side one line division (1 heavy + 2 medium squadrons of 3); one side adds a light division (1 squadron of 4) off-axis. Counts are starting points, tunable during characterization without contract change.
- **Measurement approach:** all gate metrics derive from recorded events/samples in `battles/<seed>.jsonl` — formation adherence from sampled offset-vs-envelope, threat-facing from sampled facing-vs-dominant-threat bearing, approach survivability from shot-resolution + loss events, overkill from reservation/resolution deltas, response timing from decision-event timestamps vs triggering-condition timestamps.
- **Presentation of masked legibility (AE14):** reuse the recorder + in-game Test Scenarios launcher — observer watches a live/recorded run with the decision log hidden, then reveals the structured event history for comparison. No new replay subsystem.
- **Enemy armour class is observable for the estimators (maintainer-settled 2026-08-02):** the U12 expected-damage estimator and U11 threat evaluation may read enemy ship/armour class and facet layout as team-observable state (a ship's class and silhouette are externally visible). Privileged state remains internal: current module damage, goals, responses, and decision thresholds.

### Deferred to Implementation

- Exact roster numbers (armour, damage, speeds) — characterization-first inside U1/U6/U14; qualitative targets are fixed before characterization per R20a.
- Per-response trigger evidence, minimum commitment intervals, and hysteresis widths — designed in U11, tuned during Gate 2 characterization.
- The expected-damage estimator's finishing margin and discount weights — designed in U12, tuned against AE7 scenarios.
- Operational threshold for "beginning to lose" and Gate 2 arrival-geometry ranges — fixed in U14 before its characterization sweep, per R20a.
- Numeric acceptance bars (observer agreement, formation/facing tolerances, approach losses, screening effect, overkill, under-commitment) — set after characterization establishes scale, recorded in the gate reports.

## High-Level Technical Design

> *This illustrates the intended approach and is directional guidance for review, not implementation specification. The implementing agent should treat it as context, not code to reproduce.*

```mermaid
flowchart TB
  subgraph Launch [startScene]
    BP[Battleplan opening orders] -->|compiled once| DG[Per-division goal, role, risk]
  end
  subgraph Tick [deterministic tick order]
    DG --> DC[DivisionCommander: goal state machine, structured responses, threat recognition]
    DC -->|commit / recall / target intent / screen| SQ[Squadron controller: cohesion, envelope, movement intent]
    SQ --> SHIP[Ship: BasicAI fire + bounded evasion + facing]
  end
  SHIP -->|ShotFired: salvo id, intended target| LEDGER[Team fire-reservation ledger]
  LEDGER -->|suitability adjustment| SHIP
  RESOLVER[KineticImpactResolver] -->|ShotResolved: hit / other / miss / expired| LEDGER
  DC -->|DivisionDecision events| BUS[BattleEvents]
  RESOLVER --> BUS
  SQ -->|sampled formation and facing telemetry| BUS
  BUS --> REC[BattleRecorder → battles/seed.jsonl → gate metrics]
  BUS --> UI[Team-relative legibility: cue, log, division detail]
```

Threat input to evasion is live projectile geometry (observable world state); the ledger reads only its own team's fired shots. Nothing in the tick path reads the recorder or validation telemetry.

## Implementation Units

### Phase 1 — Combat substrate and the light-raid gate

- [x] **Unit 1: Curated reference roster, gate presets, and pacing baseline**

**Goal:** Author `reference-light/medium/heavy` designs expressing the fleet_design counter relationships, register Gate 1/Gate 2 scenario presets, and bring reference TTK into the 30–90s losing-to-lost window.

**Requirements:** R16; R14 substrate only — this unit clears a coarse pacing bound; the binding 30–90s verification lives in Units 6 and 14, after the combat-model changes (Units 3, 4, 12) that move realized TTK have landed

**Dependencies:** None

**Files:**
- Create: reference ship/gun design assets alongside the bundled `default_ships/` set
- Modify: `core-api/scenarios/` presets + in-game `ScenarioCatalog`; `sim/…/Main.kt` scenario registration if needed
- Test: game-core commonTest preset/serialization tests; `game-test/` pacing characterization

**Approach:** Fix qualitative pacing targets first (R20a), record the current heavy-mirror TTK baseline, then derive the three designs from `docs/fleet_design.md` bands (armour hardness ladder, effAP speed scaling, overpen two-classes-down). Volatile-detonation instant deaths (the 5s TTK cause per 2026-07-05 note) must be absent from reference heavies under peer fire.

**Execution note:** Characterization-first — baseline sweeps before value changes.

**Patterns to follow:** existing `default_ships/*.json` + `ShipDesignConverter`; `ScenarioCatalog.PICKABLE` entries.

**Test scenarios:**
- Happy path: reference designs deserialize and convert; gate presets launch headless and in the Test Scenarios menu.
- Integration: reference-mirror sweep (`--ticks 40000`, ≥50 seeds) clears a coarse sanity bound — no near-instant annihilations, peer TTK well clear of the old ~5s failure, no volatile-detonation one-shots. The binding 60–120s peer band and ≥30s losing-to-lost checks are deliberately deferred to the gate units (6, 14) because deviation, evasion, and fire reservations all move realized TTK; roster re-tuning after those mechanics is gate-unit scope, not U1 rework.
- Edge case: reference designs coexist with the default roster without altering any existing preset's R7 digest.

**Verification:** Baseline report (playtest-note) records pre/post TTK distributions; existing golden digests unchanged.

- [x] **Unit 2: Deterministic shot lifecycle and pre-impact threat signal**

**Goal:** Every projectile carries durable intent (firing ship, salvo id, intended target, launch geometry) and emits exactly one resolution event; ships gain a deterministic pre-impact incoming-threat evaluation.

**Requirements:** Substrate for R10, R13 (per Dependencies and Assumptions: explicit shot-lifecycle signals, not presentation inference)

**Dependencies:** None (parallel with Unit 1)

**Files:**
- Modify: `game/actors/Bullet.kt`, `game/combat/KineticImpactResolver.kt`, `game/combat/BattleEvents.kt`, `sim/…/harness/BattleRecorder.kt` (schema bump)
- Create: `game/combat/ShotLifecycle.kt` (or equivalent) — intent + resolution model; threat evaluation helper
- Test: `game-test/combat/ShotLifecycleTests.kt`

**Approach:** Emit `ShotFired`/`ShotResolved` at the single mutation funnel (resolver), per the domain-events learning. Threat signal = closed-form evaluation of live projectile trajectories against a ship's predicted position (observable state only); expose alongside — not replacing — impact-triggered `underFire`. `ShotLifecycle` owns the deterministically ordered registry of in-flight shots (insertion order; cleared with `BattleEvents.reset()`) — threat evaluation and the U12 ledger query it, never `ActorManager` (its collision buffers are call-scoped per `docs/ai_kubriko_constraints.md`). Threat evaluation runs at a stated fixed cadence with cheap bearing/range culling, and its sweep tick-cost is measured here — three later units build on this signal. On battle termination (victory or tick budget), unresolved shots flush as `Expired` so the resolution invariant holds on truncated runs.

**Patterns to follow:** `BattleEvents` + recorder pattern; `SquadronUnderFireTests` style.

**Test scenarios:**
- Happy path: fired shot that hits intended target resolves once as `HitIntended`.
- Edge cases: hit on a different ship → `HitOther`; expiry/out-of-range → `Expired`; target dies mid-flight then shot hits wreck-position → resolves without double-emit.
- Error path: no shot may end the battle unresolved — recorder-level invariant test over a full battle.
- Edge case: battle ends (tick budget) with shots in flight → termination flush emits `Expired` for each; invariant asserted on a deliberately truncated run.
- Integration: full headless battle → every `ShotFired` pairs with exactly one `ShotResolved`; digest re-pin documented; same seed → same digest twice.

**Verification:** Lifecycle invariant holds over a 40k-tick sweep; threat signal is nonzero before first impact in an approach scenario; sweep wall-clock/tick-time delta vs pre-unit baseline recorded (threat evaluation cost budgeted before Units 4/5/12 depend on it).

- [x] **Unit 3: Weapon-authored range-dependent deviation and over-penetration class matrix**

**Goal:** Deviation becomes a per-weapon, range-dependent geometric uncertainty interacting with target size and motion; over-penetration becomes class-differential (heavy fire over-pens lights for limited deposited damage; heavy front resists light fire).

**Requirements:** R12, R15

**Dependencies:** Unit 1 (reference designs to author against)

**Files:**
- Modify: `game/combat/KineticImpactResolver.kt`, `core-api` `ProjectileStats`/`GunData`, reference gun assets
- Test: `game-test/combat/DeviationOverPenTests.kt`

**Approach:** Extend the existing deviation→to-hit pipeline with a weapon-authored range curve; keep target size/motion in the to-hit interaction. Replace the flat `AP_OVERPEN_DAMAGE_FRACTION` with a penetration-margin-based deposited-damage curve expressing fleet_design's overpen intent. Acceptance is behaviour (approach survivability, AE1/AE2), never doctrine win rates — the 2026-07-26 scale-reversal finding is the standing warning.

**Patterns to follow:** injected-`Random` discipline in `KineticImpactResolver`; `CombatRandom`.

**Test scenarios:**
- Happy path: hit probability falls with range per authored curve; small fast target at range is hit materially less often than large slow one (fixed seed, statistical assertion over N draws).
- Edge cases: point-blank ≈ authored minimum deviation; beyond max range → expiry not spurious hits.
- Error path: zero/negative curve inputs rejected at conversion time.
- Integration: heavy shell vs reference light → penetration with reduced deposited damage (AE2); light rounds vs heavy front → ricochet/absorb dominance; vs rear → sustained damage (AE4 substrate).

**Verification:** AE1/AE2 qualitative behaviours visible in a Gate 1 dry run; digest re-pin documented.

- [x] **Unit 4: Bounded active evasion**

**Goal:** Ships under pre-impact threat make bounded, mobility/role-constrained speed and heading changes without abandoning formation or objective (lights = primary case).

**Requirements:** R10

**Dependencies:** Unit 2 (threat signal)

**Files:**
- Create: `game/ai/EvasionBehaviour.kt` (pure policy)
- Modify: `game/actors/Ship.kt` or `game/ai/BasicAI.kt` steering integration; ship config for per-class evasion bounds
- Test: `game-test/ai/EvasionBehaviourTests.kt`

**Approach:** Closed-form lateral jink within an authored envelope (magnitude/frequency by mobility, role, threat level), seeded via a dedicated `BattleSeeds.Consumer` so replay stays byte-identical; decay to straight steering when threat clears. Movement target/intent is never replaced — evasion is an offset within it (physics-tuning learning: no per-tick tuning loops).

**Test scenarios:**
- Happy path: light under distant fire deviates within bounds and keeps net progress toward its movement target.
- Edge cases: no threat → zero offset; heavy under same threat → near-zero offset; threat ends → offset decays to zero.
- Integration: Gate 1 approach with evasion on vs off (same seeds) → measurably higher light survivability with recognisably directed approach (AE1); determinism: same seed → identical trajectories.

**Verification:** AE1 holds in Gate 1 dry runs; ablation hook (`evasion off`) available for U6.

- [x] **Unit 5: Heavy threat-facing and light rear-access geometry**

**Goal:** The two sides of Gate 1's geometry duel: a heavy that cannot escape keeps strongest armour and usable arcs toward the dominant threat and denies sustained rear access; attacking lights deterministically distribute bearings and seek rear-arc access rather than bunching on one quarter.

**Requirements:** R11; R17 substrate (the contract's "lights split or reposition to gain rear access" behaviour — current per-ship orbit shares one `OrbitDirection` and cannot guarantee distribution, so this is authored behaviour, not an emergent hope)

**Dependencies:** Unit 2 (threat evaluation), Unit 3 (facet damage differentials that make facing matter)

**Files:**
- Create: `game/ai/ThreatFacing.kt` (pure scoring: candidate facings × armour facets × arc coverage × threat bearings); `game/ai/AttackGeometry.kt` (squadron-level bearing distribution and rear-seeking policy)
- Modify: `game/ai/BasicAI.kt` movement integration for ships that cannot disengage; squadron orbit behaviour to consume assigned bearings
- Test: `game-test/ai/ThreatFacingTests.kt`, `game-test/ai/AttackGeometryTests.kt`

**Approach:** Facing: deterministic scoring over discretised facings with hysteresis (don't thrash between near-equal facings); emits a facing-intent reason usable by telemetry. Attack geometry: deterministic bearing assignment across squadron members relative to the target's observed facing, biased toward exposed rear quarters, re-evaluated under the same hysteresis discipline. Coordinated multi-bearing lights must be able to force a vulnerable angle eventually (AE3) — facing is a best response, not invulnerability.

**Test scenarios:**
- Happy path: single threat cluster → nose/strongest-facet toward it; rear away. Four lights vs one heavy → assigned bearings spread across quarters, biased toward the rear the current facing exposes; deterministic per seed.
- Edge cases: two opposed threat groups → stable explainable compromise, no oscillation (hysteresis test); threats faster than turn rate → rear exposure occurs; a light destroyed → bearings redistribute without thrash.
- Integration: Gate 1 — lights splitting to opposite rear quarters eventually gain rear arc (AE3), and facing choices are recoverable from telemetry.

**Verification:** AE3 behaviour (both sides) in Gate 1 dry runs; deterministic facing and bearing sequences per seed.

- [x] **Unit 6: Gate 1 — light-raid validation**

**Goal:** Pre-registered qualitative pass/fail conditions for the light-raid gate, telemetry/metrics to score them, characterization + tuning on a visible corpus, ablations, and a recorded gate report.

**Requirements:** R17, R19 (Gate 1 slice), R20a–R20d (Gate 1 slice), R14 (binding Gate 1 verification — final integrated acceptance at Units 14–15)

**Dependencies:** Units 1–5

**Files:**
- Modify: `sim/…/Main.kt` (geometry variation args if needed), `sim/…/harness/BattleRecorder.kt` (sampled formation/facing telemetry), gate preset variants
- Create: metric analysis scripts (scratch, per Workflow 6), `docs/playtest-notes/` Gate 1 report; pre-registration section appended to this plan doc before characterization
- Test: `sim` harness tests for new telemetry determinism

**Approach:** Write pass conditions and unacceptable failure modes first (R20a); they operationalise the contract's Success Criteria bullets for this gate (the repeatable non-scripted light-raid story, and the reaction window) — the same bar, not a parallel one. This gate owns the binding R14 check for the Gate 1 interaction under the post-U3/U4 combat model; roster re-tuning to reach the window is in scope here. Corpus = varied range/bearing/offset × seed band; holdout band locked and untouched until Phase 3. Ablations per R20c: deviation, evasion, facing, attack geometry each toggled vs baseline on identical inputs. Score from events with per-seed forensics (2026-07-29 learning), not aggregate win rates.

**Test scenarios:**
- Test expectation: primarily sweep-based validation; automated tests cover telemetry determinism (same seed → identical metric inputs) and metric-script correctness on a hand-built fixture battle log.

**Verification:** Gate 1 report shows evasive approach, threat-facing, rear access, slow rear attrition (inside the reaction window), and eventual light advantage recurring across the corpus without a scripted trajectory; each ablation shows its mechanic is causal.

### Phase 2 — Division command architecture

- [x] **Unit 7: Runtime division commander and opening-orders battleplan**

**Goal:** Introduce `DivisionCommander` as the runtime owner of one division's goal, compiled once from the opening battleplan; Foundation A scenarios run with no recurring admiral coordination.

**Requirements:** R1, R2, R3 (ownership seam), R4 (goal states + fallback)

**Dependencies:** Unit 1 (gate presets to run under)

**Files:**
- Create: `game/squadron/DivisionCommander.kt`; goal model additions in `core-api/scenarios/Battleplan.kt` (division goal kinds: engage-line and flank-and-attack-rear — the two the gates exercise; the R4 fallback is a goal *state*, not a kind, and further kinds wait for Foundation B rather than growing the enum speculatively)
- Modify: `game/managers/GameStateManager.kt` (`startScene` compilation + tick ordering admiral → division → squadron → ship), `core-api` `AdmiralKind`/launch seam for an opening-orders-only mode
- Test: `game-test/squadron/DivisionCommanderTests.kt`

**Approach:** Sealed goal-state machine (Active / Complete / Infeasible / Fallback) with exhaustive `when` (plan-deepening learning). The commander's constructor takes only its own division view + team-relative observation — no cross-division or enemy-privileged accessors (structural authority boundary). `BattleplanAdmiral` paths remain untouched for existing scenarios.

**Execution note:** Characterization coverage on `applySquadronTick` ordering before inserting the division tick.

**Test scenarios:**
- Happy path: opening battleplan with two divisions → each commander receives its own goal/role/risk once; no further admiral input consumed.
- Edge cases: goal complete → transitions to fallback (engage opportunistically or preserve per risk posture) and stays there absent re-tasking (AE9); division destroyed → commander deactivates cleanly.
- Error path: battleplan/division mismatch (missing squadron) fails at compilation, not mid-battle.
- Integration: full headless battle continues coherently with zero admiral ticks (R1); deterministic digest per seed.

**Verification:** AE9 scenario passes; tick-order characterization tests green before and after.

- [x] **Unit 8: Role-aware reference formations and the formation envelope**

**Goal:** Formation placement derives from battlefield role, armour, effective range, and mobility rather than authored slot order; each slot carries an explicit deviation envelope.

**Requirements:** R8

**Dependencies:** Unit 1 (reference roster attributes to place by)

**Files:**
- Modify: `core-api/scenarios/BattleplanFormation.kt`, spawn slot configs for gate presets
- Test: game-core commonTest formation tests (extend existing)

**Approach:** Pure deterministic transform (existing `BattleplanFormation` pattern): heavies anchor, mediums screen at their effective-range band, lights on mobile flanks; envelope radius by role/mobility becomes data consumed by Units 4/9. `SpawnSlotConfig` carries no ship stats today, so the transform gains a compact per-slot attribute input (class, mobility band, effective-range band) authored or derived at preset-definition time — keeping the core-api transform pure. (The alternative — resolving placement at `startScene` with loaded `ShipConfig`s — was considered and rejected to preserve the pure-function test pattern.) Keep the slot-authoring conventions from the slot-system learning.

**Test scenarios:**
- Happy path: Gate 2 line division → heavy centre, mediums in screening band, deterministic output for fixed input.
- Edge cases: single-squadron division; mixed-role squadron; mirrored team produces mirrored geometry.
- Test expectation: pure function tests only — no simulation needed.

**Verification:** Gate presets spawn in role-explainable geometry (visual check via Test Scenarios launcher + formation test suite); Gate 1 corpus spot-re-run after the formation change (cheap regression tripwire).

- [x] **Unit 9: Movement intent persists through contact**

**Goal:** Engaged squadrons keep executing division movement intent; per-ship combat manoeuvres (orbit/chase/evasion) become bounded deviations inside the formation envelope with re-formation when local need ends.

**Requirements:** R9

**Dependencies:** Units 7, 8 (division intent + envelope to persist)

**Files:**
- Modify: `game/managers/GameStateManager.kt` (`applySquadronTick` Engaged branch — the intent-drop fix), `game/squadron/` movement behaviours (`Orbit`/`Chase` envelope constraint), `game/ai/BasicAI.kt` movement handoff
- Test: `game-test/managers/MovementIntentPersistenceTests.kt`

**Approach:** Replace "Engaged → no cluster moveTo" with "cluster intent continues; combat movement is an offset within the envelope". Re-formation triggers when a ship's local engagement pressure clears. Scenarios without division intent/envelope data (legacy presets) run the same code against a neutral default envelope sized to approximate today's orbit behaviour — one code path, no fork; legacy movement will still drift, and that drift is accepted and tracked by the legacy behavioural tripwire (see System-Wide Impact), not denied. This is the highest-regression-risk unit: it changes every battle's movement.

**Execution note:** Characterization-first on current Engaged-branch behaviour; expect and document a broad digest re-pin.

**Test scenarios:**
- Happy path: squadron with a movement order that meets an enemy en route keeps net progress while ships fight (AE5 substrate).
- Edge cases: envelope-saturating threat (ship pinned) → intent yields locally without discarding division goal; intent completes mid-fight → squadron holds envelope rather than drifting.
- Integration: Gate 2 dry run — division geometry remains recognisable through contact and ships re-form after local engagements (AE5); existing gate behaviours from Phase 1 still pass (facing/evasion unaffected).

**Verification:** AE5 observable in Gate 2 dry runs; movement characterization suite green with documented intentional diffs.

- [x] **Unit 10: Division tactical toolkit — commitment, recall, regroup, target intent, screening**

**Goal:** Give `DivisionCommander` the verbs the structured responses and Gate 2 need: commit/recall squadrons, regroup-and-re-form, set division target intent, and recognise + screen a new threat within its goal.

**Requirements:** R3 (full), substrate for R5/R6 and R18's screening response

**Dependencies:** Units 7, 9

**Files:**
- Modify: `game/squadron/DivisionCommander.kt`, `game/squadron/Squadron.kt` (order surface additions where the Phase-2 surface is insufficient)
- Test: `game-test/squadron/DivisionTacticsTests.kt`

**Approach:** Threat recognition from team-observable enemy movement (e.g., a fast group with closing geometry toward the division's heavy rear) — closed-form, deterministic, hysteresis-buffered. Screening = re-tasking suitable mediums to interpose; explicitly within the current goal (R6 boundary: no new strategic goal).

**Test scenarios:**
- Happy path: flanking group detected → mediums re-tasked to screen within the reaction window; original engagement pressure measurably drops (AE10 substrate).
- Edge cases: threat evaporates → screen recalled, re-formation; no suitable mediums → best-effort response without inventing cross-division help (R6/AE9).
- Error path: simultaneous multiple threats → deterministic priority (dominant threat), no order thrash.
- Integration: recall-and-regroup round trip restores formation geometry.

**Verification:** AE10's behavioural chain reproducible in a scripted-threat harness scenario before Gate 2 integration.

- [x] **Unit 11: Structured responses, decision events, and team-relative state**

**Goal:** The four-response vocabulary (Full Commit / Regroup and Reattempt / Preserve and Request Reassignment / Take the Initiative) selected deterministically with hysteresis and minimum commitment intervals, emitting machine-readable decision events, with a team-relative observation contract.

**Requirements:** R4, R5, R6, R7, R7a, R7b, R7c

**Dependencies:** Units 7, 10

**Files:**
- Create: response state machine inside `game/squadron/DivisionCommander.kt` (or sibling file); `core-api` contracts: division state snapshot, decision event payload (division id, prior/current goal state, response, reason codes, triggering conditions), team-relative observer interface
- Modify: `game/combat/BattleEvents.kt` (+`DivisionDecision`), `sim/…/harness/BattleRecorder.kt` (schema bump)
- Test: `game-test/squadron/StructuredResponseTests.kt`

**Approach:** Selection is a pure function of tactical state + risk posture (contract's response table is the spec). Persistence: response holds until exit condition or material state change; hysteresis prevents boundary flapping (R7c). Team filtering lives in the observer contract: allied = full command state, enemy = externally observable behaviour only; the recorder alone sees both (A6). Player-facing cues/log must consume the event, never a parallel state read (R7).

**Test scenarios:**
- Happy path: each response's documented trigger produces that response with its squadron effect, reason codes, and exit (four cases — AE11).
- Edge cases: state oscillating near a trigger boundary → single response held through minimum interval (R7c); goal completes during an active response → completion transition, not a fifth response (R5); simultaneous decision events remain individually recoverable in the log (R7a); division destroyed mid-response → terminal event emitted (R7a).
- Error path: unknown/unreachable state combinations impossible by sealed-type construction (exhaustive `when` compile check).
- Integration: same tactical state + seed → identical response sequence (AE11 determinism); recorder run with and without a team observer attached → identical digest (AE15).

**Verification:** All four responses observed across gate variants; AE15's observer-neutrality holds.

- [x] **Unit 12: Expected-damage fire reservations**

**Goal:** Fire control respects division target intent and in-flight committed damage: salvos reserve a discounted expected contribution against their intended target, released on resolution, avoiding overkill without abandoning uncertain kills.

**Requirements:** R13

**Dependencies:** Unit 2 (shot lifecycle), Unit 7 (division target intent)

**Files:**
- Create: `game/combat/FireReservationLedger.kt` (per-team, deterministic)
- Modify: `game/ai/TargetSuitability.kt` (reservation-aware expected-damage term), `game/ai/BasicAI.kt` (consult ledger at retarget cadence)
- Test: `game-test/combat/FireReservationTests.kt`

**Approach:** Reservation = expected deposited damage discounted by hit likelihood (range, deviation curve, target size/motion) and armour interaction (facet, pen, over-pen) — reusing Unit 3's models so the estimator and the resolver share assumptions. Finishing margin keeps fire on targets whose destruction is materially uncertain (AE7's two-sided condition). Ledger updates only from `ShotFired`/`ShotResolved` events at the mutation funnel. Retargeting needs the same anti-thrash discipline R7c gives division responses: per-ship target stickiness (switching requires a suitability margin over the incumbent target), otherwise near-simultaneous 500ms retarget evaluations herd off and back onto a dying target at cadence.

**Test scenarios:**
- Happy path: target with sufficient reserved damage + margin → next salvo redirects to the alternative target; insufficient → fire continues (both AE7 branches).
- Edge cases: reservation released on miss/hit-other/expiry/target-death and suitability recovers; sole-target case → never withholds fire; low hit-chance spam does not starve a target (discounting works).
- Error path: ledger leak invariant — after every shot resolves, reservations sum to zero.
- Edge case: near-dead target with reservations resolving continuously → no allocation flicker; target-switches per ship per minute stays under a stated bound (oscillation metric).
- Integration: Gate 2 line engagement with ledger on vs off (same seeds) → overkill metric (post-death damage on dying ships) drops without under-commitment (targets left alive at high reserved counts); determinism preserved.

**Verification:** AE7 harness scenarios pass; overkill ablation recorded for U15; Gate 1 corpus re-run passes under the ledger (rear-attrition pacing intact — the ledger redistributes exactly the fire Gate 1's slow-attrition story depends on).

- [x] **Unit 13: Minimal legibility surfaces**

**Goal:** Division-anchored decision cue, battle log of division decisions, and selected-division goal/response detail — all derived from `DivisionDecision` events through the team-relative contract.

**Requirements:** R7 (presentation clause), directional cue surfaces from the contract; substrate for AE14

**Dependencies:** Unit 11

**Files:**
- Create: `game/managers/DivisionStatusManager.kt` (`@Singleton` — DI learning), `game/ui/` battle log + division detail composables
- Modify: `:components:design` `strings.xml` + `LFRes.kt` (all user-visible text), game screen wiring in `features/game`
- Test: `game-test/managers/DivisionStatusManagerTests.kt` (event → UI-state mapping)

**Approach:** Mirror the `DoctrineCommandManager`/`DoctrineCommandBar` pattern (manager + StateFlow + intent). Log supports hiding/revealing reason text (the AE14 masked-review affordance). Enemy divisions surface observable behaviour only. Exact styling/placement stays deferred per Scope Boundaries.

**Test scenarios:**
- Happy path: `DivisionDecision` event → log entry + cue state for allied division; reason text present.
- Edge cases: enemy division decision → no reasoning exposed, only observable-state change; rapid event burst → log preserves order and attribution (R7a); mask toggle hides/reveals without re-reading simulation state.
- Test expectation for composables: none — layout verified via the Test Scenarios launcher; logic lives in the tested manager.

**Verification:** Watching a gate battle live, an observer can follow allied goals/responses from the surfaces alone (informal pre-check for AE14).

### Phase 3 — Condition-change gate and validation

- [x] **Unit 14: Gate 2 — staged condition-change ladder**

**Goal:** Implement and run Gate 2's diagnostic sub-gates: line engagement without reinforcement; light-division flank execution; threat recognition + screening; full real-damage integration; opening-order contrast — with pre-registered pass conditions.

**Requirements:** R18, R19 (Gate 2 slice), R20, R20a, R20d substrate, R14 (integrated verification under the full combat model)

**Dependencies:** Units 6–13

**Files:**
- Create: Gate 2 preset variants (sub-gate configurations, mirrored teams, flank geometry ranges), damage-scale diagnostic flag in `sim/…/Main.kt` (harness-only), metric scripts, `docs/playtest-notes/` Gate 2 report
- Modify: recorder telemetry as needed for screening/arrival metrics
- Test: `sim` harness test for the damage-scale flag's diagnostic-only isolation (flag off ⇒ digests unchanged)

**Approach:** Fix the operational definition of "beginning to lose" and arrival-geometry ranges before characterization (R20a). Sub-gate pass conditions operationalise the contract's Success Criteria bullets for this gate (recognisable line engagement, separately ordered flank, screening at visible cost) — the same bar, not a parallel one. Sub-gates run in order; nonlethal/reduced-damage variants may isolate faults but every behaviour must re-pass under real damage (R20). Arrival must emerge from opening placement + goal execution — assert no timer-shaped triggers by construction and by arrival-time variance across geometry.

**Test scenarios:**
- Test expectation: sweep-based; automated tests cover the diagnostic flag isolation and metric-script fixtures.

**Verification:** Gate 2 report shows AE6, AE10, AE12 behaviours recurring across the corpus: staged arrival from goal execution, defender screening within the reaction window at visible cost, and behaviour-bearing opening orders (contrasted goal sets diverge explainably).

- [x] **Unit 15: Holdout, ablations, density variants, masked legibility, and Foundation A sign-off**

**Goal:** Freeze implementation + roster; run the locked geometry/seed holdout with mirrored teams and density variants; complete per-mechanic ablations; run the masked legibility pass; record the validation round and update the roadmap docs.

**Requirements:** R19, R20b, R20c, R20d, R22, AE13, AE14, AE15. (R21 is not a deliverable here — completing this unit satisfies R21's precondition; doctrine win-rate tuning itself stays outside Foundation A.)

**Dependencies:** Units 6, 14 (both gates passing their tuning corpora)

**Files:**
- Create: holdout definition (locked seed/geometry manifest committed before tuning ends), validation-round report in `docs/playtest-notes/`, legibility-pass protocol + results
- Modify: `docs/game_design.md` §9 checkpoint, this plan's checkboxes/frontmatter on completion
- Test: none new — this unit executes the recorded validation protocol

**Approach:** Holdout runs only against the frozen build; any failure starts a new documented round (no post-hoc threshold moves — R20b/AE13). A failed holdout retires into the tuning corpus, and the next round commits a freshly drawn, previously unused seed/geometry manifest — re-running the same holdout after tuning against its forensics would quietly turn it into a second tuning set. Ablations: deviation, evasion, facing, attack geometry, intent persistence, reservations — each enabled-vs-baseline on identical inputs (R20c); interpret them as necessity evidence (the mechanic matters under this tuning), not sufficiency proof. Density variants for deviation + reservations (R20d). Masked legibility: observer scores allied goals/responses + enemy tactical purpose from one team's boundary before reveal, against the pre-registered agreement bar (AE14) — this needs at least one observer without author knowledge of the thresholds, or failing that a time-decay control (score weeks-old recordings of the team not focused on during tuning), with the limitation recorded in the report; the author scoring fresh runs validates recall, not legibility.

**Test scenarios:**
- Test expectation: none — validation execution unit; all assertions live in the recorded protocol and reports.

**Verification:** All Success Criteria items checked against recorded evidence; Foundation A declared done in `docs/game_design.md` §9 — which unblocks doctrine win-rate tuning per R21 (a consequence of completion, not a deliverable of this unit).

## System-Wide Impact

- **Interaction graph:** `BattleEvents` gains several event types consumed by recorder, new UI managers, and metric scripts; both composition roots (`:composeApp` and `:tools:sim-runner`) must wire new managers/contracts (singleton-scoping learning applies). `AdmiralKind`/launch seam grows an opening-orders mode consumed by the launcher and CLI.
- **Determinism/digest:** Units 2, 3, 4, 5, 7, 9, 11, 12 each intentionally change the event stream → documented R7 golden-digest re-pins per the U6-test convention. Same-seed byte-identity is re-verified at every re-pin.
- **Error propagation:** battleplan/roster misconfiguration fails at `startScene` compilation, never mid-battle; shot-lifecycle and reservation invariants are recorder-checkable (unresolved shots, leaked reservations).
- **State lifecycle risks:** `BattleEvents.reset()` between battles must also reset the reservation ledger and division commanders — sweep harness reuses processes; add to harness tests.
- **API surface parity:** existing plan-static/plan-active/B4 scenarios and their presets remain functional and digest-repinned but are not acceptance authorities; Foundation B later reconciles `BattleplanAdmiral` with the division layer.
- **Integration coverage:** cross-layer proofs live in the headless sweeps (Workflow 6) — unit tests alone cannot prove gate behaviours; that is by design in the gate units.
- **Unchanged invariants:** ship/weapon JSON schema stays backward-compatible (additive fields only); existing presets and the B4 Concentrate verb remain functional and launchable. Their *behaviour* is deliberately not frozen — Units 3 and 9 change shared systems (resolver over-pen curve, engaged-movement) for every scenario, and digest re-pins absorb that by design, so "unchanged behaviour" would be unverifiable if claimed. Instead, one designated legacy preset records behavioural metrics (TTK distribution, winner split over a small seed band) compared pre/post each re-pin — a tripwire that makes unintended drift visible even though byte-identity is not preserved.

## Risks & Dependencies

| Risk | Mitigation |
|------|------------|
| Pacing rework (U1/U3) invalidates all prior balance intuition | Accepted by contract — current tuning is explicitly not an acceptance authority; reference roster is isolated from the default roster |
| U9 intent-persistence changes every battle's movement (widest regression surface) | Characterization-first; Phase 1 gate re-run after Phase 2 movement changes; documented digest re-pin |
| Division layer becomes a second hidden admiral | Structural: commander API exposes no cross-division or enemy-privileged accessors; AE9 tests the boundary |
| Behavioural change without outcome change masks a broken mechanic (or vice versa) | Gates score behaviour from events with per-seed forensics; ablations (R20c) establish causality |
| Deviation/reservation effects reverse across density (2026-07-26 precedent) | R20d density variants are mandatory before sign-off |
| Event volume bloats recorder output at 40k ticks | Sampled telemetry (existing `PositionSample` pattern) for continuous signals; discrete events only at decisions/resolutions |
| Hysteresis/commitment tuning makes responses feel scripted or inert | AE11/AE12 require all four responses observed and opening-order contrast to diverge; thresholds tuned on corpus, verified on holdout |
| Digest re-pin fatigue hides a real determinism or behaviour regression | Every re-pin paired with a same-seed-twice byte-identity check in the same commit, plus the legacy-preset behavioural tripwire (System-Wide Impact) |

## Documentation / Operational Notes

- Each gate/characterization round produces a `docs/playtest-notes/` report (existing convention).
- `docs/game_design.md` §9 checkpoint updated at Foundation A completion; `docs/ai_workflows.md` Workflow 6 gains the gate-sweep invocations.
- Plan checkboxes updated per completed unit; one commit per unit (repo convention).
