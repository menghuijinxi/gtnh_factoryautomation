package dev.gtnh.factoryautomation.upgrade;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

/** Immutable snapshot built once after mod registration, queried without scanning registries again. */
public final class UpgradeIndex {

    private final Map<String, UpgradeEntry> entries = new HashMap<>();
    private final Map<String, NavigableMap<Integer, List<UpgradeEntry>>> families = new HashMap<>();

    public UpgradeIndex(Collection<UpgradeEntry> registrations) {
        for (UpgradeEntry entry : registrations) {
            UpgradeEntry existing = entries.get(entry.getKey());
            if (existing != null) {
                if (!existing.sameRegistration(entry)) {
                    throw new IllegalArgumentException("Conflicting upgrade registration: " + entry.getKey());
                }
                continue;
            }
            entries.put(entry.getKey(), entry);
            families.computeIfAbsent(entry.getFamily(), key -> new TreeMap<>())
                .computeIfAbsent(entry.getTier(), tier -> new ArrayList<>())
                .add(entry);
        }
        for (NavigableMap<Integer, List<UpgradeEntry>> family : families.values()) {
            for (List<UpgradeEntry> variants : family.values()) {
                variants.sort(Comparator.comparing(UpgradeEntry::getKey));
            }
        }
    }

    public boolean contains(String key) {
        return entries.containsKey(key);
    }

    public int size() {
        return entries.size();
    }

    public int familyCount() {
        return families.size();
    }

    public DetectionResult detect(String key) {
        UpgradeEntry source = entries.get(key);
        if (source == null) {
            return DetectionResult.unsupported(DetectionResult.Status.UNSUPPORTED, "not_indexed");
        }
        Map.Entry<Integer, List<UpgradeEntry>> next = families.get(source.getFamily())
            .higherEntry(source.getTier());
        if (next == null) {
            return new DetectionResult(
                DetectionResult.Status.NO_HIGHER_REGISTERED,
                source,
                Collections.emptyList(),
                "no_higher");
        }
        List<UpgradeEntry> candidates = next.getValue();
        return new DetectionResult(
            candidates.size() == 1 ? DetectionResult.Status.UNIQUE : DetectionResult.Status.AMBIGUOUS,
            source,
            candidates,
            candidates.size() == 1 ? "ordered_family" : "multiple_targets");
    }
}
