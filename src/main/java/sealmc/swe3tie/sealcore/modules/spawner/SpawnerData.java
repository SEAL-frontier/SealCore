package sealmc.swe3tie.sealcore.modules.spawner;

import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Thread-safe state for a single placed SealCore spawner block.
 * <p>
 * Stores items sparsely per page ({@code pageIndex -> int[45]}) so blank pages (e.g. immediately
 * after clicking "Drop All" on page 1) remain blank until the viewer navigates or reopens.
 */
public final class SpawnerData {

    public static final int SLOTS_PER_PAGE = SpawnerStorageCodec.SLOTS_PER_PAGE;
    public static final int MAX_STACK_SIZE = SpawnerStorageCodec.MAX_STACK_SIZE;
    public static final int ITEMS_PER_PAGE = SLOTS_PER_PAGE * MAX_STACK_SIZE;

    private final SpawnerPos pos;
    private final SpawnerType type;
    private final Object lock = new Object();
    private int stackCount;
    private final TreeMap<Integer, int[]> pages;
    private long totalItems;
    private volatile boolean dirty;

    public SpawnerData(
        @NotNull SpawnerPos pos,
        @NotNull SpawnerType type,
        int stackCount,
        @NotNull Map<Integer, int[]> initialPages
    ) {
        this.pos = pos;
        this.type = type;
        this.stackCount = Math.max(1, stackCount);
        this.pages = new TreeMap<>();
        long sum = 0L;
        for (Map.Entry<Integer, int[]> entry : initialPages.entrySet()) {
            int pageIdx = entry.getKey();
            int[] raw = entry.getValue();
            if (pageIdx < 0 || raw == null) continue;
            int[] copy = new int[SLOTS_PER_PAGE];
            boolean any = false;
            int limit = Math.min(SLOTS_PER_PAGE, raw.length);
            for (int s = 0; s < limit; s++) {
                int amt = Math.max(0, Math.min(MAX_STACK_SIZE, raw[s]));
                if (amt > 0) {
                    copy[s] = amt;
                    sum += amt;
                    any = true;
                }
            }
            if (any) {
                this.pages.put(pageIdx, copy);
            }
        }
        this.totalItems = sum;
    }

    @NotNull
    public SpawnerPos pos() {
        return this.pos;
    }

    @NotNull
    public SpawnerType type() {
        return this.type;
    }

    public int stackCount() {
        synchronized (this.lock) {
            return this.stackCount;
        }
    }

    public int maxPages(int pagesPerSpawner) {
        synchronized (this.lock) {
            return Math.max(1, this.stackCount * Math.max(1, pagesPerSpawner));
        }
    }

    public long maxItems(int pagesPerSpawner) {
        return (long) this.maxPages(pagesPerSpawner) * ITEMS_PER_PAGE;
    }

    public long totalItems() {
        synchronized (this.lock) {
            return this.totalItems;
        }
    }

    public int filledPercent(int pagesPerSpawner) {
        synchronized (this.lock) {
            long max = (long) Math.max(1, this.stackCount * Math.max(1, pagesPerSpawner)) * ITEMS_PER_PAGE;
            if (this.totalItems <= 0L) return 0;
            if (this.totalItems >= max) return 100;
            return (int) Math.floor((this.totalItems * 100.0D) / max);
        }
    }

    /** Attempts to add up to {@code requested} spawners without exceeding {@code maxStack}. Returns amount added. */
    public int addStack(int requested, int maxStack) {
        if (requested <= 0) return 0;
        synchronized (this.lock) {
            int space = Math.max(0, maxStack - this.stackCount);
            int added = Math.min(requested, space);
            if (added > 0) {
                this.stackCount += added;
                this.dirty = true;
            }
            return added;
        }
    }

    /**
     * Removes up to {@code requested} spawners from this block.
     *
     * @return number of spawners actually removed
     */
    public int removeStack(int requested) {
        if (requested <= 0) return 0;
        synchronized (this.lock) {
            int removed = Math.min(requested, this.stackCount);
            this.stackCount -= removed;
            if (removed > 0) {
                this.dirty = true;
            }
            return removed;
        }
    }

    /**
     * Adds generated mob drop items up to the spawner's max page capacity.
     *
     * @return number of items actually added
     */
    public int addProducedItems(int amount, int pagesPerSpawner) {
        if (amount <= 0) return 0;
        synchronized (this.lock) {
            int maxPages = Math.max(1, this.stackCount * Math.max(1, pagesPerSpawner));
            long maxCap = (long) maxPages * ITEMS_PER_PAGE;
            if (this.totalItems >= maxCap) return 0;

            int remaining = (int) Math.min(amount, maxCap - this.totalItems);
            int added = 0;

            for (int pageIdx = 0; pageIdx < maxPages && remaining > 0; pageIdx++) {
                int[] slots = this.pages.get(pageIdx);
                if (slots == null) {
                    slots = new int[SLOTS_PER_PAGE];
                    boolean insertedAny = false;
                    for (int s = 0; s < SLOTS_PER_PAGE && remaining > 0; s++) {
                        int put = Math.min(MAX_STACK_SIZE, remaining);
                        slots[s] = put;
                        remaining -= put;
                        added += put;
                        insertedAny = true;
                    }
                    if (insertedAny) {
                        this.pages.put(pageIdx, slots);
                    }
                } else {
                    for (int s = 0; s < SLOTS_PER_PAGE && remaining > 0; s++) {
                        int space = MAX_STACK_SIZE - slots[s];
                        if (space <= 0) continue;
                        int put = Math.min(space, remaining);
                        slots[s] += put;
                        remaining -= put;
                        added += put;
                    }
                }
            }

            if (added > 0) {
                this.totalItems += added;
                this.dirty = true;
            }
            return added;
        }
    }

    /** Returns a copy of the 45 slot counts for {@code pageIndex} (0-based). */
    @NotNull
    public int[] pageContents(int pageIndex) {
        synchronized (this.lock) {
            int[] slots = this.pages.get(pageIndex);
            return slots == null ? new int[SLOTS_PER_PAGE] : Arrays.copyOf(slots, SLOTS_PER_PAGE);
        }
    }

    /** Total item count on a single page (0-based). */
    public int pageItemCount(int pageIndex) {
        synchronized (this.lock) {
            int[] slots = this.pages.get(pageIndex);
            if (slots == null) return 0;
            int sum = 0;
            for (int amt : slots) {
                sum += amt;
            }
            return sum;
        }
    }

    /**
     * Updates a single slot count (0-based page and slot). Returns the delta applied.
     */
    public int setSlot(int pageIndex, int slotIndex, int newAmount) {
        if (pageIndex < 0 || slotIndex < 0 || slotIndex >= SLOTS_PER_PAGE) return 0;
        int clamped = Math.max(0, Math.min(MAX_STACK_SIZE, newAmount));
        synchronized (this.lock) {
            int[] slots = this.pages.get(pageIndex);
            if (slots == null) {
                if (clamped == 0) return 0;
                slots = new int[SLOTS_PER_PAGE];
                slots[slotIndex] = clamped;
                this.pages.put(pageIndex, slots);
                this.totalItems += clamped;
                this.dirty = true;
                return clamped;
            }
            int prev = slots[slotIndex];
            if (prev == clamped) return 0;
            slots[slotIndex] = clamped;
            int delta = clamped - prev;
            this.totalItems += delta;
            if (isEmpty(slots)) {
                this.pages.remove(pageIndex);
            }
            this.dirty = true;
            return delta;
        }
    }

    /**
     * Takes up to {@code requested} items from a single slot. Returns actual amount removed.
     */
    public int takeFromSlot(int pageIndex, int slotIndex, int requested) {
        if (requested <= 0 || pageIndex < 0 || slotIndex < 0 || slotIndex >= SLOTS_PER_PAGE) return 0;
        synchronized (this.lock) {
            int[] slots = this.pages.get(pageIndex);
            if (slots == null) return 0;
            int current = slots[slotIndex];
            if (current <= 0) return 0;
            int taken = Math.min(current, requested);
            slots[slotIndex] = current - taken;
            this.totalItems -= taken;
            if (isEmpty(slots)) {
                this.pages.remove(pageIndex);
            }
            this.dirty = true;
            return taken;
        }
    }

    /** Clears one page completely, returning the removed slot counts (length 45). */
    @NotNull
    public int[] clearPage(int pageIndex) {
        synchronized (this.lock) {
            int[] removed = this.pages.remove(pageIndex);
            if (removed == null) {
                return new int[SLOTS_PER_PAGE];
            }
            int sum = 0;
            for (int amt : removed) sum += amt;
            this.totalItems = Math.max(0L, this.totalItems - sum);
            this.dirty = true;
            return removed;
        }
    }

    /** Restores slot counts into a page (used to roll back a failed sell credit). */
    public void restorePage(int pageIndex, @NotNull int[] slotCounts) {
        if (pageIndex < 0) return;
        synchronized (this.lock) {
            int[] current = this.pages.computeIfAbsent(pageIndex, ignored -> new int[SLOTS_PER_PAGE]);
            long delta = 0L;
            int limit = Math.min(SLOTS_PER_PAGE, slotCounts.length);
            for (int s = 0; s < limit; s++) {
                int add = Math.max(0, slotCounts[s]);
                if (add <= 0) continue;
                int updated = Math.min(MAX_STACK_SIZE, current[s] + add);
                delta += (updated - current[s]);
                current[s] = updated;
            }
            if (delta > 0L) {
                this.totalItems += delta;
                this.dirty = true;
            }
            if (isEmpty(current)) {
                this.pages.remove(pageIndex);
            }
        }
    }

    /**
     * Collapses completely empty pages so non-empty pages are numbered densely starting from {@code 0}.
     * Called on page navigation and GUI open (NOT on Drop All, so the current page stays blank).
     *
     * @return {@code true} if any page index shifted
     */
    public boolean collapseEmptyPages() {
        synchronized (this.lock) {
            if (this.pages.isEmpty()) return false;
            List<int[]> nonEmpty = new ArrayList<>(this.pages.size());
            boolean changed = false;
            int expected = 0;
            for (Map.Entry<Integer, int[]> entry : this.pages.entrySet()) {
                if (isEmpty(entry.getValue())) {
                    changed = true;
                    continue;
                }
                if (entry.getKey() != expected) {
                    changed = true;
                }
                nonEmpty.add(entry.getValue());
                expected++;
            }
            if (!changed) return false;
            this.pages.clear();
            for (int i = 0; i < nonEmpty.size(); i++) {
                this.pages.put(i, nonEmpty.get(i));
            }
            this.dirty = true;
            return true;
        }
    }

    /** Highest non-empty page count (1-based display max page, always at least {@code 1}). */
    public int displayMaxPage() {
        synchronized (this.lock) {
            if (this.pages.isEmpty()) return 1;
            return Math.max(1, this.pages.lastKey() + 1);
        }
    }

    public boolean isDirty() {
        return this.dirty;
    }

    public void markClean() {
        this.dirty = false;
    }

    @NotNull
    public byte[] encodePages() {
        synchronized (this.lock) {
            return SpawnerStorageCodec.encode(this.pages);
        }
    }

    private static boolean isEmpty(@NotNull int[] slots) {
        for (int amt : slots) {
            if (amt > 0) return false;
        }
        return true;
    }
}
