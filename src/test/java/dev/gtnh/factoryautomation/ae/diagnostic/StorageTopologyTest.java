package dev.gtnh.factoryautomation.ae.diagnostic;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.junit.Test;

public class StorageTopologyTest {

    @Test
    public void ordinarySubnetChainAndIndependentContainersAreValid() {
        assertTrue(
            StorageTopology
                .analyze(
                    "A",
                    Arrays.asList(
                        edge("ab", "A", "B", true),
                        edge("bc", "B", "C", true),
                        edge("c1", "C", "chest1", false),
                        edge("c2", "C", "chest2", false)))
                .isEmpty());
    }

    @Test
    public void twoDifferentInterfacesOnTheSameSubnetAreRepeatedPaths() {
        List<StorageTopology.Finding> result = StorageTopology
            .analyze("A", Arrays.asList(edge("interface1", "A", "B", true), edge("interface2", "A", "B", true)));
        assertEquals(1, result.size());
        assertEquals("network", result.get(0).reason);
        assertEquals(Arrays.asList("interface1", "interface2"), ids(result.get(0)));
    }

    @Test
    public void repeatedPhysicalInventoryFindsBothFaces() {
        List<StorageTopology.Finding> result = StorageTopology.analyze(
            "A",
            Arrays.asList(edge("west", "A", "0:4:64:3item", false), edge("east", "A", "0:4:64:3item", false)));
        assertEquals("inventory", result.get(0).reason);
        assertEquals(Arrays.asList("west", "east"), ids(result.get(0)));
    }

    @Test
    public void diamondsHighlightBothBranchesWithoutTheirNormalSharedPrefix() {
        List<StorageTopology.Finding> result = StorageTopology.analyze(
            "root",
            Arrays.asList(
                edge("normal", "root", "A", true),
                edge("ab", "A", "B", true),
                edge("ac", "A", "C", true),
                edge("bd", "B", "D", true),
                edge("cd", "C", "D", true),
                edge("dChest", "D", "chest", false)));
        assertEquals(1, result.size());
        assertEquals(Arrays.asList("ab", "bd", "ac", "cd"), ids(result.get(0)));
    }

    @Test
    public void indirectInventoryOverlapIsFoundAcrossDifferentSubnetBranches() {
        List<StorageTopology.Finding> result = StorageTopology.analyze(
            "A",
            Arrays.asList(
                edge("ab", "A", "B", true),
                edge("ac", "A", "C", true),
                edge("bChest", "B", "chest", false),
                edge("cChest", "C", "chest", false)));
        assertEquals("inventory", result.get(0).reason);
        assertEquals(Arrays.asList("ab", "bChest", "ac", "cChest"), ids(result.get(0)));
    }

    @Test
    public void cycleExcludesTheUnrelatedEntryPathAndTerminates() {
        List<StorageTopology.Finding> result = StorageTopology.analyze(
            "root",
            Arrays.asList(edge("normal", "root", "A", true), edge("ab", "A", "B", true), edge("ba", "B", "A", true)));
        assertEquals(1, result.size());
        assertEquals("cycle", result.get(0).reason);
        assertEquals(Arrays.asList("ab", "ba"), ids(result.get(0)));
        assertEquals(
            "cycle",
            StorageTopology.analyze("A", Arrays.asList(edge("self", "A", "A", true)))
                .get(0).reason);
    }

    @Test
    public void separateStorageChannelsAndUnreachableNetworksAreNotCombined() {
        assertTrue(
            StorageTopology
                .analyze(
                    "Aitem",
                    Arrays.asList(
                        edge("items", "Aitem", "chestitem", false),
                        edge("fluids", "Afluid", "chestfluid", false),
                        edge("other", "Bitem", "chestitem", false)))
                .isEmpty());
    }

    @Test
    public void largeChainIsIterativeAndParallelEntriesDoNotExpandEveryPath() {
        List<StorageTopology.Edge> edges = new ArrayList<>();
        for (int i = 0; i < 255; i++) edges.add(edge("link" + i, "N" + i, "N" + (i + 1), true));
        for (int i = 0; i < 1000; i++) edges.add(edge("extra" + i, "N0", "N255", true));
        List<StorageTopology.Finding> result = StorageTopology.analyze("N0", edges);
        assertEquals(1000, result.size());
        assertEquals(
            129,
            StorageTopology.analyze("N0", edges, 129)
                .size());
    }

    @Test
    public void cycleAmongAlternateBranchesIsNotMistakenForOnlyADiamond() {
        List<StorageTopology.Finding> result = StorageTopology.analyze(
            "A",
            Arrays.asList(
                edge("ab", "A", "B", true),
                edge("ac", "A", "C", true),
                edge("bc", "B", "C", true),
                edge("cb", "C", "B", true)));
        assertTrue(
            result.stream()
                .anyMatch(
                    finding -> finding.reason.equals("cycle") && ids(finding).containsAll(Arrays.asList("bc", "cb"))));
    }

    private static StorageTopology.Edge edge(String id, String source, String target, boolean network) {
        return new StorageTopology.Edge(id, source, target, network);
    }

    private static List<String> ids(StorageTopology.Finding finding) {
        return finding.buses.stream()
            .map(edge -> edge.id)
            .collect(Collectors.toList());
    }
}
