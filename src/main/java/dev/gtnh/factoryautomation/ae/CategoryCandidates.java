package dev.gtnh.factoryautomation.ae;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Incremental buckets: updates and round-robin reads never walk unrelated network items. */
public final class CategoryCandidates<K, V> {

    private final Map<K, Entry<V>> entries = new HashMap<>();
    private final List<List<Entry<V>>> buckets = new ArrayList<>();

    public CategoryCandidates() {
        for (int i = 0; i < ItemCategory.values().length; i++) buckets.add(new ArrayList<>());
    }

    public void put(K key, V value, int mask) {
        mask = CategoryCardSettings.sanitize(mask);
        Entry<V> old = entries.get(key);
        if (old != null && old.mask == mask) {
            old.value = value;
            return;
        }
        remove(key);
        if (mask == 0) return;
        Entry<V> next = new Entry<>(value, mask, buckets.size());
        entries.put(key, next);
        for (int i = 0; i < buckets.size(); i++) {
            if ((mask & (1 << i)) == 0) continue;
            List<Entry<V>> bucket = buckets.get(i);
            next.positions[i] = bucket.size();
            bucket.add(next);
        }
    }

    public void remove(K key) {
        Entry<V> old = entries.remove(key);
        if (old == null) return;
        for (int i = 0; i < buckets.size(); i++) {
            if (old.positions[i] < 0) continue;
            List<Entry<V>> bucket = buckets.get(i);
            Entry<V> last = bucket.remove(bucket.size() - 1);
            if (last != old) {
                bucket.set(old.positions[i], last);
                last.positions[i] = old.positions[i];
            }
        }
    }

    public int size() {
        return entries.size();
    }

    public int selectedSize(int mask) {
        int result = 0;
        for (int i = 0; i < buckets.size(); i++) if ((mask & (1 << i)) != 0) result += buckets.get(i)
            .size();
        return result;
    }

    public V next(int mask, Cursor cursor) {
        for (int checked = 0; checked < buckets.size(); checked++) {
            int category = cursor.category;
            cursor.category = (category + 1) % buckets.size();
            List<Entry<V>> bucket = buckets.get(category);
            if ((mask & (1 << category)) == 0 || bucket.isEmpty()) continue;
            int position = cursor.positions[category] % bucket.size();
            cursor.positions[category] = (position + 1) % bucket.size();
            return bucket.get(position).value;
        }
        return null;
    }

    public void clear() {
        entries.clear();
        for (List<Entry<V>> bucket : buckets) bucket.clear();
    }

    public static final class Cursor {

        private int category;
        private final int[] positions = new int[ItemCategory.values().length];
    }

    private static final class Entry<V> {

        private V value;
        private final int mask;
        private final int[] positions;

        private Entry(V value, int mask, int count) {
            this.value = value;
            this.mask = mask;
            positions = new int[count];
            Arrays.fill(positions, -1);
        }
    }
}
