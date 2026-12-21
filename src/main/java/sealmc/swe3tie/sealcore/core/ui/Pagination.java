package sealmc.swe3tie.sealcore.core.ui;

import org.jetbrains.annotations.NotNull;

import java.util.List;

/**
 * Page arithmetic shared by every paginated GUI ({@code auction}, {@code order}, {@code team}).
 * <p>
 * Both helpers are pure so they can be unit-tested without a server.
 */
public final class Pagination {

    private Pagination() {
    }

    /** @return the number of pages needed for {@code totalItems}, never below {@code 1}. */
    public static int totalPages(int totalItems, int pageSize) {
        int safeSize = Math.max(1, pageSize);
        return Math.max(1, (totalItems + safeSize - 1) / safeSize);
    }

    /**
     * Returns the slice of {@code items} shown on {@code page}, clamping the page into range so a
     * stale page index never yields an empty view.
     */
    @NotNull
    public static <T> List<T> pageSlice(@NotNull List<T> items, int page, int pageSize) {
        if (items.isEmpty()) return List.of();
        int safeSize = Math.max(1, pageSize);
        int maxPage = totalPages(items.size(), safeSize);
        int clampedPage = Math.clamp(page, 1, maxPage);
        int start = (clampedPage - 1) * safeSize;
        int end = Math.min(items.size(), start + safeSize);
        return items.subList(start, end);
    }
}
