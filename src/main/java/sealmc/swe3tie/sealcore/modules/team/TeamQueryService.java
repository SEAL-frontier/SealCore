package sealmc.swe3tie.sealcore.modules.team;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.permission.PermissionLimitResolver;
import sealmc.swe3tie.sealcore.core.ui.Pagination;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamMember;
import sealmc.swe3tie.sealcore.modules.team.TeamData.TeamRecord;
import sealmc.swe3tie.sealcore.modules.team.TeamGuiConfig.SortMode;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.IntPredicate;
import java.util.function.Predicate;

/** Pure team member query, sorting, pagination, and permission-limit helpers. */
final class TeamQueryService {

    private TeamQueryService() {
    }

    static int resolveMaxMembers(
        int defaultMax,
        int cap,
        boolean hasWildcardOrAdmin,
        @NotNull IntPredicate hasSizePerm
    ) {
        return PermissionLimitResolver.resolve(
            defaultMax,
            Math.clamp(cap, 2, 100),
            2,
            hasWildcardOrAdmin,
            hasSizePerm
        );
    }

    @NotNull
    static List<TeamMember> filterAndSortMembers(
        @NotNull Collection<TeamMember> members,
        @NotNull SortMode mode,
        @Nullable String searchQuery,
        @NotNull Predicate<UUID> isOnline
    ) {
        String filter = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        List<TeamMember> list = new ArrayList<>();
        for (TeamMember m : members) {
            if (filter.isEmpty() || m.lastKnownName().toLowerCase(Locale.ROOT).contains(filter)) {
                list.add(m);
            }
        }

        Comparator<TeamMember> comparator = switch (mode) {
            case JOINED_AT -> Comparator.comparingLong(TeamMember::joinedAt)
                .thenComparing(TeamMember::lastKnownName, String.CASE_INSENSITIVE_ORDER);
            case ONLINE -> Comparator.<TeamMember>comparingInt(m -> isOnline.test(m.playerId()) ? 0 : 1)
                .thenComparingLong(TeamMember::joinedAt)
                .thenComparing(TeamMember::lastKnownName, String.CASE_INSENSITIVE_ORDER);
            case NAME_ASC -> Comparator.comparing(TeamMember::lastKnownName, String.CASE_INSENSITIVE_ORDER)
                .thenComparingLong(TeamMember::joinedAt);
            case NAME_DESC -> Comparator.comparing(TeamMember::lastKnownName, String.CASE_INSENSITIVE_ORDER).reversed()
                .thenComparingLong(TeamMember::joinedAt);
        };
        list.sort(comparator);
        return list;
    }

    static int totalPages(int totalItems, int pageSize) {
        return Pagination.totalPages(totalItems, pageSize);
    }

    @NotNull
    static <T> List<T> pageSlice(@NotNull List<T> items, int page, int pageSize) {
        return Pagination.pageSlice(items, page, pageSize);
    }

    @Nullable
    static TeamMember findMemberByName(@NotNull TeamRecord team, @NotNull String name) {
        String clean = name.trim();
        for (TeamMember m : team.members().values()) {
            if (m.lastKnownName().equalsIgnoreCase(clean)) {
                return m;
            }
        }
        return null;
    }
}
