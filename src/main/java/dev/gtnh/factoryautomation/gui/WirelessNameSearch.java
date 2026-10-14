package dev.gtnh.factoryautomation.gui;

import java.lang.reflect.Method;
import java.util.Locale;
import java.util.function.BiPredicate;

import dev.gtnh.factoryautomation.FactoryAutomation;

/** Optional client-side bridge to the installed NECH API; no pinyin engine or dictionary is bundled. */
public final class WirelessNameSearch {

    private WirelessNameSearch() {}

    public static boolean matches(String name, String query) {
        return Holder.matcher.test(name, query);
    }

    static BiPredicate<String, String> resolve(ClassLoader loader) {
        try {
            Class<?> api = Class.forName("com.asdflj.nech.API", true, loader);
            Object instance = api.getField("INSTANCE")
                .get(null);
            Method contains = api.getMethod("contains", String.class, String.class);
            return new BiPredicate<String, String>() {

                private boolean available = true;

                @Override
                public boolean test(String name, String query) {
                    String text = name.toLowerCase(Locale.ROOT);
                    String input = query.toLowerCase(Locale.ROOT);
                    if (text.contains(input)) return true;
                    if (available) {
                        try {
                            return (Boolean) contains.invoke(instance, text, input);
                        } catch (ReflectiveOperationException | LinkageError error) {
                            available = false;
                            FactoryAutomation.LOG
                                .warn("NECH wireless name search is unavailable; using text search", error);
                        }
                    }
                    return false;
                }
            };
        } catch (ClassNotFoundException ignored) {
            return WirelessNameSearch::literal;
        } catch (ReflectiveOperationException | LinkageError error) {
            FactoryAutomation.LOG.warn("Could not connect wireless name search to NECH", error);
            return WirelessNameSearch::literal;
        }
    }

    private static boolean literal(String name, String query) {
        return name.toLowerCase(Locale.ROOT)
            .contains(query.toLowerCase(Locale.ROOT));
    }

    private static final class Holder {

        private static final BiPredicate<String, String> matcher = resolve(WirelessNameSearch.class.getClassLoader());
    }
}
