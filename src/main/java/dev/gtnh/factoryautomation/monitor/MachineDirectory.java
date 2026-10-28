package dev.gtnh.factoryautomation.monitor;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

/** Persistent identities and ownership. Contains no world, tile, player, or client references. */
public final class MachineDirectory {

    public static final class Entry {

        public final MachineLocation location;
        public UUID id;
        public String type, name, scope;
        public long lastSeen;
        public boolean online, facility;

        private Entry(MachineLocation location, UUID id, String type, String name, String scope) {
            this.location = location;
            this.id = id;
            this.type = type;
            this.name = name;
            this.scope = scope;
        }

        public NBTTagCompound save() {
            NBTTagCompound tag = location.save();
            tag.setString("id", id.toString());
            tag.setString("type", type);
            tag.setString("name", name);
            tag.setString("scope", scope);
            tag.setLong("seen", lastSeen);
            tag.setBoolean("facility", facility);
            return tag;
        }
    }

    private final Map<MachineLocation, Entry> entries = new LinkedHashMap<>();
    private final Map<String, Set<MachineLocation>> chunks = new HashMap<>(), owners = new HashMap<>();
    public long revision;

    public Entry get(MachineLocation location) {
        return entries.get(location);
    }

    public Entry discover(MachineLocation location, String type, String name, String initialScope, boolean replaced,
        long now) {
        Entry entry = entries.get(location);
        if (entry != null && replaced) {
            remove(location);
            entry = null;
        }
        if (entry == null) {
            entry = new Entry(location, UUID.randomUUID(), type, name, initialScope);
            entries.put(location, entry);
            index(chunks, location.chunk(), location);
            index(owners, initialScope, location);
            revision++;
        } else {
            if (!entry.type.equals(type) || !entry.name.equals(name)) revision++;
            entry.type = type;
            entry.name = name;
            if (entry.scope.isEmpty() && !initialScope.isEmpty()) assign(entry, initialScope);
        }
        if (!entry.online) revision++;
        entry.online = true;
        entry.lastSeen = now;
        return entry;
    }

    public void remove(MachineLocation location) {
        Entry entry = entries.remove(location);
        if (entry == null) return;
        unindex(chunks, location.chunk(), location);
        unindex(owners, entry.scope, location);
        revision++;
    }

    public void dormant(String chunk) {
        for (MachineLocation location : positions(chunks, chunk)) {
            Entry entry = entries.get(location);
            if (entry.online) {
                entry.online = false;
                revision++;
            }
        }
    }

    public void migratePersonal(String personal, String team) {
        if (personal.equals(team) || !personal.startsWith("p:") || !team.startsWith("t:")) return;
        // Runs on the server thread as one ownership change; statistics never observe a half-migrated index.
        for (MachineLocation location : new ArrayList<>(positions(owners, personal)))
            assign(entries.get(location), team);
    }

    private void assign(Entry entry, String scope) {
        unindex(owners, entry.scope, entry.location);
        entry.scope = scope;
        index(owners, scope, entry.location);
        revision++;
    }

    public Collection<Entry> visible(String scope) {
        if (scope.isEmpty()) return Collections.emptyList();
        Collection<Entry> result = new ArrayList<>();
        for (MachineLocation location : positions(owners, scope)) result.add(entries.get(location));
        return result;
    }

    public Set<MachineLocation> chunk(String chunk) {
        return new LinkedHashSet<>(positions(chunks, chunk));
    }

    public NBTTagList save() {
        NBTTagList result = new NBTTagList();
        for (Entry entry : entries.values()) result.appendTag(entry.save());
        return result;
    }

    public static MachineDirectory load(NBTTagList rows) {
        MachineDirectory result = new MachineDirectory();
        for (int i = 0; i < rows.tagCount(); i++) {
            NBTTagCompound tag = rows.getCompoundTagAt(i);
            Entry entry = result.discover(
                MachineLocation.load(tag),
                tag.getString("type"),
                tag.getString("name"),
                tag.getString("scope"),
                false,
                tag.getLong("seen"));
            entry.id = UUID.fromString(tag.getString("id"));
            entry.facility = tag.getBoolean("facility");
            entry.online = false;
        }
        return result;
    }

    private static Set<MachineLocation> positions(Map<String, Set<MachineLocation>> index, String key) {
        return index.getOrDefault(key, Collections.emptySet());
    }

    private static void index(Map<String, Set<MachineLocation>> index, String key, MachineLocation location) {
        index.computeIfAbsent(key, ignored -> new LinkedHashSet<>())
            .add(location);
    }

    private static void unindex(Map<String, Set<MachineLocation>> index, String key, MachineLocation location) {
        Set<MachineLocation> values = index.get(key);
        if (values != null && values.remove(location) && values.isEmpty()) index.remove(key);
    }
}
