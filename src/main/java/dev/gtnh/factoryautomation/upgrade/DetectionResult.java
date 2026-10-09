package dev.gtnh.factoryautomation.upgrade;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Detection is advisory; even UNIQUE does not authorize a world replacement. */
public final class DetectionResult {

    public enum Status {
        UNIQUE,
        AMBIGUOUS,
        NO_HIGHER_REGISTERED,
        UNKNOWN_FAMILY,
        UNSUPPORTED,
        UNLOADED,
        NO_LOWER_REGISTERED,
        EQUIVALENT,
        NO_CONNECTION_REGISTERED
    }

    private final Status status;
    private final UpgradeEntry source;
    private final List<UpgradeEntry> candidates;
    private final String reasonKey;

    public DetectionResult(Status status, UpgradeEntry source, List<UpgradeEntry> candidates, String reasonKey) {
        this.status = status;
        this.source = source;
        this.candidates = Collections.unmodifiableList(new ArrayList<>(candidates));
        this.reasonKey = reasonKey;
    }

    public static DetectionResult unsupported(Status status, String reasonKey) {
        return new DetectionResult(status, null, Collections.emptyList(), reasonKey);
    }

    public boolean hasUsableTargets() {
        return status == Status.UNIQUE || status == Status.EQUIVALENT;
    }

    public Status getStatus() {
        return status;
    }

    public UpgradeEntry getSource() {
        return source;
    }

    public List<UpgradeEntry> getCandidates() {
        return candidates;
    }

    public String getReasonKey() {
        return reasonKey;
    }

    public boolean skipsTier() {
        return source != null && !candidates.isEmpty()
            && Math.abs(
                (long) candidates.get(0)
                    .getTier() - source.getTier())
                > 1;
    }
}
