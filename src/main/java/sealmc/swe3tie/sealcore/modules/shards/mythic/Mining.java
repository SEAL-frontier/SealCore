package sealmc.swe3tie.sealcore.modules.shards.mythic;

import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.inventory.ItemStack;
import java.util.*;

final class Mining {
    private Mining() {}

    record Offset(int x, int y, int z) {}

    static List<Offset> plane(BlockFace face) {
        List<Offset> offsets = new ArrayList<>(8);
        for (int i = -1; i <= 1; i++) {
            for (int j = -1; j <= 1; j++) {
                if (i == 0 && j == 0) continue;
                offsets.add(switch (face) {
                    case EAST, WEST -> new Offset(0, i, j);
                    case NORTH, SOUTH -> new Offset(i, j, 0);
                    default -> new Offset(i, 0, j);
                });
            }
        }
        return offsets;
    }

    static Block nearby(Block origin, int dx, int dy, int dz) {
        var world = origin.getWorld();
        int y = origin.getY() + dy;
        if (y < world.getMinHeight() || y >= world.getMaxHeight()) return null;
        int cx = (origin.getX() + dx) >> 4, cz = (origin.getZ() + dz) >> 4;
        if (!Bukkit.isOwnedByCurrentRegion(world, cx, cz) || !world.isChunkLoaded(cx, cz)) return null;
        return origin.getRelative(dx, dy, dz);
    }

    static boolean preferred(Block block, ItemStack tool) {
        return !block.isEmpty() && block.getType().getHardness() >= 0 && block.isPreferredTool(tool);
    }

    static String family(String name) {
        if (!(name.endsWith("_LOG") || name.endsWith("_WOOD")
            || name.endsWith("_STEM") || name.endsWith("_HYPHAE"))) return null;
        return name.substring(name.startsWith("STRIPPED_") ? 9 : 0, name.lastIndexOf('_'));
    }

    static boolean foliage(String family, String name) {
        return name.equals(family + "_LEAVES") || switch (family) {
            case "OAK" -> name.equals("AZALEA_LEAVES") || name.equals("FLOWERING_AZALEA_LEAVES");
            case "CRIMSON" -> name.equals("NETHER_WART_BLOCK") || name.equals("SHROOMLIGHT");
            case "WARPED" -> name.equals("WARPED_WART_BLOCK") || name.equals("SHROOMLIGHT");
            default -> false;
        };
    }

    private static int distance(Block a, Block b) {
        return Math.max(Math.abs(a.getX() - b.getX()), Math.abs(a.getZ() - b.getZ()));
    }

    private static void neighbors(Block block, Set<Block> visited, java.util.function.Consumer<Block> visit) {
        for (int x = -1; x <= 1; x++) {
            for (int y = -1; y <= 1; y++) {
                for (int z = -1; z <= 1; z++) {
                    Block next = nearby(block, x, y, z);
                    if (next != null && visited.add(next)) visit.accept(next);
                }
            }
        }
    }

    static List<Block> tree(Block root, String family) {
        Comparator<Block> order = Comparator.comparingInt(Block::getY).reversed()
            .thenComparingInt(b -> distance(root, b));
        var queue = new PriorityQueue<>(order);
        var seen = new HashSet<Block>();
        var wood = new ArrayList<Block>();
        queue.add(root);
        seen.add(root);
        int min = root.getY(), max = min;
        while (!queue.isEmpty() && wood.size() < 256) {
            Block b = queue.remove();
            wood.add(b);
            min = Math.min(min, b.getY());
            max = Math.max(max, b.getY());
            neighbors(b, seen, n -> {
                if (distance(root, n) <= 1 + Math.abs(root.getY() - n.getY()) / 4
                    && family.equals(family(n.getType().name()))) queue.add(n);
            });
        }
        wood.sort(order);
        seen.clear();
        seen.addAll(wood);
        List<Block> frontier = wood;
        var leaves = new ArrayList<Block>();
        for (int depth = 0; depth < (max - min < 8 ? 2 : 3) && leaves.size() < 512; depth++) {
            var layer = new ArrayList<Block>();
            for (Block b : frontier) {
                neighbors(b, seen, n -> {
                    if (foliage(family, n.getType().name())) layer.add(n);
                });
            }
            layer.sort(order);
            frontier = layer.subList(0, Math.min(layer.size(), 512 - leaves.size()));
            leaves.addAll(frontier);
        }
        wood.remove(root);
        wood.addAll(leaves);
        return wood;
    }
}
