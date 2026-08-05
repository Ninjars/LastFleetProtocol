package jez.lastfleetprotocol.prototype.components.gamecore.scenarios

/**
 * Which admiral policy drives a side, as a coarse selector passed to
 * `GameStateManager.startScene`. Kept as an enum (not constructed admirals) so admiral
 * seeding stays centralised in `startScene`, consistent with how the enemy admiral is
 * seeded from the master seed.
 *
 * Lives in `game-core:api` (not the game `impl` `squadron` package) because it is a *launch
 * contract* shared by three callers: the headless harness CLI (`--player-admiral` /
 * `--enemy-admiral`), the in-game scenario launcher (which can only see `api` types), and
 * `startScene` itself. `impl` maps each value to its concrete `Admiral`.
 *
 * - [PASSIVE] — the no-op admiral; the shipped player-side default, the agency-delta floor.
 * - [RANDOM]  — an aggression-weighted random admiral, seeded from the master seed so a player
 *   admiral is decorrelated from the enemy one; the "any input beats none?" reference.
 * - [SCRIPTED] — a deterministic geometry-reading heuristic, the "does *smart* input beat
 *   random?" probe.
 * - [OPENING_ORDERS] — Foundation A (Unit 7): the side's assigned [Battleplan] is compiled ONCE at
 *   `startScene` into per-division runtime `DivisionCommander`s, then **no recurring admiral runs**
 *   (the side's `Admiral` seam is left inert). Each division owns its own tactical execution from its
 *   opening goal/role/risk (R1–R4). Requires an assigned battleplan for that side; distinct from the
 *   recurring [BattleplanAdmiral] path a plan takes under the other kinds.
 */
enum class AdmiralKind { PASSIVE, RANDOM, SCRIPTED, OPENING_ORDERS }
