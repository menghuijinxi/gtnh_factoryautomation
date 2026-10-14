package dev.gtnh.aechinesenumbers;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.text.DecimalFormat;
import java.text.FieldPosition;
import java.text.NumberFormat;
import java.text.ParsePosition;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Exact decimal quantities expressed in base-10,000 units, without shortening the remainder. */
public final class ChineseTooltipFormat {

    private static final String[] UNITS = { "", "万", "亿", "兆", "京" };
    private static final Pattern DECIMAL = Pattern.compile("[+-]?(?:[0-9]+|[0-9]{1,3}(?:,[0-9]{3})+)(?:\\.[0-9]+)?");
    private static final Pattern CONVERSION = Pattern.compile("%(?:%|n|s|,d)");

    private ChineseTooltipFormat() {}

    public static NumberFormat create() {
        return new UnitFormat();
    }

    public static String format(long number) {
        return regroup(Long.toString(number));
    }

    public static String format(Number number) {
        if (number instanceof BigInteger) return regroup(number.toString());
        if (number instanceof BigDecimal) return regroup(((BigDecimal) number).toPlainString());
        if (number instanceof Byte || number instanceof Short || number instanceof Integer || number instanceof Long) {
            return format(number.longValue());
        }
        double value = number.doubleValue();
        return Double.isNaN(value) || Double.isInfinite(value) ? number.toString()
            : regroup(
                BigDecimal.valueOf(value)
                    .stripTrailingZeros()
                    .toPlainString());
    }

    public static String regroup(String formattedNumber) {
        if (formattedNumber == null || !DECIMAL.matcher(formattedNumber)
            .matches()) return formattedNumber;
        int decimal = formattedNumber.indexOf('.');
        String integer = (decimal < 0 ? formattedNumber : formattedNumber.substring(0, decimal)).replace(",", "");
        String fraction = decimal < 0 ? "" : formattedNumber.substring(decimal);
        boolean signed = integer.charAt(0) == '-' || integer.charAt(0) == '+';
        String sign = signed ? integer.substring(0, 1) : "";
        String digits = signed ? integer.substring(1) : integer;
        digits = new BigInteger(digits).toString();
        if (digits.length() <= 4) return sign + digits + fraction;
        StringBuilder result = new StringBuilder(sign);
        int highest = Math.min((digits.length() - 1) / 4, UNITS.length - 1);
        int offset = 0;
        for (int unit = highest; unit >= 0; unit--) {
            int end = digits.length() - unit * 4;
            String group = new BigInteger(digits.substring(offset, end)).toString();
            if (!"0".equals(group)) result.append(group)
                .append(UNITS[unit]);
            offset = end;
        }
        // A fraction belongs to the ones group, including when the integer ends at a larger unit.
        if (!fraction.isEmpty()) {
            if (digits.endsWith("0000")) result.append('0');
            result.append(fraction);
        }
        return result.toString();
    }

    public static String formatCommaIntegers(String pattern, Object[] arguments) {
        if (!pattern.contains("%,d")) return String.format(pattern, arguments);
        Matcher conversions = CONVERSION.matcher(pattern);
        Object[] formatted = arguments.clone();
        int argument = 0;
        while (conversions.find()) {
            String conversion = conversions.group();
            if ("%%".equals(conversion) || "%n".equals(conversion)) continue;
            if ("%,d".equals(conversion)) formatted[argument] = format((Number) arguments[argument]);
            argument++;
        }
        return String.format(pattern.replace("%,d", "%s"), formatted);
    }

    /** Retains each caller's decimal precision and rounding; never changes JVM-wide formatters. */
    private static final class UnitFormat extends NumberFormat {

        private static final long serialVersionUID = 1L;
        private DecimalFormat delegate = (DecimalFormat) NumberFormat.getNumberInstance(Locale.US);

        private UnitFormat() {
            setMaximumIntegerDigits(delegate.getMaximumIntegerDigits());
            setMaximumFractionDigits(delegate.getMaximumFractionDigits());
            setMinimumIntegerDigits(delegate.getMinimumIntegerDigits());
            setMinimumFractionDigits(delegate.getMinimumFractionDigits());
            setGroupingUsed(true);
        }

        private void configure() {
            delegate.setMaximumIntegerDigits(getMaximumIntegerDigits());
            delegate.setMinimumIntegerDigits(getMinimumIntegerDigits());
            delegate.setMaximumFractionDigits(getMaximumFractionDigits());
            delegate.setMinimumFractionDigits(getMinimumFractionDigits());
            delegate.setGroupingUsed(isGroupingUsed());
            delegate.setParseIntegerOnly(isParseIntegerOnly());
        }

        @Override
        public StringBuffer format(Object number, StringBuffer output, FieldPosition position) {
            configure();
            return output.append(regroup(delegate.format(number)));
        }

        @Override
        public StringBuffer format(double number, StringBuffer output, FieldPosition position) {
            return format(Double.valueOf(number), output, position);
        }

        @Override
        public StringBuffer format(long number, StringBuffer output, FieldPosition position) {
            return format(Long.valueOf(number), output, position);
        }

        @Override
        public Number parse(String source, ParsePosition position) {
            configure();
            return delegate.parse(source, position);
        }

        @Override
        public java.math.RoundingMode getRoundingMode() {
            return delegate.getRoundingMode();
        }

        @Override
        public void setRoundingMode(java.math.RoundingMode mode) {
            delegate.setRoundingMode(mode);
        }

        @Override
        public Object clone() {
            UnitFormat copy = (UnitFormat) super.clone();
            copy.delegate = (DecimalFormat) delegate.clone();
            return copy;
        }
    }
}
