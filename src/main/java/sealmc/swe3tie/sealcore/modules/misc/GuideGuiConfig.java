package sealmc.swe3tie.sealcore.modules.misc;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Immutable GUI configuration for {@code modules/misc/gui/guide-gui.yml}.
 */
public record GuideGuiConfig(
    @NotNull String title,
    int rows,
    @NotNull Map<Integer, GuideSlotItem> items
) {

    public static final String DEFAULT_TITLE = "<!italic><dark_gray>ᴛʜôɴɢ ᴛɪɴ ѕᴇʀᴠᴇʀ";
    public static final int DEFAULT_ROWS = 3;

    public GuideGuiConfig {
        items = Collections.unmodifiableMap(new LinkedHashMap<>(items));
    }

    public int size() {
        return this.rows * 9;
    }

    public record GuideSlotItem(
        int slot,
        @NotNull Material material,
        @NotNull String name,
        @NotNull List<String> lore,
        @NotNull String leftCommand,
        @NotNull String rightCommand
    ) {
        public GuideSlotItem {
            lore = List.copyOf(lore);
        }
    }

    @NotNull
    public static GuideGuiConfig load(@Nullable YamlConfiguration config) {
        String title = config == null ? DEFAULT_TITLE : config.getString("title", DEFAULT_TITLE);
        if (title == null) title = DEFAULT_TITLE;
        int rows = config == null ? DEFAULT_ROWS : Math.clamp(config.getInt("rows", DEFAULT_ROWS), 1, 6);
        int size = rows * 9;

        ConfigurationSection itemsSec = config == null ? null : config.getConfigurationSection("items");
        if (itemsSec == null) {
            return new GuideGuiConfig(title, rows, defaultItems(size));
        }

        Map<Integer, GuideSlotItem> loaded = new LinkedHashMap<>();
        for (String key : itemsSec.getKeys(false)) {
            ConfigurationSection sec = itemsSec.getConfigurationSection(key);
            if (sec == null) continue;
            int slot = Math.clamp(sec.getInt("slot", 1) - 1, 0, size - 1);
            Material material = MiscGuiHelper.parseMaterial(sec.getString("material"), Material.PAPER);
            String name = sec.getString("name", "");
            if (name == null) name = "";
            List<String> lore = sec.getStringList("lore");
            String leftCmd = trimCommand(sec.getString("left-command", sec.getString("command", "")));
            String rightCmd = trimCommand(sec.getString("right-command", ""));
            loaded.put(slot, new GuideSlotItem(slot, material, name, lore, leftCmd, rightCmd));
        }
        return new GuideGuiConfig(title, rows, loaded.isEmpty() ? defaultItems(size) : loaded);
    }

    @NotNull
    private static String trimCommand(@Nullable String raw) {
        if (raw == null) return "";
        String trimmed = raw.trim();
        return trimmed.startsWith("/") ? trimmed.substring(1).trim() : trimmed;
    }

    @NotNull
    private static Map<Integer, GuideSlotItem> defaultItems(int size) {
        Map<Integer, GuideSlotItem> map = new LinkedHashMap<>();
        putIfValid(map, size, new GuideSlotItem(
            10, Material.LANTERN, "<!italic><gradient:#9cc0d9:#d0e7e6>ѕɢᴄɪᴛʏ ѕᴍᴘ</gradient>",
            List.of(
                "<!italic><#FFFFFF>Xây căn cứ, chiến đấu và",
                "<!italic><#FFFFFF>trở thành người mạnh nhất",
                "<!italic>",
                "<!italic><#FFFFFF>PvP: <#9cc0d9>ʙậᴛ",
                "<!italic><#FFFFFF>Giữ đồ khi chết: <#9cc0d9>ᴛắᴛ",
                "<!italic><#FFFFFF>Độ khó: <#9cc0d9>ᴋʜó",
                "<!italic>",
                "<!italic><#FFFFFF>Lệnh: <#9cc0d9>/ʟᴇɴʜ hoặc /ᴄᴏᴍᴍᴀɴᴅѕ",
                "<!italic>",
                "<!italic><#a7a7a7>Nhấp để xem các lệnh"
            ),
            "lenh", ""
        ));
        putIfValid(map, size, new GuideSlotItem(
            11, Material.DIAMOND, "<!italic><#9cc0d9>ʜệ ᴛʜốɴɢ ᴛɪềɴ ᴛệ",
            List.of(
                "<!italic><#FFFFFF>Kiếm tiền trong server bằng cách bán",
                "<!italic><#FFFFFF>các vật phẩm lên /sell hoặc chợ trời",
                "<!italic><#FFFFFF>để nâng cấp giáp và trang bị PvP",
                "<!italic>",
                "<!italic><#FFFFFF>Lệnh: <#9cc0d9>/ѕᴇʟʟ và /ᴀʜ",
                "<!italic>",
                "<!italic><#a7a7a7>Chuột trái để mở /sell",
                "<!italic><#a7a7a7>Chuột phải để mở chợ trời"
            ),
            "sell", "ah"
        ));
        putIfValid(map, size, new GuideSlotItem(
            12, Material.KNOWLEDGE_BOOK, "<!italic><#9cc0d9>ʟᴜậᴛ ʟệ",
            List.of(
                "<!italic><#FFFFFF>Hãy đọc kỹ luật lệ trước khi tham gia",
                "<!italic><#FFFFFF>server, mọi người chơi phải tuân theo,",
                "<!italic><#FFFFFF>giúp server an toàn hoặc bị cấm",
                "<!italic>",
                "<!italic><#FFFFFF>Lệnh: /rules hoặc /luatle",
                "<!italic>",
                "<!italic><#a7a7a7>Nhấp để xem luật lệ"
            ),
            "rules", ""
        ));
        putIfValid(map, size, new GuideSlotItem(
            13, Material.LANTERN, "<!italic><#9cc0d9>ᴍạɴɢ хã ʜộɪ",
            List.of(
                "<!italic><#FFFFFF>Thấy cô đơn khi chơi game? Vào ngay",
                "<!italic><#FFFFFF>Discord để giao lưu, tìm đồng đội!",
                "<!italic>",
                "<!italic><#FFFFFF>Link: <#9cc0d9>dsc.gg/sgcityvn",
                "<!italic>",
                "<!italic><#a7a7a7>Nhấp để tham gia discord"
            ),
            "discord", ""
        ));
        putIfValid(map, size, new GuideSlotItem(
            14, Material.AMETHYST_SHARD, "<!italic><#9cc0d9>ʜệ ᴛʜốɴɢ ѕʜᴀʀᴅѕ",
            List.of(
                "<!italic><#FFFFFF>Kiếm shards bằng cách AFK tại",
                "<!italic><#FFFFFF>/warp afk để mua các vật phẩm như",
                "<!italic><#FFFFFF>spawners, keys...",
                "<!italic><#a7a7a7>hoặc mua rank ᴘʟᴜѕ để ủng hộ server <3",
                "<!italic>",
                "<!italic><#FFFFFF>Lệnh: /ᴀꜰᴋ hoặc /ᴡᴀʀᴘ ᴀꜰᴋ",
                "<!italic>",
                "<!italic><#a7a7a7>Nhấp để tới warp afk"
            ),
            "warp afk", ""
        ));
        putIfValid(map, size, new GuideSlotItem(
            15, Material.COMPARATOR, "<!italic><#9cc0d9>ᴄàɪ đặᴛ",
            List.of(
                "<!italic><#FFFFFF>Thay đổi một số cài đặt theo sở thích",
                "<!italic>",
                "<!italic><#FFFFFF>Lệnh: <#9cc0d9>/ᴄᴀɪᴅᴀᴛ hoặc /ѕᴇᴛᴛɪɴɢѕ",
                "<!italic>",
                "<!italic><#a7a7a7>Nhấp để mở cài đặt"
            ),
            "caidat", ""
        ));
        putIfValid(map, size, new GuideSlotItem(
            16, Material.PALE_OAK_SAPLING, "<!italic><#9cc0d9>ᴅịᴄʜ ᴄʜᴜʏểɴ ɴɢẫᴜ ɴʜɪêɴ",
            List.of(
                "<!italic><#FFFFFF>Sử dụng dịch chuyển ngẫu nhiên",
                "<!italic><#FFFFFF>để đi ra xa khỏi khu vực spawn",
                "<!italic><#FFFFFF>và xây dựng căn cứ",
                "<!italic>",
                "<!italic><#FFFFFF>Lệnh: <#9cc0d9>/ʀᴛᴘ",
                "<!italic>",
                "<!italic><#a7a7a7>Nhấp để bắt đầu cuộc phiêu lưu!"
            ),
            "rtp", ""
        ));
        return map;
    }

    private static void putIfValid(Map<Integer, GuideSlotItem> map, int size, GuideSlotItem item) {
        if (item.slot() >= 0 && item.slot() < size) {
            map.put(item.slot(), item);
        }
    }
}
