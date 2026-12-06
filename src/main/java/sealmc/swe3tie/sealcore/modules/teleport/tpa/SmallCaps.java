package sealmc.swe3tie.sealcore.modules.teleport.tpa;

import org.jetbrains.annotations.NotNull;

/**
 * Converts ASCII letters to Unicode small caps (matching SealCore GUI typography).
 */
public final class SmallCaps {

    private static final String ALPHABET = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀѕᴛᴜᴠᴡхʏᴢ";

    private SmallCaps() {
    }

    @NotNull
    public static String convert(@NotNull String input) {
        if (input.isEmpty()) return input;
        StringBuilder sb = new StringBuilder(input.length());
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c >= 'a' && c <= 'z') {
                sb.append(ALPHABET.charAt(c - 'a'));
            } else if (c >= 'A' && c <= 'Z') {
                sb.append(ALPHABET.charAt(c - 'A'));
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }
}
