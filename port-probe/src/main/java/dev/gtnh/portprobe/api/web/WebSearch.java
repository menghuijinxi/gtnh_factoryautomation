package dev.gtnh.portprobe.api.web;

import dev.gtnh.webaccount.NameSearch;

/** Compatibility facade for the game/web shared local search implementation. */
public final class WebSearch {

    public static void registerReadings(char character, String... pinyin) {
        NameSearch.registerReadings(character, pinyin);
    }

    public static String normalize(String text) {
        return NameSearch.normalize(text);
    }

    public static boolean matches(String text, String query) {
        return NameSearch.matches(text, query);
    }

    private WebSearch() {}
}
