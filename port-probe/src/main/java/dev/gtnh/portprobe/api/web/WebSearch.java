package dev.gtnh.portprobe.api.web;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Shared full-pinyin/initial/mixed search. The dictionary ships locally; no service or CDN is called. */
public final class WebSearch {

    private static final Map<Character, String[]> readings = new ConcurrentHashMap<>();
    private static final Map<String, String[]> cache = java.util.Collections
        .synchronizedMap(new java.util.LinkedHashMap<String, String[]>(64, .75F, true));
    static {
        try (BufferedReader reader = new BufferedReader(
            new InputStreamReader(
                WebSearch.class.getResourceAsStream("/webaccount/pinyin.tsv"),
                StandardCharsets.UTF_8))) {
            for (String line; (line = reader.readLine()) != null;) {
                if (line.startsWith("#") || line.isEmpty()) continue;
                String[] fields = line.split("\\t", 2);
                readings.put(fields[0].charAt(0), fields[1].split(","));
            }
        } catch (Exception error) {
            throw new ExceptionInInitializerError(error);
        }
    }

    private WebSearch() {}

    public static void registerReadings(char character, String... pinyin) {
        for (String value : pinyin)
            if (!value.matches("[a-zv]{1,8}")) throw new IllegalArgumentException("invalid_pinyin");
        readings.put(character, pinyin.clone());
        cache.clear();
    }

    public static String normalize(String text) {
        return Normalizer.normalize(
            text.replaceAll("§.", "")
                .replaceAll("[üÜǖǘǚǜǕǗǙǛ]", "v"),
            Normalizer.Form.NFKD)
            .replaceAll("\\p{M}", "")
            .toLowerCase(java.util.Locale.ROOT)
            .replaceAll("[\\s'’_-]+", "");
    }

    public static boolean matches(String text, String query) {
        String needle = normalize(query);
        if (needle.isEmpty()) return true;
        String raw = normalize(text);
        if (raw.contains(needle)) return true;
        String[] variants;
        synchronized (cache) {
            variants = cache.get(raw);
            if (variants == null) {
                StringBuilder full = new StringBuilder(), shortName = new StringBuilder();
                for (char c : raw.toCharArray()) {
                    String[] read = readings.get(c);
                    String syllable = read == null ? String.valueOf(c) : read[0];
                    full.append(syllable);
                    shortName.append(read == null ? syllable : syllable.substring(0, 1));
                }
                variants = new String[] { full.toString(), shortName.toString() };
                if (cache.size() >= 8192) cache.remove(
                    cache.keySet()
                        .iterator()
                        .next());
                cache.put(raw, variants);
            }
        }
        if (variants[0].contains(needle) || variants[1].contains(needle)) return true;
        if (raw.chars()
            .noneMatch(c -> readings.containsKey((char) c))) return false;
        // Try starts only at character boundaries. Each Chinese character can match original/full/initial.
        for (int start = 0; start < raw.length(); start++)
            if (match(raw, needle, start, 0, new HashMap<Long, Boolean>())) return true;
        return false;
    }

    private static boolean match(String text, String query, int at, int q, Map<Long, Boolean> memo) {
        if (q == query.length()) return true;
        if (at == text.length()) return false;
        long key = ((long) at << 32) | q;
        Boolean found = memo.get(key);
        if (found != null) return found;
        char c = text.charAt(at);
        boolean result = query.charAt(q) == c && match(text, query, at + 1, q + 1, memo);
        String[] values = readings.get(c);
        if (!result && values != null) for (String pinyin : values) {
            if (query.startsWith(pinyin, q) && match(text, query, at + 1, q + pinyin.length(), memo)
                || query.charAt(q) == pinyin.charAt(0) && match(text, query, at + 1, q + 1, memo)) {
                result = true;
                break;
            }
        }
        memo.put(key, result);
        return result;
    }
}
