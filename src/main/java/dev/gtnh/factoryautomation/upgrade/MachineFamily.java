package dev.gtnh.factoryautomation.upgrade;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Only normalize an explicit internal tier token that agrees with the registered machine's mTier. */
public final class MachineFamily {

    private static final Pattern TIER_TOKEN = Pattern.compile("(?<=\\.)tier\\.([0-9]{1,2})(?=\\.|$)");

    private MachineFamily() {}

    public static Optional<String> identify(String className, String metaName, int tier, String recipeMap) {
        if (metaName == null || className == null || tier < 0) return Optional.empty();
        Matcher matcher = TIER_TOKEN.matcher(metaName);
        if (!matcher.find() || Integer.parseInt(matcher.group(1)) != tier) return Optional.empty();
        int start = matcher.start(1);
        int end = matcher.end(1);
        if (matcher.find()) return Optional.empty();
        String series = metaName.substring(0, start) + "*" + metaName.substring(end);
        return Optional.of("machine|" + className + "|" + series + "|" + (recipeMap == null ? "" : recipeMap));
    }
}
