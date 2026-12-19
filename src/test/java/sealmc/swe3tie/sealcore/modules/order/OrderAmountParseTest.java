package sealmc.swe3tie.sealcore.modules.order;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class OrderAmountParseTest {

    @Test
    void parsesValidIntegersAndShorthand() {
        assertEquals(1, OrderService.parsePositiveIntAmount("1"));
        assertEquals(64, OrderService.parsePositiveIntAmount("64"));
        assertEquals(1_000, OrderService.parsePositiveIntAmount("1k"));
        assertEquals(2_500, OrderService.parsePositiveIntAmount("2.5K"));
        assertEquals(1_000_000, OrderService.parsePositiveIntAmount("1m"));
        assertEquals(1_250_000, OrderService.parsePositiveIntAmount("1.25M"));
    }

    @Test
    void rejectsInvalidZeroNegativeFractionalAndOverflow() {
        assertNull(OrderService.parsePositiveIntAmount(null));
        assertNull(OrderService.parsePositiveIntAmount(""));
        assertNull(OrderService.parsePositiveIntAmount("   "));
        assertNull(OrderService.parsePositiveIntAmount("0"));
        assertNull(OrderService.parsePositiveIntAmount("-5"));
        assertNull(OrderService.parsePositiveIntAmount("1.5"));
        assertNull(OrderService.parsePositiveIntAmount("abc"));
        assertNull(OrderService.parsePositiveIntAmount("999b"));
    }
}
