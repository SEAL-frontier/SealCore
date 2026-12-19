package sealmc.swe3tie.sealcore.core.hook.economy;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExcellentCurrencyServiceTest {

    @Test
    void validatesPositiveFiniteAmounts() {
        assertTrue(ExcellentCurrencyService.isValidPositiveFinite(0.01));
        assertTrue(ExcellentCurrencyService.isValidPositiveFinite(1.0));
        assertTrue(ExcellentCurrencyService.isValidPositiveFinite(Double.MIN_VALUE));
        assertTrue(ExcellentCurrencyService.isValidPositiveFinite(1_000_000_000.0));

        assertFalse(ExcellentCurrencyService.isValidPositiveFinite(0.0));
        assertFalse(ExcellentCurrencyService.isValidPositiveFinite(-0.0));
        assertFalse(ExcellentCurrencyService.isValidPositiveFinite(-1.0));
        assertFalse(ExcellentCurrencyService.isValidPositiveFinite(Double.NaN));
        assertFalse(ExcellentCurrencyService.isValidPositiveFinite(Double.POSITIVE_INFINITY));
        assertFalse(ExcellentCurrencyService.isValidPositiveFinite(Double.NEGATIVE_INFINITY));
    }
}
