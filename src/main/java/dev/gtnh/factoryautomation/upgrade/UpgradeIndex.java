package dev.gtnh.factoryautomation.upgrade;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;

/** Immutable snapshot built once after mod registration, queried without scanning registries again. */
public final class UpgradeIndex {

    private final Map<String, UpgradeEntry> entries = new HashMap<>();
    private final Map<String, NavigableMap<Integer, List<UpgradeEntry>>> families = new HashMap<>();
    private final Set<String> equivalentFamilies;

    public UpgradeIndex(Collection<UpgradeEntry> registrations) {
        this(registrations, Collections.emptySet());
    }

    /** Only explicitly verified structural families may treat same-grade variants as substitutes. */
    public UpgradeIndex(Collection<UpgradeEntry> registrations, Set<String> equivalentFamilies) {
        this.equivalentFamilies = new HashSet<>(equivalentFamilies);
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
        return detect(key, UpgradeDirection.UPGRADE);
    }

    public DetectionResult detect(String key, UpgradeDirection direction) {
        UpgradeEntry source = entries.get(key);
        if (source == null) {
            return DetectionResult.unsupported(DetectionResult.Status.UNSUPPORTED, "not_indexed");
        }
        NavigableMap<Integer, List<UpgradeEntry>> family = families.get(source.getFamily());
        Map.Entry<Integer, List<UpgradeEntry>> next = direction == UpgradeDirection.UPGRADE
            ? family.higherEntry(source.getTier())
            : family.lowerEntry(source.getTier());
        if (next == null) {
            return new DetectionResult(
                direction == UpgradeDirection.UPGRADE ? DetectionResult.Status.NO_HIGHER_REGISTERED
                    : DetectionResult.Status.NO_LOWER_REGISTERED,
                source,
                Collections.emptyList(),
                direction == UpgradeDirection.UPGRADE ? "no_higher" : "no_lower");
        }
        return result(source, next.getValue());
    }

    /** Registered grades in the requested direction, nearest first; never includes peers or another family. */
    public List<DetectionResult> targets(String key, UpgradeDirection direction) {
        UpgradeEntry source = entries.get(key);
        if (source == null) return Collections.emptyList();
        NavigableMap<Integer, List<UpgradeEntry>> family = families.get(source.getFamily());
        NavigableMap<Integer, List<UpgradeEntry>> ordered = direction == UpgradeDirection.UPGRADE
            ? family.tailMap(source.getTier(), false)
            : family.headMap(source.getTier(), false)
                .descendingMap();
        List<DetectionResult> targets = new ArrayList<>();
        for (List<UpgradeEntry> variants : ordered.values()) targets.add(result(source, variants));
        return Collections.unmodifiableList(targets);
    }

    private DetectionResult result(UpgradeEntry source, List<UpgradeEntry> candidates) {
        if (equivalentFamilies.contains(source.getFamily())) {
            return new DetectionResult(DetectionResult.Status.EQUIVALENT, source, candidates, "equivalent_grade");
        }
        return new DetectionResult(
            candidates.size() == 1 ? DetectionResult.Status.UNIQUE : DetectionResult.Status.AMBIGUOUS,
            source,
            candidates,
            candidates.size() == 1 ? "ordered_family" : "multiple_targets");
    }
}
