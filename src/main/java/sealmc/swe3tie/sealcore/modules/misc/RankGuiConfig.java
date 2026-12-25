package sealmc.swe3tie.sealcore.modules.misc;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Predicate;
import sealmc.swe3tie.sealcore.core.text.Strings;

/**
 * Immutable GUI configuration for {@code modules/misc/gui/rank-main.yml} and {@code rank-confirm.yml}.
 */
public record RankGuiConfig(
    @NotNull MainConfig main,
    @NotNull ConfirmConfig confirm
) {

    public record MainConfig(
        @NotNull String title,
        int size,
        @NotNull HeadItem head,
        @NotNull Map<String, RankItem> ranks
    ) {
        public MainConfig {
            ranks = Collections.unmodifiableMap(new LinkedHashMap<>(ranks));
        }
    }

    public record HeadItem(
        int slot,
        @NotNull String name,
        @NotNull String primeLabel,
        @NotNull String sparkLabel,
        @NotNull String mediaLabel,
        @NotNull String plusLabel,
        @NotNull String noneLabel,
        @NotNull List<String> lore
    ) {
        public HeadItem {
            lore = List.copyOf(lore);
        }

        @NotNull
        public String resolveRankId(@NotNull Predicate<String> hasPermission) {
            if (hasPermission.test("sealcore.prime")) {
                return "prime";
            }
            if (hasPermission.test("sealcore.spark")) {
                return "spark";
            }
            if (hasPermission.test("sealcore.media")) {
                return "media";
            }
            if (hasPermission.test("sealcore.plus")) {
                return "plus";
            }
            return "none";
        }

        @NotNull
        public String resolveRankLabel(@NotNull Predicate<String> hasPermission) {
            return switch (this.resolveRankId(hasPermission)) {
                case "prime" -> this.primeLabel;
                case "spark" -> this.sparkLabel;
                case "media" -> this.mediaLabel;
                case "plus" -> this.plusLabel;
                default -> this.noneLabel;
            };
        }

        @NotNull
        public List<String> resolveLore(@NotNull Predicate<String> hasPermission,
                                        @NotNull Map<String, RankItem> ranks) {
            String rankId = this.resolveRankId(hasPermission);
            if ("none".equals(rankId)) {
                return this.lore;
            }
            // Media shares Spark's perks rather than displaying its Discord requirement list.
            String perksId = "media".equals(rankId) ? "spark" : rankId;
            RankItem rankItem = ranks.get(perksId);
            if (rankItem == null || rankItem.lore().isEmpty()) {
                return this.lore;
            }

            List<String> rankLore = rankItem.lore();
            int perksStart = findPerksStartIndex(rankLore);
            List<String> perkLines = perksStart >= 0
                ? rankLore.subList(perksStart, rankLore.size())
                : rankLore;

            int headPerksStart = findPerksStartIndex(this.lore);
            if (headPerksStart <= 0) {
                return List.copyOf(perkLines);
            }
            List<String> combined = new ArrayList<>(headPerksStart + perkLines.size());
            combined.addAll(this.lore.subList(0, headPerksStart));
            combined.addAll(perkLines);
            return List.copyOf(combined);
        }

        private static int findPerksStartIndex(@NotNull List<String> lines) {
            for (int i = 0; i < lines.size(); i++) {
                if (lines.get(i).toLowerCase(Locale.ROOT).contains("quyền lợi")) {
                    return i;
                }
            }
            return -1;
        }
    }

    public record RankItem(
        @NotNull String packageId,
        int slot,
        @NotNull Material material,
        @NotNull String colorHex,
        @Nullable Double priceOverride,
        @NotNull String name,
        @NotNull List<String> lore,
        @NotNull List<String> footerOwned,
        @NotNull List<String> footerBuy
    ) {
        public RankItem {
            lore = List.copyOf(lore);
            footerOwned = List.copyOf(footerOwned);
            footerBuy = List.copyOf(footerBuy);
        }

        @NotNull
        public List<String> combinedLore(boolean owned) {
            List<String> footer = owned ? this.footerOwned : this.footerBuy;
            if (footer.isEmpty()) return this.lore;
            List<String> combined = new ArrayList<>(this.lore.size() + footer.size());
            combined.addAll(this.lore);
            combined.addAll(footer);
            return combined;
        }
    }

    public record ConfirmButton(
        int slot,
        @NotNull Material material,
        @NotNull String name,
        @NotNull List<String> lore
    ) {
        public ConfirmButton {
            lore = List.copyOf(lore);
        }
    }

    public record ConfirmConfig(
        @NotNull String titlePlus,
        @NotNull String titleSpark,
        @NotNull String titlePrime,
        int size,
        @NotNull ConfirmButton cancel,
        int previewSlot,
        @NotNull ConfirmButton confirm
    ) {
        @NotNull
        public String titleFor(@NotNull String packageId) {
            if ("prime".equalsIgnoreCase(packageId)) {
                return this.titlePrime;
            }
            if ("spark".equalsIgnoreCase(packageId)) {
                return this.titleSpark;
            }
            return this.titlePlus;
        }
    }

    @NotNull
    public static RankGuiConfig load(@Nullable YamlConfiguration config) {
        return load(
            config == null ? null : config.getConfigurationSection("main"),
            config == null ? null : config.getConfigurationSection("confirm")
        );
    }

    @NotNull
    public static RankGuiConfig load(@Nullable YamlConfiguration mainYaml, @Nullable YamlConfiguration confirmYaml) {
        return load((ConfigurationSection) mainYaml, (ConfigurationSection) confirmYaml);
    }

    @NotNull
    private static RankGuiConfig load(@Nullable ConfigurationSection mainSec, @Nullable ConfigurationSection confirmSec) {
        return new RankGuiConfig(loadMain(mainSec), loadConfirm(confirmSec));
    }

    private static int readSlot(@Nullable ConfigurationSection sec, int defaultZeroBased, int size) {
        if (sec == null || !sec.contains("slot")) return Math.clamp(defaultZeroBased, 0, Math.max(0, size - 1));
        return Math.clamp(sec.getInt("slot") - 1, 0, Math.max(0, size - 1));
    }

    private static int readSize(@Nullable ConfigurationSection sec, int defaultSize) {
        if (sec == null) return defaultSize;
        if (sec.contains("rows")) {
            int rows = Math.clamp(sec.getInt("rows", defaultSize / 9), 1, 6);
            return rows * 9;
        }
        int raw = sec.getInt("size", defaultSize);
        int rows = Math.clamp(Math.max(1, (raw + 8) / 9), 1, 6);
        return rows * 9;
    }

    @NotNull
    private static MainConfig loadMain(@Nullable ConfigurationSection sec) {
        String title = Strings.nonBlankOr(sec == null ? null : sec.getString("title"), "<dark_gray>ʀᴀɴᴋ");
        int size = readSize(sec, 36);

        ConfigurationSection itemsSec = sec == null ? null : sec.getConfigurationSection("items");
        ConfigurationSection headSec = itemsSec == null ? null : itemsSec.getConfigurationSection("player-head");
        ConfigurationSection headRanksSec = headSec == null ? null : headSec.getConfigurationSection("ranks");

        HeadItem head = new HeadItem(
            readSlot(headSec, 13, size),
            Strings.nonNullOr(headSec == null ? null : headSec.getString("name"), "<#9CC0D9>ʀᴀɴᴋ ʜɪệɴ ᴛạɪ: {RANK}"),
            Strings.nonNullOr(headRanksSec == null ? null : headRanksSec.getString("prime"), "<#b491ff>ᴘʀɪᴍᴇ"),
            Strings.nonNullOr(headRanksSec == null ? null : headRanksSec.getString("spark"), "<#fcaed6>ѕᴘᴀʀᴋ"),
            Strings.nonNullOr(headRanksSec == null ? null : headRanksSec.getString("media"), "<#f91954>ᴍᴇᴅɪᴀ"),
            Strings.nonNullOr(headRanksSec == null ? null : headRanksSec.getString("plus"), "<#9CC0D9>ᴘʟᴜѕ"),
            Strings.nonNullOr(headRanksSec == null ? null : headRanksSec.getString("none"), "<#a7a7a7>ᴋʜôɴɢ"),
            headSec != null && headSec.contains("lore")
                ? headSec.getStringList("lore")
                : defaultHeadLore()
        );

        Map<String, RankItem> defaults = defaultRankItems(size);
        Map<String, RankItem> ranks = new LinkedHashMap<>();
        for (Map.Entry<String, RankItem> defEntry : defaults.entrySet()) {
            String id = defEntry.getKey();
            RankItem def = defEntry.getValue();
            // Support both items.<id> (flat) and items.ranks.<id> (nested)
            ConfigurationSection rSec = itemsSec == null ? null : itemsSec.getConfigurationSection(id);
            if (rSec == null && itemsSec != null) {
                ConfigurationSection nested = itemsSec.getConfigurationSection("ranks");
                if (nested != null) rSec = nested.getConfigurationSection(id);
            }
            if (rSec == null) {
                ranks.put(id, def);
                continue;
            }
            ranks.put(id, parseRankItem(id, rSec, def, size));
        }

        // Also load any custom rank ids added under items.ranks
        if (itemsSec != null && itemsSec.getConfigurationSection("ranks") != null) {
            ConfigurationSection nested = itemsSec.getConfigurationSection("ranks");
            for (String key : nested.getKeys(false)) {
                String id = key.toLowerCase(Locale.ROOT);
                if (ranks.containsKey(id)) continue;
                ConfigurationSection rSec = nested.getConfigurationSection(key);
                if (rSec != null) {
                    ranks.put(id, parseRankItem(id, rSec, null, size));
                }
            }
        }

        return new MainConfig(title, size, head, ranks);
    }

    @NotNull
    private static RankItem parseRankItem(
        @NotNull String id,
        @NotNull ConfigurationSection rSec,
        @Nullable RankItem def,
        int size
    ) {
        int slot = readSlot(rSec, def != null ? def.slot() : 13, size);
        Material mat = MiscGuiHelper.parseMaterial(
            rSec.getString("material"),
            def != null ? def.material() : Material.LEATHER_HELMET
        );
        String colorHex = Strings.nonNullOr(rSec.getString("color"), def != null ? def.colorHex() : "#9CC0D9");
        String name = Strings.nonNullOr(rSec.getString("name"), def != null ? def.name() : "<#9CC0D9>" + id);
        List<String> lore = rSec.contains("lore")
            ? rSec.getStringList("lore")
            : (def != null ? def.lore() : List.of());
        List<String> footerOwned = rSec.contains("footer-owned")
            ? rSec.getStringList("footer-owned")
            : (def != null ? def.footerOwned() : List.of());
        List<String> footerBuy = rSec.contains("footer-buy")
            ? rSec.getStringList("footer-buy")
            : (def != null ? def.footerBuy() : List.of());
        return new RankItem(id, slot, mat, colorHex, null, name, lore, footerOwned, footerBuy);
    }

    @NotNull
    private static List<String> defaultHeadLore() {
        return List.of(
            "<#FFFFFF>Số dư coins: <#FFFF55>{BALANCE}⛃",
            "<#FFFFFF>Quyền lợi:",
            "  <#FFAA00>Tối đa 2 vị trí home",
            "  <#FFAA00>Tối đa 5 món auction/order",
            "  <#FFAA00>Thời gian chờ rtp 30 giây",
            "  <#FFAA00>Nhận 1 shard mỗi 60 giây tại warp AFK",
            "  <#FFAA00>Nhận 10 shards mỗi mạng giết"
        );
    }

    @NotNull
    private static Map<String, RankItem> defaultRankItems(int size) {
        Map<String, RankItem> map = new LinkedHashMap<>();
        map.put("plus", new RankItem(
            "plus",
            Math.min(19, size - 1),
            Material.LEATHER_HELMET,
            "#9CC0D9",
            null,
            "<#9CC0D9>ᴘʟᴜѕ",
            List.of(
                "<#FFFFFF>Xem trước tên: <#a7a7a7>[<#9CC0D9>+<#a7a7a7>] <#FFFFFF>{PLAYER}",
                "<#FFFFFF>Quyền lợi:",
                "  <#FFAA00>Tối đa 6 vị trí home",
                "  <#FFAA00>Tối đa 16 món auction/order",
                "  <#FFAA00>Miễn thời gian chờ rtp",
                "  <#FFAA00>Nhận 1 shard mỗi 45 giây tại warp AFK",
                "  <#FFAA00>Nhận 1 shard mỗi 60 giây ở mọi nơi",
                "  <#FFAA00>Nhận 15 shards mỗi mạng giết",
                "  <#FFAA00>Bay tại warp spawn/AFK",
                "  <#FFAA00>Xáo trộn tên /hide",
                "  <#FFAA00>Vị trí cao trên tab"
            ),
            List.of("<#fc5454>Bạn đã có rank này rồi"),
            List.of(
                "<#FFFFFF>Giá: <#FFFF55>{PRICE}⛃",
                "<#9CC0D9>Nhấp để mua"
            )
        ));
        map.put("spark", new RankItem(
            "spark",
            Math.min(21, size - 1),
            Material.LEATHER_HELMET,
            "#fcaed6",
            null,
            "<#fcaed6>ѕᴘᴀʀᴋ",
            List.of(
                "<#FFFFFF>Xem trước tên: <#a7a7a7>[<#fcaed6>⚡<#a7a7a7>] <#FFFFFF>{PLAYER}",
                "<#FFFFFF>Quyền lợi:",
                "  <#FFAA00>Tối đa 8 vị trí home",
                "  <#FFAA00>Tối đa 22 món auction/order",
                "  <#FFAA00>Miễn thời gian chờ rtp",
                "  <#FFAA00>Nhận 1 shard mỗi 45 giây tại warp AFK",
                "  <#FFAA00>Nhận 1 shard mỗi 45 giây ở mọi nơi",
                "  <#FFAA00>Nhận 20 shards mỗi mạng giết",
                "  <#FFAA00>Bay trong warp spawn/AFK",
                "  <#FFAA00>Xáo trộn tên /hide",
                "  <#FFAA00>Vị trí cao trên tab"
            ),
            List.of("<#fc5454>Bạn đã có rank này rồi"),
            List.of(
                "<#FFFFFF>Giá: <#FFFF55>{PRICE}⛃",
                "<#9CC0D9>Nhấp để mua"
            )
        ));
        map.put("prime", new RankItem(
            "prime",
            Math.min(23, size - 1),
            Material.LEATHER_HELMET,
            "#b491ff",
            null,
            "<#b491ff>ᴘʀɪᴍᴇ",
            List.of(
                "<#FFFFFF>Xem trước tên: <#a7a7a7>[<#b491ff>✦<#a7a7a7>] <#FFFFFF>{PLAYER}",
                "<#FFFFFF>Quyền lợi:",
                "  <#FFAA00>Tối đa 10 vị trí home",
                "  <#FFAA00>Tối đa 26 món auction / 27 đơn order",
                "  <#FFAA00>Miễn thời gian chờ rtp",
                "  <#FFAA00>Nhận 1 shard mỗi 30 giây tại warp AFK",
                "  <#FFAA00>Nhận 1 shard mỗi 30 giây ở mọi nơi",
                "  <#FFAA00>Nhận 25 shards mỗi mạng giết",
                "  <#FFAA00>Bay trong warp spawn/AFK",
                "  <#FFAA00>Xáo trộn tên /hide",
                "  <#FFAA00>Vị trí cao nhất trên tab"
            ),
            List.of("<#fc5454>Bạn đã có rank này rồi"),
            List.of(
                "<#FFFFFF>Giá: <#FFFF55>{PRICE}⛃",
                "<#9CC0D9>Nhấp để mua"
            )
        ));
        map.put("media", new RankItem(
            "media",
            Math.min(25, size - 1),
            Material.LEATHER_HELMET,
            "#f91954",
            null,
            "<#f91954>ᴍᴇᴅɪᴀ",
            List.of(
                "<#FFFFFF>Xem trước tên: <#a7a7a7>[<#f91954>📹<#a7a7a7>] <#FFFFFF>{PLAYER}",
                "<#FFFFFF>Quyền lợi: <#FFAA00>Tất cả quyền lợi của <#fcaed6>ѕᴘᴀʀᴋ",
                "<#FFFFFF>Yêu cầu (chỉ cần 1):",
                "  <#FFAA00>Trung bình 15 viewers stream Youtube",
                "  <#FFAA00>Trung bình 25 viewers stream Tiktok",
                "  <#FFAA00>10K views video Youtube",
                "  <#FFAA00>15K views video Tiktok",
                "  <#FFAA00>Có IP trên màn hình"
            ),
            List.of("<#fc5454>Bạn đã có rank này rồi"),
            List.of(
                "<#FFFFFF>Tạo ticket trong Discord để có rank",
                "<#9CC0D9>Nhấp để tham gia Discord"
            )
        ));
        return map;
    }

    @NotNull
    private static ConfirmConfig loadConfirm(@Nullable ConfigurationSection sec) {
        String titlePlus = Strings.nonBlankOr(sec == null ? null : sec.getString("title-plus"), "<dark_gray>ᴍᴜᴀ ᴘʟᴜѕ");
        String titleSpark = Strings.nonBlankOr(sec == null ? null : sec.getString("title-spark"), "<dark_gray>ᴍᴜᴀ ѕᴘᴀʀᴋ");
        String titlePrime = Strings.nonBlankOr(sec == null ? null : sec.getString("title-prime"), "<dark_gray>ᴍᴜᴀ ᴘʀɪᴍᴇ");
        int size = readSize(sec, 27);

        ConfigurationSection itemsSec = sec == null ? null : sec.getConfigurationSection("items");
        ConfirmButton cancel = loadConfirmButton(
            itemsSec == null ? null : itemsSec.getConfigurationSection("cancel"),
            size,
            11,
            Material.RED_STAINED_GLASS_PANE,
            "<#FF5555>ʜủʏ ʙỏ",
            List.of("<#FFFFFF>Nhấp để quay lại")
        );
        ConfigurationSection previewSec = itemsSec == null ? null : itemsSec.getConfigurationSection("preview");
        int previewSlot = previewSec != null
            ? readSlot(previewSec, 13, size)
            : (itemsSec != null && itemsSec.contains("preview-slot")
                ? Math.clamp(itemsSec.getInt("preview-slot") - 1, 0, Math.max(0, size - 1))
                : Math.min(13, size - 1));
        ConfirmButton confirm = loadConfirmButton(
            itemsSec == null ? null : itemsSec.getConfigurationSection("confirm"),
            size,
            15,
            Material.LIME_STAINED_GLASS_PANE,
            "<#55FF55>хáᴄ ɴʜậɴ",
            List.of("<#FFFFFF>Nhấp để xác nhận mua với giá <#FFFF55>{PRICE}")
        );
        return new ConfirmConfig(titlePlus, titleSpark, titlePrime, size, cancel, previewSlot, confirm);
    }

    @NotNull
    private static ConfirmButton loadConfirmButton(
        @Nullable ConfigurationSection sec,
        int size,
        int defaultSlot,
        @NotNull Material defaultMat,
        @NotNull String defaultName,
        @NotNull List<String> defaultLore
    ) {
        if (sec == null) {
            return new ConfirmButton(Math.min(defaultSlot, size - 1), defaultMat, defaultName, defaultLore);
        }
        int slot = readSlot(sec, defaultSlot, size);
        Material mat = MiscGuiHelper.parseMaterial(sec.getString("material"), defaultMat);
        String name = Strings.nonNullOr(sec.getString("name"), defaultName);
        List<String> lore = sec.contains("lore") ? sec.getStringList("lore") : defaultLore;
        return new ConfirmButton(slot, mat, name, lore);
    }

    }
