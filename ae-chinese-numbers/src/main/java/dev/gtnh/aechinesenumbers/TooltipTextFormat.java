package dev.gtnh.aechinesenumbers;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Converts decimal quantities in tooltip bodies before their width is measured. */
public final class TooltipTextFormat {

    private static final Pattern QUANTITY = Pattern.compile(
        "(?<![A-Za-z0-9_.,])(?:§[0-9a-fk-or])*([+-]?(?:[0-9]{1,3}(?:,[0-9]{3})+|[0-9]{5,})(?:\\.[0-9]+)?)(?![0-9.,])");

    private TooltipTextFormat() {}

    public static String formatLine(String line) {
        if (line == null || line.isEmpty() || line.endsWith("§h")) return line;
        Matcher quantities = QUANTITY.matcher(line);
        StringBuffer result = new StringBuffer();
        while (quantities.find()) {
            int end = quantities.end();
            // Keep identifiers and scientific notation intact; attached common quantity units are allowed.
            if (end < line.length() && Character.isLetter(line.charAt(end))
                && !line.substring(end)
                    .matches("(?:mB|B|L|EU|RF|FE|个|件|升)(?:[^A-Za-z].*)?"))
                continue;
            String prefix = line.substring(quantities.start(), quantities.start(1));
            quantities.appendReplacement(
                result,
                Matcher.quoteReplacement(prefix + ChineseTooltipFormat.regroup(quantities.group(1))));
        }
        quantities.appendTail(result);
        return result.toString();
    }

    public static List<String> formatLines(List<String> lines) {
        List<String> result = new ArrayList<>(lines.size());
        // The first line is normally the item name. Never rewrite its numbers.
        for (int i = 0; i < lines.size(); i++) result.add(i == 0 ? lines.get(i) : formatLine(lines.get(i)));
        return result;
    }
}
