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

/** Precomputed opposite-connection targets, ordered by voltage and then rated amperage. */
final class EnergyConnectionIndex {

    static final class Rating {

        final UpgradeEntry entry;
        final EnergyHatchFamily.Kind kind;
        final int voltage;
        final int amperes;

        Rating(String key, EnergyHatchFamily.Kind kind, int voltage, int amperes, String voltageName) {
            entry = EnergyHatchFamily.entry(key, kind, voltage, amperes, EnergyUpgradeAxis.VOLTAGE, voltageName);
            this.kind = kind;
            this.voltage = voltage;
            this.amperes = amperes;
        }
    }

    private final Map<String, Rating> ratings = new HashMap<>();
    private final Map<String, List<DetectionResult>> selections = new HashMap<>();

    EnergyConnectionIndex(Collection<Rating> registrations) {
        for (Rating rating : registrations) {
            Rating previous = ratings.putIfAbsent(rating.entry.getKey(), rating);
            if (previous != null && !previous.entry.sameRegistration(rating.entry))
                throw new IllegalArgumentException("Conflicting energy rating: " + rating.entry.getKey());
        }
        Comparator<Rating> order = Comparator.comparingInt((Rating rating) -> rating.voltage)
            .thenComparingInt(rating -> rating.amperes);
        for (Rating source : ratings.values()) {
            NavigableMap<Rating, List<UpgradeEntry>> grouped = new TreeMap<>(order);
            for (Rating target : ratings.values()) {
                if (!EnergyHatchFamily.oppositeConnection(source.kind, target.kind) || target.voltage < source.voltage
                    || target.amperes < source.amperes) continue;
                grouped.computeIfAbsent(target, ignored -> new ArrayList<>())
                    .add(target.entry);
            }
            List<DetectionResult> ordered = new ArrayList<>();
            for (List<UpgradeEntry> candidates : grouped.values()) {
                candidates.sort(Comparator.comparing(UpgradeEntry::getKey));
                ordered.add(
                    new DetectionResult(
                        candidates.size() == 1 ? DetectionResult.Status.UNIQUE : DetectionResult.Status.AMBIGUOUS,
                        source.entry,
                        candidates,
                        candidates.size() == 1 ? "connection_target" : "multiple_targets"));
            }
            selections.put(source.entry.getKey(), Collections.unmodifiableList(ordered));
        }
    }

    boolean contains(String key) {
        return ratings.containsKey(key);
    }

    List<DetectionResult> targets(String key) {
        return selections.getOrDefault(key, Collections.emptyList());
    }

    DetectionResult detect(String key) {
        List<DetectionResult> targets = targets(key);
        if (!targets.isEmpty()) return targets.get(0);
        Rating source = ratings.get(key);
        return source == null ? DetectionResult.unsupported(DetectionResult.Status.UNSUPPORTED, "not_indexed")
            : new DetectionResult(
                DetectionResult.Status.NO_CONNECTION_REGISTERED,
                source.entry,
                Collections.emptyList(),
                "no_connection");
    }
}
