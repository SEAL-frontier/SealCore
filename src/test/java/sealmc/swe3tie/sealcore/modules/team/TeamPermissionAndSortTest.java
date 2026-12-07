package sealmc.swe3tie.sealcore.modules.team;

import org.junit.jupiter.api.Test;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamMember;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamRecord;
import sealmc.swe3tie.sealcore.modules.team.TeamGuiConfig.SortMode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TeamPermissionAndSortTest {

    @Test
    void togglesBitmaskPermissionsAndOwnerImplicitlyHasAll() {
        UUID owner = UUID.randomUUID();
        UUID member = UUID.randomUUID();
        int perms = TeamPermission.USE_HOME.bit();
        perms = TeamPermission.toggle(perms, TeamPermission.INVITE);
        assertTrue(TeamPermission.has(perms, TeamPermission.USE_HOME));
        assertTrue(TeamPermission.has(perms, TeamPermission.INVITE));

        perms = TeamPermission.toggle(perms, TeamPermission.USE_HOME);
        assertFalse(TeamPermission.has(perms, TeamPermission.USE_HOME));

        Map<UUID, TeamMember> map = new LinkedHashMap<>();
        map.put(owner, new TeamMember(owner, "Owner", 0, 100L));
        map.put(member, new TeamMember(member, "Member", perms, 200L));
        TeamRecord team = new TeamRecord("t1", "Alpha", owner, false, null, 100L, map);

        assertTrue(team.hasPermission(owner, TeamPermission.KICK));
        assertTrue(team.hasPermission(member, TeamPermission.INVITE));
        assertFalse(team.hasPermission(member, TeamPermission.KICK));
    }

    @Test
    void filtersSortsAndPaginatesMembers() {
        UUID u1 = UUID.randomUUID();
        UUID u2 = UUID.randomUUID();
        UUID u3 = UUID.randomUUID();
        List<TeamMember> all = List.of(
            new TeamMember(u1, "Charlie", 0, 10L),
            new TeamMember(u2, "Alice", 0, 20L),
            new TeamMember(u3, "Bob", 0, 30L)
        );
        Set<UUID> online = Set.of(u3);

        List<String> byJoined = TeamService.filterAndSortMembers(all, SortMode.JOINED_AT, "", online::contains)
            .stream().map(TeamMember::lastKnownName).toList();
        assertEquals(List.of("Charlie", "Alice", "Bob"), byJoined);

        List<String> byOnline = TeamService.filterAndSortMembers(all, SortMode.ONLINE, "", online::contains)
            .stream().map(TeamMember::lastKnownName).toList();
        assertEquals(List.of("Bob", "Charlie", "Alice"), byOnline);

        List<TeamMember> sortedAsc = TeamService.filterAndSortMembers(all, SortMode.NAME_ASC, "", online::contains);
        List<String> byAsc = sortedAsc.stream().map(TeamMember::lastKnownName).toList();
        assertEquals(List.of("Alice", "Bob", "Charlie"), byAsc);

        List<String> byDesc = TeamService.filterAndSortMembers(all, SortMode.NAME_DESC, "", online::contains)
            .stream().map(TeamMember::lastKnownName).toList();
        assertEquals(List.of("Charlie", "Bob", "Alice"), byDesc);

        List<String> filtered = TeamService.filterAndSortMembers(all, SortMode.NAME_ASC, "li", online::contains)
            .stream().map(TeamMember::lastKnownName).toList();
        assertEquals(List.of("Alice", "Charlie"), filtered);

        assertEquals(2, TeamService.totalPages(3, 2));
        assertEquals(List.of("Alice", "Bob"), TeamService.pageSlice(sortedAsc, 1, 2).stream().map(TeamMember::lastKnownName).toList());
        assertEquals(List.of("Charlie"), TeamService.pageSlice(sortedAsc, 2, 2).stream().map(TeamMember::lastKnownName).toList());
    }

    @Test
    void resolvesMaxMembersFromPermissions() {
        assertEquals(10, TeamService.resolveMaxMembers(10, 50, false, size -> false));
        assertEquals(20, TeamService.resolveMaxMembers(10, 50, false, size -> size == 15 || size == 20));
        assertEquals(50, TeamService.resolveMaxMembers(10, 50, true, size -> false));
    }
}
