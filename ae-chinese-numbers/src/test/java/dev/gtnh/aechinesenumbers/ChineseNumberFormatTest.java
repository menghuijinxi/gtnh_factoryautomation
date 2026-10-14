package dev.gtnh.aechinesenumbers;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.Random;

import org.junit.Test;

public class ChineseNumberFormatTest {

    @Test
    public void usesChineseUnitThresholdsAndDropsTrailingZero() {
        assertEquals("0", ChineseNumberFormat.format(0));
        assertEquals("1", ChineseNumberFormat.format(1));
        assertEquals("9999", ChineseNumberFormat.format(9_999));
        assertEquals("1万", ChineseNumberFormat.format(10_000));
        assertEquals("11.1万", ChineseNumberFormat.format(111_000));
        assertEquals("100万", ChineseNumberFormat.format(1_000_000));
        assertEquals("9999.9万", ChineseNumberFormat.format(99_999_999));
        assertEquals("1亿", ChineseNumberFormat.format(100_000_000));
        assertEquals("9999.9亿", ChineseNumberFormat.format(999_999_999_999L));
        assertEquals("1兆", ChineseNumberFormat.format(1_000_000_000_000L));
        assertEquals("9999.9兆", ChineseNumberFormat.format(9_999_999_999_999_999L));
        assertEquals("1京", ChineseNumberFormat.format(10_000_000_000_000_000L));
    }

    @Test
    public void truncatesAndHandlesBothLongExtremesWithoutOverflow() {
        assertEquals("1万", ChineseNumberFormat.format(10_999));
        assertEquals("1.1万", ChineseNumberFormat.format(11_999));
        assertEquals("-1.1万", ChineseNumberFormat.format(-11_999));
        assertEquals("922.3京", ChineseNumberFormat.format(Long.MAX_VALUE));
        assertEquals("-922.3京", ChineseNumberFormat.format(Long.MIN_VALUE));
    }

    @Test
    public void formattedValueNeverOverstatesInventoryAndLosesLessThanOneTenthOfAUnit() {
        Random random = new Random(1073);
        for (int i = 0; i < 10_000; i++) {
            long original = random.nextLong() & Long.MAX_VALUE;
            String formatted = ChineseNumberFormat.format(original);
            int exponent = "万亿兆京".indexOf(formatted.charAt(formatted.length() - 1));
            if (exponent < 0) {
                assertEquals(Long.toString(original), formatted);
                continue;
            }
            BigInteger unit = BigInteger.TEN.pow((exponent + 1) * 4);
            BigInteger shown = new BigDecimal(formatted.substring(0, formatted.length() - 1))
                .multiply(new BigDecimal(unit))
                .toBigIntegerExact();
            BigInteger difference = BigInteger.valueOf(original)
                .subtract(shown);
            assertTrue(difference.signum() >= 0);
            assertTrue(difference.compareTo(unit.divide(BigInteger.TEN)) < 0);
        }
    }

    @Test
    public void leavesCraftLabelsAndOtherUnitsToTheirOriginalRenderer() {
        assertFalse(ChineseNumberFormat.hasChineseUnit(null));
        assertFalse(ChineseNumberFormat.hasChineseUnit(""));
        assertFalse(ChineseNumberFormat.hasChineseUnit("Craft"));
        assertFalse(ChineseNumberFormat.hasChineseUnit("111k"));
        assertFalse(ChineseNumberFormat.hasChineseUnit("123L"));
        for (long value : new long[] { 10_000, 100_000_000, 1_000_000_000_000L, Long.MAX_VALUE }) {
            assertTrue(ChineseNumberFormat.hasChineseUnit(ChineseNumberFormat.format(value)));
        }
    }

    @Test
    public void measuredTextFitsInsideASlotForEveryFontModeAndOutlineStyle() {
        for (int width = 1; width <= 100; width++) {
            for (boolean small : new boolean[] { true, false }) {
                for (boolean outlined : new boolean[] { true, false }) {
                    float scale = NumberLayout.scale(width, small, outlined);
                    assertTrue(scale > 0);
                    assertTrue(scale <= (small ? 0.5f : 0.85f));
                    assertTrue((width + (outlined ? 2 : 1)) * scale <= 16.00001f);
                }
            }
        }
    }
}
