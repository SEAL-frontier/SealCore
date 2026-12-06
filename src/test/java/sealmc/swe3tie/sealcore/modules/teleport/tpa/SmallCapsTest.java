package sealmc.swe3tie.sealcore.modules.teleport.tpa;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SmallCapsTest {

    @Test
    void convertsAsciiLettersAndPreservesNumbersAndUnderscores() {
        assertEquals("", SmallCaps.convert(""));
        assertEquals("ѕᴡᴇ3ᴛɪᴇ", SmallCaps.convert("swe3tie"));
        assertEquals("ѕᴡᴇ3ᴛɪᴇ", SmallCaps.convert("Swe3Tie"));
        assertEquals("ᴘʟᴀʏᴇʀ_123", SmallCaps.convert("Player_123"));
        assertEquals("ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀѕᴛᴜᴠᴡхʏᴢ", SmallCaps.convert("abcdefghijklmnopqrstuvwxyz"));
        assertEquals("ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀѕᴛᴜᴠᴡхʏᴢ", SmallCaps.convert("ABCDEFGHIJKLMNOPQRSTUVWXYZ"));
    }
}
