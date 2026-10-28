package dev.gtnh.factoryautomation.monitor;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

/** Sparse minute history and exact totals. Quantities promote beyond long without altering machine operations. */
public final class ProductionLedger {

    public static final int RETAIN_MINUTES = 1440;

    public static final class Counts {

        public BigInteger produced = BigInteger.ZERO, consumed = BigInteger.ZERO;

        void add(boolean output, BigInteger amount) {
            if (output) produced = produced.add(amount);
            else consumed = consumed.add(amount);
        }

        void add(Counts other) {
            produced = produced.add(other.produced);
            consumed = consumed.add(other.consumed);
        }
    }

    public static final class Series {

        public final Counts total = new Counts();
        public final TreeMap<Long, Counts> minutes = new TreeMap<>();
    }

    private final Map<MonitorResource, Integer> ids = new HashMap<>();
    public final List<MonitorResource> resources = new ArrayList<>();
    private final Map<String, Map<Integer, Series>> scopes = new HashMap<>();
    public long elapsedMillis;
    public long revision;
    public long unassignedEvents;

    public int resource(MonitorResource resource) {
        Integer id = ids.get(resource);
        if (id != null) return id;
        int next = resources.size();
        resources.add(resource);
        ids.put(resource, next);
        return next;
    }

    public void record(String scope, MonitorResource resource, boolean output, long amount) {
        if (scope == null || scope.isEmpty() || resource == null || amount <= 0) return;
        Series series = scopes.computeIfAbsent(scope, ignored -> new LinkedHashMap<>())
            .computeIfAbsent(resource(resource), ignored -> new Series());
        BigInteger value = BigInteger.valueOf(amount);
        series.total.add(output, value);
        series.minutes.computeIfAbsent(elapsedMillis / 60000, ignored -> new Counts())
            .add(output, value);
        series.minutes.headMap(elapsedMillis / 60000 - RETAIN_MINUTES, false)
            .clear();
        revision++;
    }

    public Map<Integer, Series> scope(String scope) {
        return scopes.getOrDefault(scope, java.util.Collections.emptyMap());
    }

    public Counts query(Series series, int minutes) {
        if (minutes == 0) return series.total;
        Counts result = new Counts();
        // Report aligned boundaries; do not fabricate arbitrary-second accuracy from minute buckets.
        long end = elapsedMillis / 60000;
        for (Counts counts : series.minutes.subMap(Math.max(0, end - minutes), true, end, false)
            .values()) result.add(counts);
        return result;
    }

    public NBTTagCompound save() {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setLong("elapsed", elapsedMillis);
        tag.setLong("unassigned", unassignedEvents);
        NBTTagList dictionary = new NBTTagList(), rows = new NBTTagList();
        for (MonitorResource resource : resources) dictionary.appendTag(resource.save());
        for (Map.Entry<String, Map<Integer, Series>> owner : scopes.entrySet()) {
            for (Map.Entry<Integer, Series> resource : owner.getValue()
                .entrySet()) {
                NBTTagCompound row = new NBTTagCompound();
                row.setString("scope", owner.getKey());
                row.setInteger("resource", resource.getKey());
                writeCounts(row, resource.getValue().total);
                NBTTagList history = new NBTTagList();
                for (Map.Entry<Long, Counts> bucket : resource.getValue().minutes.entrySet()) {
                    if (bucket.getKey() < elapsedMillis / 60000 - RETAIN_MINUTES) continue;
                    NBTTagCompound point = new NBTTagCompound();
                    point.setLong("minute", bucket.getKey());
                    writeCounts(point, bucket.getValue());
                    history.appendTag(point);
                }
                row.setTag("minutes", history);
                rows.appendTag(row);
            }
        }
        tag.setTag("dictionary", dictionary);
        tag.setTag("rows", rows);
        return tag;
    }

    public static ProductionLedger load(NBTTagCompound tag) {
        ProductionLedger result = new ProductionLedger();
        result.elapsedMillis = Math.max(0, tag.getLong("elapsed"));
        result.unassignedEvents = Math.max(0, tag.getLong("unassigned"));
        NBTTagList dictionary = tag.getTagList("dictionary", 10), rows = tag.getTagList("rows", 10);
        for (int i = 0; i < dictionary.tagCount(); i++)
            result.resource(MonitorResource.load(dictionary.getCompoundTagAt(i)));
        for (int i = 0; i < rows.tagCount(); i++) {
            NBTTagCompound row = rows.getCompoundTagAt(i);
            int id = row.getInteger("resource");
            if (id < 0 || id >= result.resources.size())
                throw new IllegalArgumentException("Invalid monitor resource id");
            Series series = new Series();
            readCounts(row, series.total);
            NBTTagList buckets = row.getTagList("minutes", 10);
            for (int j = 0; j < buckets.tagCount(); j++) {
                NBTTagCompound point = buckets.getCompoundTagAt(j);
                Counts count = new Counts();
                readCounts(point, count);
                series.minutes.put(point.getLong("minute"), count);
            }
            result.scopes.computeIfAbsent(row.getString("scope"), ignored -> new LinkedHashMap<>())
                .put(id, series);
        }
        return result;
    }

    private static void writeCounts(NBTTagCompound tag, Counts count) {
        tag.setString("produced", count.produced.toString());
        tag.setString("consumed", count.consumed.toString());
    }

    private static void readCounts(NBTTagCompound tag, Counts count) {
        count.produced = new BigInteger(tag.getString("produced"));
        count.consumed = new BigInteger(tag.getString("consumed"));
        if (count.produced.signum() < 0 || count.consumed.signum() < 0)
            throw new IllegalArgumentException("Negative monitor count");
    }
}
