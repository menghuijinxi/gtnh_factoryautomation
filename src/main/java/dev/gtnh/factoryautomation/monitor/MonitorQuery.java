package dev.gtnh.factoryautomation.monitor;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import dev.gtnh.webaccount.NameSearch;

/** Query cached identities and aggregates. Native details are read only for the selected authorized machine. */
public final class MonitorQuery {

    public static final int PAGE_SIZE = 8;
    public static final int[] WINDOWS = { 0, 1, 10, 60, 600, 1440 };

    public static NBTTagCompound machines(MonitorData data, String scope, String search, String filter, int page,
        String selected, int dimension) {
        List<MachineDirectory.Entry> matches = new ArrayList<>();
        MonitorRuntime.watch(scope);
        for (MachineDirectory.Entry entry : data.directory.visible(scope)) {
            if (entry.facility) continue;
            if (dimension != Integer.MIN_VALUE && entry.location.dimension != dimension) continue;
            if (!NameSearch.matches(entry.name + " " + entry.location, search)) continue;
            if (!filter.equals("all")) {
                String state = MonitorRuntime.cached(entry)
                    .getString("state");
                if (!filter.equals(state)) continue;
            }
            matches.add(entry);
        }
        matches.sort(Comparator.comparing(entry -> entry.location));
        NBTTagCompound result = page(matches.size(), page);
        int start = result.getInteger("page") * PAGE_SIZE;
        NBTTagList rows = new NBTTagList();
        for (int i = start; i < Math.min(matches.size(), start + PAGE_SIZE); i++)
            rows.appendTag(MonitorRuntime.snapshot(matches.get(i), false));
        result.setTag("rows", rows);
        if (!selected.isEmpty()) {
            for (MachineDirectory.Entry entry : data.directory.visible(scope)) if (entry.id.toString()
                .equals(selected)) {
                    result.setTag("detail", MonitorRuntime.snapshot(entry, true));
                    break;
                }
        }
        return result;
    }

    public static NBTTagCompound production(MonitorData data, String scope, String search, boolean fluid, int window,
        int page, int selected) {
        ProductionLedger ledger = data.ledger;
        List<Integer> matches = new ArrayList<>();
        Map<Integer, ProductionLedger.Series> series = ledger.scope(scope);
        for (Integer id : series.keySet()) {
            MonitorResource resource = ledger.resources.get(id);
            if (resource.fluid == fluid && NameSearch.matches(resource.name() + " " + resource.registry, search))
                matches.add(id);
        }
        matches.sort(Comparator.naturalOrder());
        NBTTagCompound result = page(matches.size(), page);
        int start = result.getInteger("page") * PAGE_SIZE;
        NBTTagList rows = new NBTTagList();
        for (int i = start; i < Math.min(matches.size(), start + PAGE_SIZE); i++) {
            int id = matches.get(i);
            MonitorResource resource = ledger.resources.get(id);
            ProductionLedger.Counts counts = ledger.query(series.get(id), window);
            NBTTagCompound row = new NBTTagCompound();
            row.setInteger("resource", id);
            row.setString("name", resource.name());
            row.setString("registry", resource.registry);
            row.setBoolean("fluid", resource.fluid);
            row.setString("produced", counts.produced.toString());
            row.setString("consumed", counts.consumed.toString());
            row.setString(
                "net",
                counts.produced.subtract(counts.consumed)
                    .toString());
            if (!fluid && resource.item() != null) row.setTag(
                "icon",
                resource.item()
                    .writeToNBT(new NBTTagCompound()));
            rows.appendTag(row);
        }
        result.setTag("rows", rows);
        long end = window == 0 ? ledger.elapsedMillis : ledger.elapsedMillis / 60000 * 60000;
        long begin = window == 0 ? 0 : Math.max(0, end - window * 60000L);
        result.setLong("begin", begin);
        result.setLong("end", end);
        result.setLong("duration", end - begin);
        result.setLong("elapsed", ledger.elapsedMillis);
        result.setString("inventory", "uncovered");
        if (selected >= 0 && series.containsKey(selected)) {
            ProductionLedger.Series selectedSeries = series.get(selected);
            NBTTagCompound detail = new NBTTagCompound();
            detail.setString(
                "name",
                ledger.resources.get(selected)
                    .name());
            detail.setString("produced", ledger.query(selectedSeries, window).produced.toString());
            detail.setString("consumed", ledger.query(selectedSeries, window).consumed.toString());
            NBTTagList curve = new NBTTagList();
            // At most 60 points, explicitly aligned to the retained minute resolution.
            long last = ledger.elapsedMillis / 60000;
            int span = window == 0 ? ProductionLedger.RETAIN_MINUTES : window;
            long first = Math.max(0, last - span), step = Math.max(1, (last - first + 59) / 60);
            for (long minute = first; minute < last; minute += step) {
                BigInteger produced = BigInteger.ZERO, consumed = BigInteger.ZERO;
                for (ProductionLedger.Counts count : selectedSeries.minutes
                    .subMap(minute, true, Math.min(last, minute + step), false)
                    .values()) {
                    produced = produced.add(count.produced);
                    consumed = consumed.add(count.consumed);
                }
                NBTTagCompound point = new NBTTagCompound();
                point.setLong("minute", minute);
                point.setString("produced", produced.toString());
                point.setString("consumed", consumed.toString());
                curve.appendTag(point);
            }
            detail.setTag("curve", curve);
            detail.setLong("step", step);
            result.setTag("detail", detail);
        }
        return result;
    }

    private static NBTTagCompound page(int total, int requested) {
        NBTTagCompound result = new NBTTagCompound();
        int pages = Math.max(1, (total + PAGE_SIZE - 1) / PAGE_SIZE);
        result.setInteger("total", total);
        result.setInteger("pages", pages);
        result.setInteger("page", Math.max(0, Math.min(requested, pages - 1)));
        return result;
    }

    private MonitorQuery() {}
}
