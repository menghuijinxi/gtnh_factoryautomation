package dev.gtnh.factoryautomation.ae.diagnostic;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Checks read paths, without asking a storage inventory to simulate or extract any items. */
public final class StorageTopology {

    public static final class Edge {

        public final String id;
        public final String from;
        public final String target;
        public final boolean network;

        public Edge(String id, String from, String target, boolean network) {
            this.id = id;
            this.from = from;
            this.target = target;
            this.network = network;
        }
    }

    public static final class Finding {

        public final String reason;
        public final List<Edge> buses;

        private Finding(String reason, List<Edge> first, List<Edge> second) {
            this.reason = reason;
            Map<String, Edge> affected = new LinkedHashMap<>();
            int common = 0;
            while (common < first.size() && common < second.size()
                && first.get(common).id.equals(second.get(common).id)) common++;
            for (Edge edge : first.subList(common, first.size())) affected.put(edge.id, edge);
            for (Edge edge : second.subList(common, second.size())) affected.put(edge.id, edge);
            buses = Collections.unmodifiableList(new ArrayList<>(affected.values()));
        }
    }

    public static List<Finding> analyze(String root, List<Edge> edges) {
        return analyze(root, edges, Integer.MAX_VALUE);
    }

    public static List<Finding> analyze(String root, List<Edge> edges, int limit) {
        Map<String, List<Edge>> outgoing = new HashMap<>();
        for (Edge edge : edges) outgoing.computeIfAbsent(edge.from, key -> new ArrayList<>())
            .add(edge);
        List<Finding> findings = new ArrayList<>();
        Set<String> reported = new LinkedHashSet<>();
        Set<String> closingEdges = cycles(root, outgoing, findings, reported, limit);
        Map<String, List<Edge>> reached = new HashMap<>();
        reached.put(root, Collections.emptyList());
        Deque<String> pending = new ArrayDeque<>();
        pending.add(root);
        while (!pending.isEmpty()) {
            if (findings.size() >= limit) break;
            String source = pending.removeFirst();
            List<Edge> prefix = reached.get(source);
            for (Edge edge : outgoing.getOrDefault(source, Collections.emptyList())) {
                if (findings.size() >= limit) break;
                if (closingEdges.contains(edge.id)) continue;
                List<Edge> path = new ArrayList<>(prefix);
                path.add(edge);
                int cycle = -1;
                if (edge.network) {
                    for (int i = 0; i < path.size(); i++) {
                        if (path.get(i).from.equals(edge.target)) {
                            cycle = i;
                            break;
                        }
                    }
                }
                if (cycle >= 0) {
                    add(findings, reported, "cycle", Collections.emptyList(), path.subList(cycle, path.size()));
                    continue;
                }
                String targetKey = edge.network ? edge.target : "inventory:" + edge.target;
                List<Edge> first = reached.putIfAbsent(targetKey, path);
                if (first == null) {
                    if (edge.network) pending.addLast(edge.target);
                } else if (!first.get(first.size() - 1).id.equals(edge.id)) {
                    add(findings, reported, edge.network ? "network" : "inventory", first, path);
                }
            }
        }
        return findings;
    }

    private static Set<String> cycles(String root, Map<String, List<Edge>> outgoing, List<Finding> findings,
        Set<String> reported, int limit) {
        Set<String> closing = new LinkedHashSet<>();
        Set<String> done = new LinkedHashSet<>();
        Map<String, Integer> active = new HashMap<>();
        List<Edge> path = new ArrayList<>();
        Deque<Frame> stack = new ArrayDeque<>();
        active.put(root, 0);
        stack.push(
            new Frame(
                root,
                outgoing.getOrDefault(root, Collections.emptyList())
                    .iterator()));
        while (!stack.isEmpty()) {
            if (findings.size() >= limit) break;
            Frame frame = stack.peek();
            if (!frame.edges.hasNext()) {
                stack.pop();
                active.remove(frame.node);
                done.add(frame.node);
                if (!path.isEmpty()) path.remove(path.size() - 1);
                continue;
            }
            Edge edge = frame.edges.next();
            if (!edge.network) continue;
            Integer start = active.get(edge.target);
            if (start != null) {
                List<Edge> loop = new ArrayList<>(path.subList(start, path.size()));
                loop.add(edge);
                add(findings, reported, "cycle", Collections.emptyList(), loop);
                closing.add(edge.id);
            } else if (!done.contains(edge.target)) {
                path.add(edge);
                active.put(edge.target, path.size());
                stack.push(
                    new Frame(
                        edge.target,
                        outgoing.getOrDefault(edge.target, Collections.emptyList())
                            .iterator()));
            }
        }
        return closing;
    }

    private static final class Frame {

        private final String node;
        private final Iterator<Edge> edges;

        private Frame(String node, Iterator<Edge> edges) {
            this.node = node;
            this.edges = edges;
        }
    }

    private static void add(List<Finding> findings, Set<String> reported, String reason, List<Edge> first,
        List<Edge> second) {
        Finding finding = new Finding(reason, first, second);
        List<String> ids = new ArrayList<>();
        for (Edge bus : finding.buses) ids.add(bus.id);
        Collections.sort(ids);
        if (!ids.isEmpty() && reported.add(reason + ids)) findings.add(finding);
    }

    private StorageTopology() {}
}
