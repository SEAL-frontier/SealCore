package sealmc.swe3tie.sealcore.modules.discord;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.security.SecureRandom;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Pure in-memory one-time link code manager (thread-safe, unit-testable without Bukkit).
 */
public final class DiscordLinkService {

    private static final String ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RANDOM = new SecureRandom();

    public record PendingCode(@NotNull String code, @NotNull UUID playerUuid, @NotNull String playerName, long expiresAtMs) {
        public boolean isExpired(long nowMs) {
            return nowMs >= this.expiresAtMs;
        }
    }

    private final ConcurrentMap<String, PendingCode> codesByCode = new ConcurrentHashMap<>();
    private final ConcurrentMap<UUID, String> activeCodeByPlayer = new ConcurrentHashMap<>();

    @NotNull
    public PendingCode issueCode(@NotNull UUID playerUuid, @NotNull String playerName,
                                 int length, long expireSeconds, long nowMs) {
        this.purgeExpired(nowMs);
        String old = this.activeCodeByPlayer.remove(playerUuid);
        if (old != null) {
            this.codesByCode.remove(old);
        }

        int safeLength = Math.clamp(length, 4, 12);
        String code;
        do {
            code = generateCode(safeLength);
        } while (this.codesByCode.containsKey(code));

        PendingCode pending = new PendingCode(code, playerUuid, playerName, nowMs + Math.max(1L, expireSeconds) * 1000L);
        this.codesByCode.put(code, pending);
        this.activeCodeByPlayer.put(playerUuid, code);
        return pending;
    }

    @Nullable
    public PendingCode consumeCode(@NotNull String rawCode, long nowMs) {
        this.purgeExpired(nowMs);
        String normalized = rawCode.trim().toUpperCase(Locale.ROOT);
        PendingCode pending = this.codesByCode.remove(normalized);
        if (pending == null) return null;
        this.activeCodeByPlayer.remove(pending.playerUuid(), normalized);
        return pending.isExpired(nowMs) ? null : pending;
    }

    public void restoreCode(@NotNull PendingCode pending, long nowMs) {
        if (pending.isExpired(nowMs)) return;
        this.codesByCode.putIfAbsent(pending.code(), pending);
        this.activeCodeByPlayer.putIfAbsent(pending.playerUuid(), pending.code());
    }

    public void purgeExpired(long nowMs) {
        for (PendingCode entry : this.codesByCode.values()) {
            if (entry.isExpired(nowMs)) {
                this.codesByCode.remove(entry.code(), entry);
                this.activeCodeByPlayer.remove(entry.playerUuid(), entry.code());
            }
        }
    }

    public void clearAll() {
        this.codesByCode.clear();
        this.activeCodeByPlayer.clear();
    }

    @NotNull
    static String generateCode(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
        }
        return sb.toString();
    }
}
