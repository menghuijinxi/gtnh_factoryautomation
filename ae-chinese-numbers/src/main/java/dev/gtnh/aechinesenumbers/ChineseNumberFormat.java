package dev.gtnh.aechinesenumbers;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;

/** Base-10,000 quantities, truncated to one decimal without floating-point rounding or overflow. */
public final class ChineseNumberFormat {

    private static final long[] DIVISORS = { 10_000L, 100_000_000L, 1_000_000_000_000L, 10_000_000_000_000_000L };
    private static final String[] UNITS = { "万", "亿", "兆", "京" };

    private ChineseNumberFormat() {}

    public static String format(Number number) {
        if (number instanceof Byte || number instanceof Short || number instanceof Integer || number instanceof Long) {
            return format(number.longValue());
        }
        BigDecimal value = number instanceof BigDecimal ? (BigDecimal) number
            : number instanceof BigInteger ? new BigDecimal((BigInteger) number)
                : BigDecimal.valueOf(number.doubleValue());
        int unit = DIVISORS.length - 1;
        while (unit >= 0 && value.abs()
            .compareTo(BigDecimal.valueOf(DIVISORS[unit])) < 0) unit--;
        if (unit < 0) return value.stripTrailingZeros()
            .toPlainString();
        return value.divide(BigDecimal.valueOf(DIVISORS[unit]), 1, RoundingMode.DOWN)
            .stripTrailingZeros()
            .toPlainString() + UNITS[unit];
    }

    public static String format(long number) {
        // Work in the negative half of long so even Long.MIN_VALUE has a representable magnitude.
        long negative = number > 0 ? -number : number;
        int unit = DIVISORS.length - 1;
        while (unit >= 0 && negative > -DIVISORS[unit]) {
            unit--;
        }
        if (unit < 0) return Long.toString(number);

        long divisor = DIVISORS[unit];
        long whole = -(negative / divisor);
        long tenth = -(negative % divisor) / (divisor / 10);
        return (number < 0 ? "-" : "") + whole + (tenth == 0 ? "" : "." + tenth) + UNITS[unit];
    }

    public static boolean hasChineseUnit(String text) {
        if (text == null || text.isEmpty()) return false;
        char last = text.charAt(text.length() - 1);
        return last == '万' || last == '亿' || last == '兆' || last == '京';
    }
}
