package jez.lastfleetprotocol.prototype.components.game.managers

import jez.lastfleetprotocol.prototype.components.game.actors.DestructionCause
import jez.lastfleetprotocol.prototype.components.game.actors.Ship
import jez.lastfleetprotocol.prototype.components.game.actors.ShipLifecycle
import jez.lastfleetprotocol.prototype.components.game.squadron.FakeSquadronMember
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit 2: the spawn-path grouping that folds successfully-spawned ships into runtime
 * [jez.lastfleetprotocol.prototype.components.game.squadron.Squadron]s by stable
 * `squadronId`. Exercises [groupIntoSquadrons] (the pure core of `startScene`'s spawn
 * loop) so the grouping rules are covered without a live Kubriko harness.
 */
class SquadronSpawnTests {

    private fun spawned(
        memberId: String,
        squadronId: String?,
        teamId: String,
        role: String? = null,
        lifecycle: ShipLifecycle = ShipLifecycle.Active,
    ) = SpawnedMember(
        squadronId = squadronId,
        role = role,
        teamId = teamId,
        member = FakeSquadronMember(id = memberId, lifecycle = lifecycle),
    )

    @Test
    fun twoSquadronsPerSide_mapToTheRightMembersById() {
        val (player, enemy) = groupIntoSquadrons(
            listOf(
                spawned("p1", "player-alpha", Ship.TEAM_PLAYER, role = "gunship"),
                spawned("p2", "player-alpha", Ship.TEAM_PLAYER, role = "gunship"),
                spawned("p3", "player-bravo", Ship.TEAM_PLAYER, role = "cruiser"),
                spawned("e1", "enemy-alpha", Ship.TEAM_ENEMY, role = "gunship"),
                spawned("e2", "enemy-bravo", Ship.TEAM_ENEMY, role = "cruiser"),
                spawned("e3", "enemy-bravo", Ship.TEAM_ENEMY, role = "cruiser"),
            ),
        )

        // Both sides populated from one model.
        assertEquals(setOf("player-alpha", "player-bravo"), player.map { it.squadron.squadronId }.toSet())
        assertEquals(setOf("enemy-alpha", "enemy-bravo"), enemy.map { it.squadron.squadronId }.toSet())

        val alpha = player.first { it.squadron.squadronId == "player-alpha" }.squadron
        assertEquals(2, alpha.members.size)
        assertEquals("gunship", alpha.role)

        val enemyBravo = enemy.first { it.squadron.squadronId == "enemy-bravo" }.squadron
        assertEquals(2, enemyBravo.members.size)
        assertEquals("cruiser", enemyBravo.role)
    }

    @Test
    fun membersAreReKeyedUnderTheirSquadron() {
        val (player, _) = groupIntoSquadrons(
            listOf(
                spawned("orig-a", "player-alpha", Ship.TEAM_PLAYER),
                spawned("orig-b", "player-alpha", Ship.TEAM_PLAYER),
            ),
        )
        val ids = player.single().squadron.members.map { it.id }
        assertEquals(listOf("player-alpha#0", "player-alpha#1"), ids)
    }

    @Test
    fun ungroupedMembers_joinNoSquadron() {
        val (player, enemy) = groupIntoSquadrons(
            listOf(
                spawned("p1", "player-alpha", Ship.TEAM_PLAYER),
                spawned("loner", squadronId = null, teamId = Ship.TEAM_PLAYER),
                spawned("blank", squadronId = "   ", teamId = Ship.TEAM_PLAYER),
            ),
        )
        assertEquals(1, player.size)
        assertEquals(1, player.single().squadron.members.size)
        assertTrue(enemy.isEmpty())
    }

    @Test
    fun emptySquadron_producesNoLiveCommandSquadron() {
        // No member of "player-ghost" ever spawned (all its slots failed their gate, so
        // none reach this fold) → the id simply never appears.
        val (player, enemy) = groupIntoSquadrons(
            listOf(
                spawned("e1", "enemy-alpha", Ship.TEAM_ENEMY),
            ),
        )
        assertTrue(player.isEmpty(), "no player members spawned → no player squadrons")
        assertEquals(listOf("enemy-alpha"), enemy.map { it.squadron.squadronId })
    }

    @Test
    fun unrecognisedTeamId_membersAreDropped_notCrashing() {
        val (player, enemy) = groupIntoSquadrons(
            listOf(
                spawned("x", "rogue-squad", teamId = "spectator"),
                spawned("p1", "player-alpha", Ship.TEAM_PLAYER),
            ),
        )
        assertEquals(listOf("player-alpha"), player.map { it.squadron.squadronId })
        assertTrue(enemy.isEmpty())
    }

    @Test
    fun groupingPreservesFirstAppearanceOrder() {
        val (player, _) = groupIntoSquadrons(
            listOf(
                spawned("p1", "bravo", Ship.TEAM_PLAYER),
                spawned("p2", "alpha", Ship.TEAM_PLAYER),
                spawned("p3", "bravo", Ship.TEAM_PLAYER),
            ),
        )
        // bravo appears first.
        assertEquals(listOf("bravo", "alpha"), player.map { it.squadron.squadronId })
    }

    @Test
    fun destroyedMembersStillJoin_squadronExcludesThemFromGeometry() {
        // A member that died during spawn (defensive) still joins membership; the
        // Squadron's own anchor/survivor logic (Unit 1) excludes non-active members.
        val (player, _) = groupIntoSquadrons(
            listOf(
                spawned("p1", "player-alpha", Ship.TEAM_PLAYER),
                spawned(
                    "p2", "player-alpha", Ship.TEAM_PLAYER,
                    lifecycle = ShipLifecycle.Destroyed(DestructionCause.HULL),
                ),
            ),
        )
        val squadron = player.single().squadron
        assertEquals(2, squadron.members.size)
        // Only the active member counts toward survivor count.
        assertEquals(1, squadron.survivingMemberCount())
    }
}
