package sealmc.swe3tie.sealcore.modules.order;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderEnchantmentCodecTest {

    @Test
    void encodesAndDecodesCanonically() {
        Map<String, Integer> raw = new LinkedHashMap<>();
        raw.put("minecraft:unbreaking", 3);
        raw.put("Minecraft:Efficiency", 5);
        raw.put("minecraft:invalid", 0);

        String encoded = OrderEnchantmentCodec.encode(raw);
        assertEquals("minecraft:efficiency=5;minecraft:unbreaking=3", encoded);

        Map<String, Integer> decoded = OrderEnchantmentCodec.decode(encoded);
        assertEquals(Map.of("minecraft:efficiency", 5, "minecraft:unbreaking", 3), decoded);
    }

    @Test
    void matchesExactRegardlessOfInsertionOrder() {
        Map<String, Integer> a = Map.of("minecraft:efficiency", 5, "minecraft:mending", 1);
        Map<String, Integer> b = new LinkedHashMap<>();
        b.put("minecraft:mending", 1);
        b.put("minecraft:efficiency", 5);
        assertTrue(OrderEnchantmentCodec.matchesExact(a, b));
        assertFalse(OrderEnchantmentCodec.matchesExact(a, Map.of("minecraft:efficiency", 4, "minecraft:mending", 1)));
        assertFalse(OrderEnchantmentCodec.matchesExact(a, Map.of()));
    }

    @Test
    void formatsKeysAndRomanNumerals() {
        assertEquals("Sharpness", OrderEnchantmentCodec.formatKeyName("minecraft:sharpness"));
        assertEquals("Silk Touch", OrderEnchantmentCodec.formatKeyName("minecraft:silk_touch"));
        assertEquals("I", OrderEnchantmentCodec.toRoman(1));
        assertEquals("III", OrderEnchantmentCodec.toRoman(3));
        assertEquals("IV", OrderEnchantmentCodec.toRoman(4));
        assertEquals("V", OrderEnchantmentCodec.toRoman(5));
        assertEquals("X", OrderEnchantmentCodec.toRoman(10));
    }
}
