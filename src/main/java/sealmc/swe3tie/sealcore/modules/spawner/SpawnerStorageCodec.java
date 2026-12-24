package sealmc.swe3tie.sealcore.modules.spawner;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Map;
import java.util.TreeMap;

/**
 * Compact binary codec for sparse spawner storage pages ({@code pageIndex -> int[45]}).
 * <p>
 * Pure logic with no Bukkit dependency so it can be unit-tested directly.
 */
public final class SpawnerStorageCodec {

    public static final int SLOTS_PER_PAGE = 45;
    public static final int MAX_STACK_SIZE = 64;
    private static final byte VERSION = 1;

    private SpawnerStorageCodec() {
    }

    @NotNull
    public static byte[] encode(@NotNull Map<Integer, int[]> pages) {
        TreeMap<Integer, int[]> sorted = new TreeMap<>();
        for (Map.Entry<Integer, int[]> entry : pages.entrySet()) {
            int pageIdx = entry.getKey();
            int[] slots = entry.getValue();
            if (pageIdx < 0 || slots == null) continue;
            if (countNonZero(slots) > 0) {
                sorted.put(pageIdx, slots);
            }
        }
        if (sorted.isEmpty()) {
            return new byte[0];
        }

        try {
            ByteArrayOutputStream outBytes = new ByteArrayOutputStream(sorted.size() * 16 + 5);
            try (DataOutputStream out = new DataOutputStream(outBytes)) {
                out.writeByte(VERSION);
                out.writeInt(sorted.size());
                for (Map.Entry<Integer, int[]> entry : sorted.entrySet()) {
                    int[] slots = entry.getValue();
                    int nonZero = countNonZero(slots);
                    out.writeInt(entry.getKey());
                    out.writeByte(nonZero);
                    int limit = Math.min(SLOTS_PER_PAGE, slots.length);
                    for (int s = 0; s < limit; s++) {
                        int amt = Math.max(0, Math.min(MAX_STACK_SIZE, slots[s]));
                        if (amt > 0) {
                            out.writeByte(s);
                            out.writeByte(amt);
                        }
                    }
                }
            }
            return outBytes.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("Failed to encode spawner storage pages", e);
        }
    }

    @NotNull
    public static TreeMap<Integer, int[]> decode(@Nullable byte[] bytes) {
        TreeMap<Integer, int[]> pages = new TreeMap<>();
        if (bytes == null || bytes.length == 0) {
            return pages;
        }
        try (DataInputStream in = new DataInputStream(new ByteArrayInputStream(bytes))) {
            byte version = in.readByte();
            if (version != VERSION) {
                return pages;
            }
            int pageCount = in.readInt();
            if (pageCount < 0 || pageCount > 10_000) {
                return pages;
            }
            for (int i = 0; i < pageCount; i++) {
                int pageIdx = in.readInt();
                int slotCount = in.readUnsignedByte();
                if (pageIdx < 0 || slotCount > SLOTS_PER_PAGE) {
                    return pages;
                }
                int[] slots = new int[SLOTS_PER_PAGE];
                boolean hasAny = false;
                for (int j = 0; j < slotCount; j++) {
                    int slotIdx = in.readUnsignedByte();
                    int amt = in.readUnsignedByte();
                    if (slotIdx < SLOTS_PER_PAGE && amt > 0) {
                        slots[slotIdx] = Math.min(MAX_STACK_SIZE, amt);
                        hasAny = true;
                    }
                }
                if (hasAny) {
                    pages.put(pageIdx, slots);
                }
            }
        } catch (IOException ignored) {
            // Return whatever valid pages were decoded
        }
        return pages;
    }

    private static int countNonZero(@NotNull int[] slots) {
        int count = 0;
        int limit = Math.min(SLOTS_PER_PAGE, slots.length);
        for (int i = 0; i < limit; i++) {
            if (slots[i] > 0) count++;
        }
        return count;
    }
}
