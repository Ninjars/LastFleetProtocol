package jez.lastfleetprotocol.tools.simrunner

import jez.lastfleetprotocol.prototype.components.game.combat.BattleClockConfig
import jez.lastfleetprotocol.prototype.components.game.combat.BattleEvents
import jez.lastfleetprotocol.prototype.components.game.harness.BattleOutcome
import jez.lastfleetprotocol.prototype.components.game.harness.BattleRecorder
import jez.lastfleetprotocol.prototype.components.game.harness.PlayerPolicy
import jez.lastfleetprotocol.prototype.components.game.harness.buildEnemyBattleplan
import jez.lastfleetprotocol.prototype.components.game.harness.buildPlayerBattleplan
import jez.lastfleetprotocol.prototype.components.game.harness.classifyBattleOutcome
import jez.lastfleetprotocol.prototype.components.game.harness.HeadlessBattleHarness
import jez.lastfleetprotocol.prototype.components.game.managers.Phase2AblationConfig
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.AdmiralKind
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.Battleplan
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.DoctrineKind
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.Scenario
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.ScenarioJson
import jez.lastfleetprotocol.prototype.components.gamecore.scenarios.ScenarioPresets
import java.io.File
import java.io.OutputStream
import java.io.PrintStream
import kotlin.system.exitProcess

/**
 * U5 — the batch runner CLI. One command turns `scenario(s) × seed range × tick budget` into an
 * output directory of machine-readable logs (R5): a per-battle JSONL event stream plus one
 * `summary.jsonl` row per battle, so a 200-battle sweep is analyzable without opening 200 logs (R4).
 *
 * Sequential v1 (Scope Boundaries): battles run one after another on a single Kubriko instance each
 * (torn down between battles). At ≥50× real time a 100-battle sweep is minutes, not hours; in-process
 * parallelism (Open-Q [U5]) is deferred until sequential is shown to miss the R1 budget.
 *
 * Deterministic by construction: each battle is `HeadlessBattleHarness.run(scenario, seed)`, whose
 * `(scenario, seed) → byte-identical JSONL` guarantee is proven by the harness's own test suite. So
 * re-running the CLI with the same args reproduces the same output directory byte-for-byte.
 *
 * ```
 * ./gradlew :tools:sim-runner:run --args="--scenario demo-9v9 --seeds 0..99"
 * ./gradlew :tools:sim-runner:run --args="--scenario battles/mine.json --seeds 0x5EED,0xBEEF --ticks 16000 --out runs/x"
 * ```
 */
private const val DEFAULT_TICKS = 12_000
private const val DEFAULT_OUT = "sim-out"

/** Draw-band half-width for the R20 battle clock in a gate sweep. **Tunable** (A4/A6). */
private const val DEFAULT_DRAW_BAND = 0.1f

private fun usage(): String = buildString {
    appendLine("sim-runner — headless AI-vs-AI battle batch runner")
    appendLine()
    appendLine("Usage: --scenario <name|path> [--scenario ...] --seeds <spec> [--ticks N] [--out DIR]")
    appendLine()
    appendLine("  --scenario  A built-in preset name (${ScenarioPresets.ALL.joinToString(", ") { it.name }})")
    appendLine("              or a path to a scenario JSON file (the game's own format). Repeatable.")
    appendLine("  --seeds     Master seeds. Comma-separated tokens, each a single value or an")
    appendLine("              inclusive A..B range. Decimal or 0x-hex. e.g. 0..99  |  1,2,3  |  0..49,0x5EED")
    appendLine("  --ticks     Tick budget per battle (default $DEFAULT_TICKS ≈ ${DEFAULT_TICKS * HeadlessBattleHarness.TICK_MS / 1000}s sim).")
    appendLine("  --out       Output directory (default '$DEFAULT_OUT'). One scenario → flat; many → per-scenario subdir.")
    appendLine("  --player-admiral  Who commands the PLAYER side (agency lever):")
    appendLine("              passive (default), random, scripted — legacy probes (enemy = RandomAdmiral); or")
    appendLine("              plan-static / plan-active — the battleplan agency rungs (require --plan). In a")
    appendLine("              --plan sweep the enemy runs PASSIVE and the R20 battle clock is on for all rungs.")
    appendLine("  --plan      Player battleplan (${DoctrineKind.entries.joinToString(", ") { it.planId }}).")
    appendLine("              Bound to each scenario's own player squadron ids. Turns on the 3-control-rung")
    appendLine("              gate mode (passive/plan-static/plan-active vs a passive enemy, fixed clock).")
    appendLine("  --enemy-plan  Enemy battleplan (same names). Makes the enemy execute a plan too (faithfully)")
    appendLine("              instead of staying passive — for a doctrine head-to-head (e.g. --plan assault")
    appendLine("              --enemy-plan skirmish). Also turns on gate mode (fixed clock).")
    appendLine("  --enemy-admiral  Override who commands the ENEMY side (passive|random|scripted). Default:")
    appendLine("              passive in --plan gate mode, random otherwise. Use 'passive' for the")
    appendLine("              Foundation-A behaviour gates (autonomous BasicAI, no order-issuing admiral).")
    appendLine("  --opening-orders  Foundation-A Gate 2 mode: drive BOTH sides from the scenario's own")
    appendLine("              embedded opening battleplan under OPENING_ORDERS (division goals compiled once")
    appendLine("              at startScene; flank arrival + defender screening emerge from goal execution,")
    appendLine("              no recurring admiral). Requires a scenario that carries a battleplans block")
    appendLine("              (the ref-gate2-* presets). Incompatible with --plan/--player-admiral.")
    appendLine("  --damage-scale  HARNESS-ONLY R20 diagnostic: multiply deposited damage by this factor")
    appendLine("              (default 1.0 = off = byte-identical). Reduce (<1) to keep the primary")
    appendLine("              engagement unresolved while isolating a fault; NEVER a substitute for a")
    appendLine("              real-damage (1.0) pass. Restored to 1.0 after the sweep.")
    appendLine("  --ablate    U6 (R20c) mechanic ablation, repeatable: ${Ablation.entries.joinToString("|") { it.cliToken }}.")
    appendLine("              Disables that one mechanic for the whole sweep (others stay ON); config is")
    appendLine("              restored after. Also honours env vars LFP_ABLATE_<MECHANIC>=0. Default: none.")
    appendLine("  --help      This message.")
    appendLine()
    appendLine("Output: <out>[/<scenario>]/summary.jsonl  +  <out>[/<scenario>]/battles/<seed>.jsonl")
}

/**
 * U6 (R20c) autonomous-combat mechanic ablations. Each flips exactly one [Phase2AblationConfig]
 * runtime toggle OFF for the whole sweep so a mechanic's causal contribution can be isolated on
 * identical `(scenario, seeds)` inputs. Defaults (no `--ablate`) leave every toggle at its shipped
 * baseline, so a plain run is byte-identical.
 */
private enum class Ablation(val cliToken: String, val apply: (Boolean) -> Unit) {
    EVASION("evasion", { Phase2AblationConfig.EVASION_ENABLED = it }),
    THREAT_FACING("threat-facing", { Phase2AblationConfig.THREAT_FACING_ENABLED = it }),
    ATTACK_GEOMETRY("attack-geometry", { Phase2AblationConfig.ATTACK_GEOMETRY_ENABLED = it }),
    DEVIATION("deviation", { Phase2AblationConfig.DEVIATION_ENABLED = it }),
    RESERVATIONS("reservations", { Phase2AblationConfig.RESERVATIONS_ENABLED = it });

    companion object {
        fun fromToken(raw: String): Ablation? =
            entries.firstOrNull { it.cliToken.equals(raw.trim(), ignoreCase = true) }

        /** Env-var fallback: `LFP_ABLATE_EVASION=0` (or false/off/no) disables that mechanic. */
        fun fromEnv(): Set<Ablation> = entries.filterTo(mutableSetOf()) { a ->
            val v = System.getenv("LFP_ABLATE_${a.name}")?.trim()?.lowercase()
            v == "0" || v == "false" || v == "off" || v == "no"
        }
    }
}

/** Set every mechanic ON except those in [off]; call with an empty set to restore the baseline. */
private fun applyAblations(off: Set<Ablation>) {
    for (a in Ablation.entries) a.apply(a !in off)
}

fun main(rawArgs: Array<String>) {
    val args = try {
        parseArgs(rawArgs)
    } catch (e: IllegalArgumentException) {
        System.err.println("error: ${e.message}\n")
        System.err.println(usage())
        exitProcess(2)
    }
    if (args.help) {
        println(usage())
        return
    }

    val scenarios = args.scenarioTokens.map(::resolveScenario)
    val seeds = args.seeds
    val perScenarioDir = scenarios.size > 1
    val out = File(args.out)

    // Gate mode (--plan): enemy passive, R20 battle clock ON for every rung (fixed cap across scales,
    // R19c), player policy is a gate rung. Legacy mode: enemy RandomAdmiral, no clock. An explicit
    // --enemy-admiral overrides either default (Foundation-A behaviour gates pass 'passive').
    val enemyAdmiral = args.enemyAdmiralOverride
        ?: if (args.gateMode) AdmiralKind.PASSIVE else AdmiralKind.RANDOM

    // U6 (R20c): apply mechanic ablations for the whole sweep, restore the baseline in `finally`.
    applyAblations(args.ablations)
    // U14 (R20): harness-only damage-scale diagnostic for the whole sweep; restored to 1.0f at the end.
    if (args.damageScale > 0f) Phase2AblationConfig.DAMAGE_SCALE = args.damageScale
    val battleClock = if (args.gateMode) {
        BattleClockConfig(capMs = args.ticks.toLong() * HeadlessBattleHarness.TICK_MS, drawBandFraction = DEFAULT_DRAW_BAND)
    } else {
        null
    }

    println(
        "sim-runner: ${scenarios.size} scenario(s) × ${seeds.size} seed(s) = " +
            "${scenarios.size * seeds.size} battle(s), ticks=${args.ticks}, " +
            "player-admiral=${args.policy.cliToken}" +
            (args.plan?.let { ", plan=${it.planId}" } ?: "") +
            (args.enemyPlan?.let { ", enemy-plan=${it.planId}" } ?: "") +
            ", enemy-admiral=${enemyAdmiral.name.lowercase()}" +
            (if (args.ablations.isNotEmpty()) ", ablate=${args.ablations.joinToString("+") { it.cliToken }}" else "") +
            (if (args.gateMode) " (gate mode: clock on)" else "") +
            ", out=${out.path}",
    )

    val runStart = System.nanoTime()
    val speedups = mutableListOf<Double>()
    var totalImpacts = 0L
    var totalPenetrations = 0L
    val outcomeTally = LinkedHashMap<BattleOutcome, Int>()
    var battleIndex = 0
    val totalBattles = scenarios.size * seeds.size

    for (scenario in scenarios) {
        val scenarioOut = if (perScenarioDir) File(out, scenario.name) else out
        val battlesDir = File(scenarioOut, "battles").apply { mkdirs() }
        val summaryFile = File(scenarioOut, "summary.jsonl")
        // Fresh summary per run so re-running the same args reproduces the file byte-for-byte.
        summaryFile.writeText("")

        // The per-side plans + admiral kinds for this scenario. In --opening-orders (Gate 2) mode both
        // sides run OPENING_ORDERS off the scenario's *own* embedded battleplan (division goals); else
        // the legacy plan-rung / passive wiring applies.
        val playerBattleplan: Battleplan?
        val enemyBattleplan: Battleplan?
        val playerAdmiralKind: AdmiralKind
        val enemyAdmiralKind: AdmiralKind
        if (args.openingOrders) {
            val bp = scenario.battleplans
                ?: error("--opening-orders requires scenario '${scenario.name}' to carry a battleplans block (use a ref-gate2-* preset)")
            playerBattleplan = bp.player
            enemyBattleplan = bp.enemy
            playerAdmiralKind = if (bp.player != null) AdmiralKind.OPENING_ORDERS else AdmiralKind.PASSIVE
            enemyAdmiralKind = if (bp.enemy != null) AdmiralKind.OPENING_ORDERS else AdmiralKind.PASSIVE
        } else {
            // The player's plan (only on a plan rung); the enemy's plan (head-to-head) else passive.
            playerBattleplan = args.plan?.takeIf { args.policy.isPlan }?.let { buildPlayerBattleplan(it, scenario) }
            enemyBattleplan = args.enemyPlan?.let { buildEnemyBattleplan(it, scenario) }
            playerAdmiralKind = args.policy.admiralKind
            enemyAdmiralKind = enemyAdmiral
        }
        val policyToken = if (args.openingOrders) "opening-orders" else args.policy.cliToken

        for (seed in seeds) {
            battleIndex++
            val recorder = BattleRecorder(scenario.name, seed, playerPolicy = policyToken)
            val wallStart = System.nanoTime()
            // Each battle stands up and tears down its own Kubriko instance (harness owns lifecycle).
            // BattleEvents is a process-wide bus; reset between battles so no subscriber leaks across.
            // The sim narrates combat to stdout; mute it during the (blocking, sequential) run so the
            // batch's own progress lines stay readable — the JSONL is the artifact, not the chatter.
            val outcome = quietly {
                HeadlessBattleHarness.run(
                    scenario, args.ticks, masterSeed = seed, recorder = recorder,
                    playerAdmiral = playerAdmiralKind,
                    enemyAdmiral = enemyAdmiralKind,
                    playerBattleplan = playerBattleplan,
                    playerPlanMode = args.policy.planMode,
                    enemyBattleplan = enemyBattleplan,
                    battleClock = battleClock,
                )
            }
            BattleEvents.reset()
            val wallMs = (System.nanoTime() - wallStart) / 1_000_000.0

            File(battlesDir, "$seed.jsonl").writeText(recorder.eventsJsonl())
            summaryFile.appendText(recorder.summaryLine() + "\n")

            speedups += outcome.speedup
            totalImpacts += outcome.impacts
            totalPenetrations += outcome.penetrations
            val battleOutcome = classifyBattleOutcome(outcome.result, outcome.playerSurvivors, outcome.enemySurvivors)
            outcomeTally.merge(battleOutcome, 1, Int::plus)

            println(
                "  [%3d/%3d] %-16s seed=%-6s %-11s ticks=%5d impacts=%4d wall=%6.0fms %6.1f×"
                    .format(
                        battleIndex, totalBattles, scenario.name, seed,
                        battleOutcome.name,
                        outcome.ticks, outcome.impacts, wallMs, outcome.speedup,
                    ),
            )
        }
        println("  → ${scenarioOut.path}/summary.jsonl (${seeds.size} rows)")
    }

    val runWallSec = (System.nanoTime() - runStart) / 1_000_000_000.0
    val sortedSpeedups = speedups.sorted()
    val medianSpeedup = if (sortedSpeedups.isEmpty()) 0.0 else sortedSpeedups[sortedSpeedups.size / 2]
    println()
    println("done: $totalBattles battle(s) in %.1fs (%.2fs/battle)".format(runWallSec, runWallSec / totalBattles))
    // Outcome breakdown (player-relative). DRAW = mutual annihilation (the sim scores it DEFEAT; the
    // harness reclassifies both-sides-empty as a draw so symmetric AI-vs-AI win rates aren't misleading).
    val outcomeLine = BattleOutcome.entries
        .filter { outcomeTally[it] != null }
        .joinToString("  ") { "${it.name.lowercase()}=${outcomeTally[it]}" }
    println("  outcomes:       $outcomeLine")
    println("  speedup:        min=%.1f× median=%.1f× max=%.1f× (R1 budget ≥ 50×)".format(
        sortedSpeedups.firstOrNull() ?: 0.0, medianSpeedup, sortedSpeedups.lastOrNull() ?: 0.0,
    ))
    // T2 input: projectile activity per battle. NOTE this is collisions RESOLVED (impacts), not
    // bullets SPAWNED — a true spawned-projectile counter needs an additive sim counter, coordinated
    // with the T2/Phase-B work (same deferral as U4's weapon-class damage split).
    println("  projectiles:    ${totalImpacts} impacts (${"%.0f".format(totalImpacts.toDouble() / totalBattles)}/battle), $totalPenetrations penetrations — collisions resolved, not spawned")
    if (medianSpeedup < 50.0) {
        println("  ⚠ median speedup below the R1 50× budget — see the U5 note before scaling the sweep.")
    }

    // Restore the mechanic toggles to baseline so a subsequent in-process run is unaffected (R20c).
    applyAblations(emptySet())
    // Restore the harness-only damage scale so a subsequent in-process run is real-damage (R20).
    Phase2AblationConfig.DAMAGE_SCALE = 1.0f
}

private val NULL_STREAM = PrintStream(object : OutputStream() { override fun write(b: Int) {} })

/** Run [block] with the sim's stdout muted (battles are sequential + blocking, so this is safe). */
private inline fun <T> quietly(block: () -> T): T {
    val previous = System.out
    System.setOut(NULL_STREAM)
    return try {
        block()
    } finally {
        System.setOut(previous)
    }
}

/** Resolve a `--scenario` token: a known preset name first, otherwise a scenario JSON file path. */
private fun resolveScenario(token: String): Scenario {
    ScenarioPresets.ALL.firstOrNull { it.name == token }?.let { return it }
    val file = File(token)
    require(file.isFile) {
        "scenario '$token' is neither a known preset " +
            "(${ScenarioPresets.ALL.joinToString(", ") { it.name }}) nor an existing file"
    }
    return ScenarioJson.decode(file.name, file.readText())
}

private class Args(
    val scenarioTokens: List<String>,
    val seeds: List<Long>,
    val ticks: Int,
    val out: String,
    val policy: PlayerPolicy,
    val plan: DoctrineKind?,
    val enemyPlan: DoctrineKind?,
    val enemyAdmiralOverride: AdmiralKind?,
    val ablations: Set<Ablation>,
    val openingOrders: Boolean,
    val damageScale: Float,
    val help: Boolean,
) {
    /** Gate mode: any assigned plan → R20 clock on; enemy passive unless it has its own plan. */
    val gateMode: Boolean get() = plan != null || enemyPlan != null
}

private fun parseArgs(argv: Array<String>): Args {
    val scenarioTokens = mutableListOf<String>()
    var seedSpec: String? = null
    var ticks = DEFAULT_TICKS
    var out = DEFAULT_OUT
    var policy = PlayerPolicy.PASSIVE
    var plan: DoctrineKind? = null
    var enemyPlan: DoctrineKind? = null
    var enemyAdmiralOverride: AdmiralKind? = null
    val ablations = Ablation.fromEnv().toMutableSet()
    var openingOrders = false
    var damageScale = 1.0f
    var help = false

    var i = 0
    fun next(flag: String): String {
        require(i + 1 < argv.size) { "$flag requires a value" }
        return argv[++i]
    }
    while (i < argv.size) {
        when (val a = argv[i]) {
            "--scenario", "-s" -> scenarioTokens += next(a)
            "--seeds" -> seedSpec = next(a)
            "--ticks", "-t" -> ticks = next(a).toIntOrNull() ?: throw IllegalArgumentException("--ticks must be an integer")
            "--out", "-o" -> out = next(a)
            "--player-admiral" -> policy = parsePlayerPolicy(next(a))
            "--plan" -> plan = parseDoctrineKind(next(a))
            "--enemy-plan" -> enemyPlan = parseDoctrineKind(next(a))
            "--enemy-admiral" -> enemyAdmiralOverride = parseAdmiralKind(next(a))
            "--opening-orders" -> openingOrders = true
            "--damage-scale" -> damageScale = next(a).toFloatOrNull()
                ?: throw IllegalArgumentException("--damage-scale must be a number")
            "--ablate" -> ablations += (Ablation.fromToken(next(a))
                ?: throw IllegalArgumentException("bad --ablate '${argv[i]}' (use ${Ablation.entries.joinToString("|") { it.cliToken }})"))
            "--help", "-h" -> help = true
            else -> throw IllegalArgumentException("unknown argument '$a'")
        }
        i++
    }
    if (help) return Args(emptyList(), emptyList(), ticks, out, policy, plan, enemyPlan, enemyAdmiralOverride, ablations, openingOrders, damageScale, help = true)

    require(scenarioTokens.isNotEmpty()) { "at least one --scenario is required" }
    require(seedSpec != null) { "--seeds is required" }
    require(ticks > 0) { "--ticks must be positive" }
    // A plan rung needs a --plan; the legacy random/scripted rungs must NOT carry one.
    require(!policy.isPlan || plan != null) { "--player-admiral ${policy.cliToken} requires --plan <name>" }
    require(plan == null || policy == PlayerPolicy.PASSIVE || policy.isPlan) {
        "--plan runs the 3-rung gate (passive|plan-static|plan-active); '${policy.cliToken}' is not a gate rung"
    }
    // --opening-orders drives both sides from the scenario's embedded battleplan; it owns admiral
    // selection, so it must not be combined with the plan-rung / player-admiral levers.
    require(!openingOrders || (plan == null && enemyPlan == null && policy == PlayerPolicy.PASSIVE)) {
        "--opening-orders is incompatible with --plan/--enemy-plan/--player-admiral (it runs the scenario's own opening battleplan)"
    }
    require(damageScale > 0f) { "--damage-scale must be > 0 (1.0 = off; <1 reduces lethality)" }
    return Args(scenarioTokens, parseSeeds(seedSpec), ticks, out, policy, plan, enemyPlan, enemyAdmiralOverride, ablations, openingOrders, damageScale, help = false)
}

/** Parse an `--enemy-admiral` token (case-insensitive) into an [AdmiralKind]. */
internal fun parseAdmiralKind(raw: String): AdmiralKind =
    AdmiralKind.entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) }
        ?: throw IllegalArgumentException(
            "bad --enemy-admiral '$raw' (use ${AdmiralKind.entries.joinToString("|") { it.name.lowercase() }})",
        )

/** Parse a `--player-admiral` token (case-insensitive) into a [PlayerPolicy]. */
internal fun parsePlayerPolicy(raw: String): PlayerPolicy =
    PlayerPolicy.fromToken(raw)
        ?: throw IllegalArgumentException(
            "bad --player-admiral '$raw' (use ${PlayerPolicy.entries.joinToString("|") { it.cliToken }})",
        )

/** Parse a `--plan` token (case-insensitive) into a [DoctrineKind]. */
internal fun parseDoctrineKind(raw: String): DoctrineKind =
    DoctrineKind.byId(raw.trim().lowercase())
        ?: throw IllegalArgumentException(
            "bad --plan '$raw' (use ${DoctrineKind.entries.joinToString("|") { it.planId }})",
        )

/** Parse `A..B,C,0x..` into an ordered, de-duplicated seed list. Inclusive ranges. */
internal fun parseSeeds(spec: String): List<Long> {
    val seeds = LinkedHashSet<Long>()
    for (token in spec.split(',').map { it.trim() }.filter { it.isNotEmpty() }) {
        val range = token.split("..")
        when (range.size) {
            1 -> seeds += parseSeed(range[0])
            2 -> {
                val lo = parseSeed(range[0])
                val hi = parseSeed(range[1])
                require(lo <= hi) { "seed range '$token' is descending (lo > hi)" }
                for (s in lo..hi) seeds += s
            }
            else -> throw IllegalArgumentException("malformed seed token '$token'")
        }
    }
    require(seeds.isNotEmpty()) { "no seeds parsed from '$spec'" }
    return seeds.toList()
}

/** Decimal (possibly negative) or 0x-hex (full unsigned 64-bit) seed literal. */
internal fun parseSeed(raw: String): Long {
    val s = raw.trim()
    return try {
        if (s.startsWith("0x") || s.startsWith("0X")) java.lang.Long.parseUnsignedLong(s.substring(2), 16)
        else s.toLong()
    } catch (e: NumberFormatException) {
        throw IllegalArgumentException("bad seed literal '$raw' (use decimal or 0x-hex)")
    }
}
