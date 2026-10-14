package dev.gtnh.aechinesenumbers;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.text.NumberFormat;
import java.util.Arrays;
import java.util.Locale;
import java.util.Random;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Test;

public class ChineseTooltipFormatTest {

    @Test
    public void preservesEveryDigitThroughLongBoundariesAndSparseGroups() {
        assertEquals("1万2123", ChineseTooltipFormat.format(12123));
        assertEquals("1亿2345万6789", ChineseTooltipFormat.format(123456789));
        assertEquals("1兆1", ChineseTooltipFormat.format(1000000000001L));
        assertEquals("1亿1万1", ChineseTooltipFormat.format(100010001L));
        assertEquals("922京3372兆368亿5477万5807", ChineseTooltipFormat.format(Long.MAX_VALUE));
        assertEquals("-922京3372兆368亿5477万5808", ChineseTooltipFormat.format(Long.MIN_VALUE));
        Random random = new Random(12123);
        for (int i = 0; i < 10000; i++) {
            long number = random.nextLong();
            String text = ChineseTooltipFormat.format(number);
            Matcher groups = Pattern.compile("([0-9]+)([京兆亿万]?)")
                .matcher(text);
            BigInteger recovered = BigInteger.ZERO;
            while (groups.find()) {
                int exponent = Arrays.asList("", "万", "亿", "兆", "京")
                    .indexOf(groups.group(2)) * 4;
                recovered = recovered.add(new BigInteger(groups.group(1)).multiply(BigInteger.TEN.pow(exponent)));
            }
            if (text.startsWith("-")) recovered = recovered.negate();
            assertEquals(BigInteger.valueOf(number), recovered);
        }
    }

    @Test
    public void preservesFractionsRoundingAndIndependentFormatterState() {
        assertEquals("1万2123.4500", ChineseTooltipFormat.regroup("12,123.4500"));
        assertEquals("1万0.5", ChineseTooltipFormat.regroup("10000.5"));
        assertEquals("-1亿2345万6789.125", ChineseTooltipFormat.regroup("-123,456,789.125"));
        assertEquals("1234京5678兆9012亿3456万7890", ChineseTooltipFormat.format(new BigInteger("12345678901234567890")));
        NumberFormat one = ChineseTooltipFormat.create();
        NumberFormat two = ChineseTooltipFormat.create();
        one.setMaximumFractionDigits(1);
        assertEquals("1万2123.5", one.format(12123.456));
        assertEquals("1万2123.456", two.format(12123.456));
        assertEquals("922京3372兆368亿5477万5807", two.format(Long.MAX_VALUE));
        assertEquals(
            "12,123.456",
            NumberFormat.getNumberInstance(Locale.US)
                .format(12123.456));
        assertEquals("11.1万", ChineseNumberFormat.format(new BigDecimal("111234.567")));
    }

    @Test
    public void doesNotChangeTemplateNamesOrInputArguments() {
        Object[] arguments = { "Water 12,123", Long.MAX_VALUE };
        Object[] original = arguments.clone();
        assertEquals(
            "Water 12,123, 922京3372兆368亿5477万5807 mB",
            ChineseTooltipFormat.formatCommaIntegers("%s, %,d mB", arguments));
        assertArrayEquals(original, arguments);
        assertEquals(
            "1万2123 / 1亿2345万6789 mB",
            ChineseTooltipFormat.formatCommaIntegers("%,d / %,d mB", new Object[] { 12123, 123456789 }));
    }

    @Test
    public void onlyConvertsTooltipBodiesAndKeepsFormattingAndIdentifiers() {
        assertEquals(
            Arrays.asList("Water 12,123", "§7库存：§a1万2123 / 1亿2345万6789 mB"),
            TooltipTextFormat.formatLines(Arrays.asList("Water 12,123", "§7库存：§a12,123 / 123456789 mB")));
        assertEquals("1万2123L", TooltipTextFormat.formatLine("12123L"));
        for (String text : new String[] { "mod:machine_12345", "1.2E12345", "版本 1.12345", "12345abc", "0x12345",
            "1万2123", "§z12345§Z", "Machine 12,123§h" }) {
            assertEquals(text, TooltipTextFormat.formatLine(text));
        }
    }
}
