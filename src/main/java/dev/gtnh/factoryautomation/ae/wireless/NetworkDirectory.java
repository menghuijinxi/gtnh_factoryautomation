package dev.gtnh.factoryautomation.ae.wireless;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** Persistent identities are independent of display numbers and transient AE grids. */
public final class NetworkDirectory {

    /** Called only for an unbound point after AE has finished joining its physical network. */
    public Entry automatic(UUID owner, boolean connected, Predicate<Entry> onSameGrid) {
        if (!connected) return null;
        for (Entry entry : entries.values()) {
            if (!redirects.containsKey(entry.id) && onSameGrid.test(entry)) return entry;
        }
        return create(owner);
    }

    public static final int MAX_NAME = 48;
    private final Map<UUID, Entry> entries = new LinkedHashMap<>();
    private final Map<Integer, UUID> numbers = new LinkedHashMap<>();
    private final Map<Location, UUID> points = new LinkedHashMap<>();
    private final Map<UUID, Set<Location>> members = new LinkedHashMap<>();
    private final Map<UUID, UUID> redirects = new LinkedHashMap<>();
    private int nextNumber = 1;

    public Entry create(UUID owner) {
        if (owner == null) throw new IllegalArgumentException("Missing network owner");
        while (numbers.containsKey(nextNumber)) nextNumber = following(nextNumber);
        Entry entry = new Entry(UUID.randomUUID(), owner, nextNumber, "");
        restore(entry);
        nextNumber = following(nextNumber);
        return entry;
    }

    private static int following(int number) {
        return number == Integer.MAX_VALUE ? 1 : number + 1;
    }

    public boolean restore(Entry entry) {
        if (entry == null || entry.id == null
            || entry.owner == null
            || entry.number <= 0
            || entries.containsKey(entry.id)
            || numbers.containsKey(entry.number)) return false;
        Entry clean = new Entry(entry.id, entry.owner, entry.number, cleanName(entry.name));
        entries.put(clean.id, clean);
        numbers.put(clean.number, clean.id);
        return true;
    }

    public Entry get(UUID id) {
        return entries.get(id);
    }

    /** Flattened redirects also cover devices in unloaded chunks and items saved before a merge. */
    public UUID resolve(UUID id) {
        UUID target = redirects.getOrDefault(id, id);
        return get(target) == null ? null : target;
    }

    public boolean redirect(UUID from, UUID to) {
        UUID target = resolve(to);
        if (get(from) == null || pointCount(from) != 0 || target == null || target.equals(from)) return false;
        redirects.replaceAll((id, previous) -> from.equals(previous) ? target : previous);
        redirects.put(from, target);
        return true;
    }

    Map<UUID, UUID> redirects() {
        return new LinkedHashMap<>(redirects);
    }

    /** Normalize saved chains once, rejecting cycles and redirects from identities that still have points. */
    void restoreRedirects(Map<UUID, UUID> saved) {
        redirects.clear();
        Map<UUID, UUID> valid = new LinkedHashMap<>();
        saved.forEach((from, to) -> { if (from != null && to != null && pointCount(from) == 0) valid.put(from, to); });
        for (UUID from : valid.keySet()) {
            Set<UUID> visited = new HashSet<>();
            UUID target = from;
            while (valid.containsKey(target) && visited.add(target)) target = valid.get(target);
            if (!valid.containsKey(target)) redirects.put(from, target);
        }
    }

    /** Runtime callers check AE permissions before changing directory metadata. */
    public boolean rename(UUID id, int number, String name) {
        Entry old = get(id);
        if (old == null || number <= 0) return false;
        UUID taken = numbers.get(number);
        if (taken != null && !taken.equals(id)) return false;
        numbers.remove(old.number);
        entries.put(id, new Entry(id, old.owner, number, cleanName(name)));
        numbers.put(number, id);
        return true;
    }

    public Collection<Entry> entries() {
        return new ArrayList<>(entries.values());
    }

    /** Membership survives chunk unloading; only breaking or rebinding a block removes its old membership. */
    public boolean track(UUID id, Location location) {
        if (get(id) == null || redirects.containsKey(id) || location == null || id.equals(points.get(location)))
            return false;
        untrack(location);
        points.put(location, id);
        members.computeIfAbsent(id, ignored -> new LinkedHashSet<>())
            .add(location);
        return true;
    }

    public boolean untrack(Location location) {
        UUID id = points.remove(location);
        if (id == null) return false;
        Set<Location> locations = members.get(id);
        locations.remove(location);
        if (locations.isEmpty()) members.remove(id);
        return true;
    }

    public int pointCount(UUID id) {
        Set<Location> locations = members.get(id);
        return locations == null ? 0 : locations.size();
    }

    public Collection<Location> locations(UUID id) {
        Set<Location> locations = members.get(id);
        return locations == null ? new ArrayList<>() : new ArrayList<>(locations);
    }

    public boolean delete(UUID id) {
        Entry entry = get(id);
        if (entry == null || pointCount(id) != 0) return false;
        entries.remove(id);
        numbers.remove(entry.number);
        // Keep migration history after manual deletion: unloaded devices must never bind a reused display number.
        return true;
    }

    public static final class Location {

        public final int dimension;
        public final int x;
        public final int y;
        public final int z;

        public Location(int dimension, int x, int y, int z) {
            this.dimension = dimension;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Location location)) return false;
            return dimension == location.dimension && x == location.x && y == location.y && z == location.z;
        }

        @Override
        public int hashCode() {
            return ((dimension * 31 + x) * 31 + y) * 31 + z;
        }
    }

    public static List<Entry> search(Collection<Entry> entries, String query) {
        String normalized = cleanName(query).toLowerCase(Locale.ROOT);
        List<Entry> result = new ArrayList<>();
        for (Entry entry : entries) {
            if (Integer.toString(entry.number)
                .contains(normalized)
                || entry.name.toLowerCase(Locale.ROOT)
                    .contains(normalized))
                result.add(entry);
        }
        result.sort(Comparator.comparingInt(entry -> entry.number));
        return result;
    }

    public static String cleanName(String name) {
        if (name == null) return "";
        StringBuilder clean = new StringBuilder();
        for (int i = 0; i < name.length() && clean.length() < MAX_NAME; i++) {
            char c = name.charAt(i);
            if (!Character.isISOControl(c) && c != '\u00a7') clean.append(c);
        }
        return clean.toString()
            .trim();
    }

    public static UUID parseId(String text) {
        try {
            if (text == null || text.length() != 36) return null;
            return UUID.fromString(text);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public static final class Entry {

        public final UUID id;
        public final UUID owner;
        public final int number;
        public final String name;

        public Entry(UUID id, UUID owner, int number, String name) {
            this.id = id;
            this.owner = owner;
            this.number = number;
            this.name = name;
        }
    }
}
