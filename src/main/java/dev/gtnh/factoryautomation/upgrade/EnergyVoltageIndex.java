package dev.gtnh.factoryautomation.upgrade;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

/** Same-amperage targets at every voltage precede any different-amperage fallback. */
final class EnergyVoltageIndex {

    private final Map<String, EnergyConnectionIndex.Rating> ratings = new HashMap<>();
    private final Map<String, Map<UpgradeDirection, List<DetectionResult>>> selections = new HashMap<>();

    EnergyVoltageIndex(Collection<EnergyConnectionIndex.Rating> registrations) {
        for (EnergyConnectionIndex.Rating rating : registrations) {
            EnergyConnectionIndex.Rating previous = ratings.putIfAbsent(rating.entry.getKey(), rating);
            if (previous != null && !previous.entry.sameRegistration(rating.entry))
                throw new IllegalArgumentException("Conflicting energy rating: " + rating.entry.getKey());
        }
        for (EnergyConnectionIndex.Rating source : ratings.values()) {
            Map<UpgradeDirection, List<DetectionResult>> directions = new EnumMap<>(UpgradeDirection.class);
            for (UpgradeDirection direction : UpgradeDirection.values())
                directions.put(direction, ordered(source, direction));
            selections.put(source.entry.getKey(), directions);
        }
    }

    private List<DetectionResult> ordered(EnergyConnectionIndex.Rating source, UpgradeDirection direction) {
        Comparator<EnergyConnectionIndex.Rating> order = Comparator
            .comparingInt((EnergyConnectionIndex.Rating target) -> target.amperes == source.amperes ? 0 : 1)
            .thenComparingLong(target -> Math.abs((long) target.voltage - source.voltage))
            .thenComparingLong(target -> Math.abs((long) target.amperes - source.amperes))
            .thenComparingInt(target -> target.amperes);
        NavigableMap<EnergyConnectionIndex.Rating, List<UpgradeEntry>> grouped = new TreeMap<>(order);
        for (EnergyConnectionIndex.Rating target : ratings.values()) {
            boolean correctDirection = direction == UpgradeDirection.UPGRADE ? target.voltage > source.voltage
                : target.voltage < source.voltage;
            if (target.kind != source.kind || !correctDirection) continue;
            grouped.computeIfAbsent(target, ignored -> new ArrayList<>())
                .add(target.entry);
        }
        List<DetectionResult> targets = new ArrayList<>();
        for (List<UpgradeEntry> candidates : grouped.values()) {
            candidates.sort(Comparator.comparing(UpgradeEntry::getKey));
            targets.add(
                new DetectionResult(
                    candidates.size() == 1 ? DetectionResult.Status.UNIQUE : DetectionResult.Status.AMBIGUOUS,
                    source.entry,
                    candidates,
                    candidates.size() == 1 ? "ordered_family" : "multiple_targets"));
        }
        return Collections.unmodifiableList(targets);
    }

    boolean contains(String key) {
        return ratings.containsKey(key);
    }

    List<DetectionResult> targets(String key, UpgradeDirection direction) {
        Map<UpgradeDirection, List<DetectionResult>> directions = selections.get(key);
        return directions == null ? Collections.emptyList() : directions.get(direction);
    }

    DetectionResult detect(String key, UpgradeDirection direction) {
        List<DetectionResult> targets = targets(key, direction);
        if (!targets.isEmpty()) return targets.get(0);
        EnergyConnectionIndex.Rating source = ratings.get(key);
        return source == null ? DetectionResult.unsupported(DetectionResult.Status.UNSUPPORTED, "not_indexed")
            : new DetectionResult(
                direction == UpgradeDirection.UPGRADE ? DetectionResult.Status.NO_HIGHER_REGISTERED
                    : DetectionResult.Status.NO_LOWER_REGISTERED,
                source.entry,
                Collections.emptyList(),
                direction == UpgradeDirection.UPGRADE ? "no_higher" : "no_lower");
    }
}
