package sealmc.swe3tie.sealcore.core.lang;

import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import sealmc.swe3tie.sealcore.core.config.ConfigException;
import sealmc.swe3tie.sealcore.core.config.ConfigService;
import sealmc.swe3tie.sealcore.core.config.CoreSettings;
import sealmc.swe3tie.sealcore.core.config.YamlFile;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.logging.Level;

/**
 * Loads {@code languages/<lang>.yml} with {@code en.yml} as the fallback for every missing key,
 * and renders messages with MiniMessage.
 * <p>
 * Callers add placeholders as {@link TagResolver}s. Placeholders can be formatted as
 * {@code {NAME}} or {@code <name>} in messages, and {@code {PREFIX}} resolves from {@code core.prefix}.
 * Rendering and sending are thread-safe.
 */
public final class LangService {

    public static final String FALLBACK = "en.yml";
    /** Language files shipped in the jar; each is extracted and kept up to date. */
    public static final List<String> BUNDLED = List.of("en.yml", "vi.yml");

    private static final MiniMessage MINI = MiniMessage.miniMessage();
    private static final LegacyComponentSerializer LEGACY_SECTION = LegacyComponentSerializer.builder()
        .character('§')
        .hexColors()
        .useUnusualXRepeatedCharacterHexFormat()
        .build();
    private static final LegacyComponentSerializer LEGACY_AMPERSAND = LegacyComponentSerializer.builder()
        .character('&')
        .hexColors()
        .useUnusualXRepeatedCharacterHexFormat()
        .build();

    private final JavaPlugin plugin;

    private volatile Snapshot snapshot = new Snapshot(Map.of(), Map.of(), TagResolver.empty(), false);
    private volatile BiFunction<Player, String, String> placeholderParser = (player, text) -> text;

    private record Snapshot(Map<String, List<String>> selected, Map<String, List<String>> fallback,
                            TagResolver builtins, boolean parsePlaceholders) {
    }

    public LangService(@NotNull JavaPlugin plugin) {
        this.plugin = plugin;
    }

    /** Hook used to resolve PlaceholderAPI placeholders for player viewers. */
    public void setPlaceholderParser(@NotNull BiFunction<Player, String, String> parser) {
        this.placeholderParser = parser;
    }

    public void load(@NotNull CoreSettings settings) throws ConfigException {
        Path folder = this.plugin.getDataFolder().toPath().resolve("languages").normalize();

        // Extract and update every bundled language so admins see all available translations.
        Map<String, YamlConfiguration> loaded = new HashMap<>();
        for (String name : BUNDLED) {
            YamlFile file = new YamlFile(folder.resolve(name), ConfigService.resource(this.plugin, "languages/" + name));
            loaded.put(name, file.load());
        }

        YamlConfiguration fallback = loaded.get(FALLBACK);
        YamlConfiguration selected = findBundled(loaded, settings.lang());
        if (selected == null) {
            Path custom = folder.resolve(settings.lang()).normalize();
            if (!custom.startsWith(folder) || custom.equals(folder)) {
                this.plugin.getLogger().warning("Invalid language path '" + settings.lang() + "', using " + FALLBACK);
                selected = fallback;
            } else if (Files.exists(custom)) {
                selected = new YamlFile(custom, null).load();
            } else {
                this.plugin.getLogger().warning("Language file languages/" + settings.lang() + " not found, using " + FALLBACK);
                selected = fallback;
            }
        }

        // Last resort: the en.yml inside the jar, in case the one on disk was gutted.
        Map<String, List<String>> fallbackMessages = flatten(fallback);
        flatten(loadJarFallback()).forEach(fallbackMessages::putIfAbsent);

        Map<String, List<String>> selectedMessages = flatten(selected);
        TagResolver builtins = buildBuiltins(selectedMessages, fallbackMessages);
        this.snapshot = new Snapshot(selectedMessages, fallbackMessages, builtins, settings.parsePlaceholdersInMessages());
    }

    @Nullable
    private static YamlConfiguration findBundled(@NotNull Map<String, YamlConfiguration> loaded, @NotNull String name) {
        YamlConfiguration exact = loaded.get(name);
        if (exact != null) return exact;
        String lower = name.toLowerCase(Locale.ROOT);
        for (Map.Entry<String, YamlConfiguration> entry : loaded.entrySet()) {
            if (entry.getKey().toLowerCase(Locale.ROOT).equals(lower)) {
                return entry.getValue();
            }
        }
        return null;
    }

    @NotNull
    static TagResolver buildBuiltins(@NotNull Map<String, List<String>> selected,
                                     @NotNull Map<String, List<String>> fallback) {
        List<String> prefixLines = selected.get("core.prefix");
        if (prefixLines == null) prefixLines = fallback.get("core.prefix");
        if (isEmptyLines(prefixLines)) {
            return Placeholder.component("prefix", Component.empty());
        }
        String rawPrefix = String.join("\n", prefixLines);
        Component prefix = renderLine(rawPrefix, null, TagResolver.empty());
        return Placeholder.component("prefix", prefix);
    }

    /** Raw MiniMessage lines for a key; never null, a missing key yields a visible marker. */
    @NotNull
    public List<String> raw(@NotNull String key) {
        Snapshot s = this.snapshot;
        List<String> lines = s.selected.get(key);
        if (lines == null) lines = s.fallback.get(key);
        if (lines == null) return List.of("<red>Missing message: " + key);
        return lines;
    }

    public boolean has(@NotNull String key) {
        Snapshot s = this.snapshot;
        return s.selected.containsKey(key) || s.fallback.containsKey(key);
    }

    /** Returns {@code true} when the configured message is blank ({@code ''} or {@code []}). */
    public boolean isEmpty(@NotNull String key) {
        return isEmptyLines(this.raw(key));
    }

    static boolean isEmptyLines(@Nullable List<String> lines) {
        return lines == null || lines.isEmpty() || (lines.size() == 1 && lines.getFirst().isEmpty());
    }

    /**
     * Replaces curly-brace placeholders {@code {NAME}} with MiniMessage tags {@code <name>}
     * so templates can use {@code {PLAYER}}, {@code {AMOUNT}}, etc.
     */
    @NotNull
    static String convertBraces(@NotNull String text) {
        int len = text.length();
        int openIdx = text.indexOf('{');
        if (openIdx < 0) return text;

        StringBuilder sb = new StringBuilder(len + 16);
        int cursor = 0;
        while (openIdx >= 0) {
            int closeIdx = text.indexOf('}', openIdx + 1);
            if (closeIdx < 0) break;

            sb.append(text, cursor, openIdx);
            String inner = text.substring(openIdx + 1, closeIdx);
            int nestedOpen = inner.lastIndexOf('{');
            if (nestedOpen >= 0) {
                sb.append('{').append(inner, 0, nestedOpen);
                openIdx = openIdx + 1 + nestedOpen;
                cursor = openIdx;
                continue;
            }
            if (!inner.isEmpty() && isTagIdentifier(inner)) {
                sb.append('<').append(inner.toLowerCase(Locale.ROOT)).append('>');
            } else {
                sb.append('{').append(inner).append('}');
            }
            cursor = closeIdx + 1;
            openIdx = text.indexOf('{', cursor);
        }
        sb.append(text, cursor, len);
        return sb.toString();
    }

    private static boolean isTagIdentifier(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!Character.isLetterOrDigit(c) && c != '_' && c != '-') return false;
        }
        return true;
    }

    @NotNull
    static Component renderLine(@NotNull String rawLine,
                                @Nullable Function<String, String> papiParser,
                                @NotNull TagResolver resolver) {
        String text = convertBraces(rawLine);
        if (papiParser == null || text.indexOf('%') < 0) {
            return MINI.deserialize(text, resolver);
        }

        StringBuilder sb = new StringBuilder(text.length());
        List<TagResolver> papiResolvers = new ArrayList<>();
        int cursor = 0;
        int open = text.indexOf('%');
        while (open >= 0) {
            int close = findClosingPercent(text, open + 1);
            if (close < 0) break;

            String token = text.substring(open, close + 1);
            String resolved = papiParser.apply(token);
            if (resolved == null || resolved.equals(token)) {
                sb.append(text, cursor, open + 1);
                cursor = open + 1;
                open = text.indexOf('%', cursor);
                continue;
            }

            sb.append(text, cursor, open);
            int activeQuote = insideTagQuote(sb);
            if (activeQuote >= 0) {
                sb.append(escapeAttributeValue(resolved, activeQuote, isHoverTextTag(sb)));
            } else {
                String tag = "__papi_" + papiResolvers.size();
                sb.append('<').append(tag).append('>');
                papiResolvers.add(Placeholder.component(tag, parsePapiComponent(resolved)));
            }
            cursor = close + 1;
            open = text.indexOf('%', cursor);
        }
        sb.append(text, cursor, text.length());

        TagResolver combined = papiResolvers.isEmpty()
            ? resolver
            : TagResolver.resolver(TagResolver.resolver(papiResolvers), resolver);
        return MINI.deserialize(sb.toString(), combined);
    }

    private static int findClosingPercent(@NotNull String text, int start) {
        for (int i = start; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n' || c == '\r') return -1;
            if (c == '%') return i;
        }
        return -1;
    }

    /**
     * Returns {@code -1} when outside a MiniMessage tag, {@code 0} when inside an unquoted tag,
     * or the quote character ({@code '} / {@code "}) when inside a quoted tag attribute.
     */
    private static int insideTagQuote(@NotNull CharSequence text) {
        boolean inTag = false;
        int quote = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length()) {
                i++;
                continue;
            }
            if (!inTag) {
                if (c == '<' && i + 1 < text.length()) {
                    char next = text.charAt(i + 1);
                    if (Character.isLetter(next) || next == '/' || next == '!' || next == '#') {
                        inTag = true;
                        quote = 0;
                    }
                }
            } else if (quote != 0) {
                if (c == quote) quote = 0;
            } else {
                if (c == '\'' || c == '"') {
                    quote = c;
                } else if (c == '>') {
                    inTag = false;
                }
            }
        }
        return inTag ? quote : -1;
    }

    /**
     * Escapes a resolved placeholder placed inside a MiniMessage tag attribute.
     * {@code hover:show_text} parses its argument through MiniMessage a second time, so backslashes
     * must be escaped twice and {@code <} must be escaped as {@code \<}; single-pass attributes such
     * as {@code click:...} only need backslash and active-quote escaping.
     */
    @NotNull
    private static String escapeAttributeValue(@NotNull String resolved, int activeQuote, boolean nestedMiniMessage) {
        String escaped = resolved.replace("\\", nestedMiniMessage ? "\\\\\\\\" : "\\\\");
        if (activeQuote == '\'') {
            escaped = escaped.replace("'", "\\'");
        } else if (activeQuote == '"') {
            escaped = escaped.replace("\"", "\\\"");
        } else {
            escaped = escaped.replace("'", "\\'").replace("\"", "\\\"");
        }
        if (nestedMiniMessage) {
            escaped = escaped.replace("<", "\\<");
        }
        return escaped;
    }

    private static boolean isHoverTextTag(@NotNull CharSequence text) {
        int tagStart = -1;
        for (int i = text.length() - 1; i >= 0; i--) {
            char c = text.charAt(i);
            if (c == '<' && (i == 0 || text.charAt(i - 1) != '\\')) {
                tagStart = i;
                break;
            }
        }
        if (tagStart < 0) return false;
        String tail = text.subSequence(tagStart + 1, text.length()).toString().toLowerCase(Locale.ROOT);
        return tail.startsWith("hover:show_text:");
    }

    @NotNull
    static Component parsePapiComponent(@NotNull String resolved) {
        if (resolved.isEmpty()) return Component.empty();
        boolean hasSection = resolved.indexOf('§') >= 0;
        boolean hasAmpersand = resolved.indexOf('&') >= 0;
        if (hasSection && hasAmpersand) {
            return LEGACY_SECTION.deserialize(LEGACY_SECTION.serialize(LEGACY_AMPERSAND.deserialize(resolved)));
        }
        if (hasSection) return LEGACY_SECTION.deserialize(resolved);
        if (hasAmpersand) return LEGACY_AMPERSAND.deserialize(resolved);
        return Component.text(resolved);
    }

    @Nullable
    private Function<String, String> papiResolver(@NotNull Snapshot s, @Nullable Audience viewer) {
        if (!s.parsePlaceholders || !(viewer instanceof Player player)) return null;
        BiFunction<Player, String, String> parser = this.placeholderParser;
        return token -> parser.apply(player, token);
    }

    /** Renders a message into components, one per line. Empty messages yield an empty list. */
    @NotNull
    public List<Component> render(@NotNull String key, @Nullable Audience viewer, @NotNull TagResolver... resolvers) {
        List<String> lines = this.raw(key);
        if (isEmptyLines(lines)) return List.of();

        Snapshot s = this.snapshot;
        TagResolver all = TagResolver.resolver(TagResolver.resolver(resolvers), s.builtins);
        Function<String, String> papi = this.papiResolver(s, viewer);
        List<Component> out = new ArrayList<>(lines.size());
        for (String rawLine : lines) {
            out.add(renderLine(rawLine, papi, all));
        }
        return out;
    }

    /** Renders a single-line message (multi-line messages are joined with newlines). */
    @NotNull
    public Component component(@NotNull String key, @Nullable Audience viewer, @NotNull TagResolver... resolvers) {
        List<Component> rendered = this.render(key, viewer, resolvers);
        return rendered.isEmpty() ? Component.empty() : Component.join(JoinConfiguration.newlines(), rendered);
    }

    /** Renders a message or returns {@code null} when the message is empty ({@code ''}). */
    @Nullable
    public Component componentOrNull(@NotNull String key, @Nullable Audience viewer, @NotNull TagResolver... resolvers) {
        List<Component> rendered = this.render(key, viewer, resolvers);
        return rendered.isEmpty() ? null : Component.join(JoinConfiguration.newlines(), rendered);
    }

    /** Parses arbitrary MiniMessage (e.g. from a module config) with the built-in tags. */
    @NotNull
    public Component parse(@NotNull String text, @Nullable Audience viewer, @NotNull TagResolver... resolvers) {
        Snapshot s = this.snapshot;
        TagResolver all = TagResolver.resolver(TagResolver.resolver(resolvers), s.builtins);
        return renderLine(text, this.papiResolver(s, viewer), all);
    }

    public void send(@NotNull CommandSender sender, @NotNull String key, @NotNull TagResolver... resolvers) {
        for (Component line : this.render(key, sender, resolvers)) sender.sendMessage(line);
    }

    public void sendActionBar(@NotNull Player player, @NotNull String key, @NotNull TagResolver... resolvers) {
        Component message = this.componentOrNull(key, player, resolvers);
        if (message != null) player.sendActionBar(message);
    }

    // ------------------------------------------------------------------------------------------

    @Nullable
    private YamlConfiguration loadJarFallback() {
        try (InputStream in = this.plugin.getResource("languages/" + FALLBACK)) {
            if (in == null) return null;
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.load(new InputStreamReader(in, StandardCharsets.UTF_8));
            return yaml;
        } catch (Exception e) {
            this.plugin.getLogger().log(Level.WARNING, "Could not read bundled " + FALLBACK, e);
            return null;
        }
    }

    /** Flattens a YAML tree into dotted keys mapped to message lines. */
    @NotNull
    static Map<String, List<String>> flatten(@Nullable ConfigurationSection section) {
        Map<String, List<String>> out = new HashMap<>();
        if (section == null) return out;
        for (String key : section.getKeys(true)) {
            if (section.isConfigurationSection(key) || YamlFile.VERSION_KEY.equals(key)) continue;
            if (section.isList(key)) {
                out.put(key, List.copyOf(section.getStringList(key)));
            } else {
                Object value = section.get(key);
                if (value != null) out.put(key, List.of(String.valueOf(value)));
            }
        }
        return out;
    }
}
