package com.global.ct.frameinventory.importing;

import com.global.ct.frameinventory.frame.Frame;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class FrameImportPlanner {

    private FrameImportPlanner() {
    }

    public static List<List<CsvFrameReader.ValidRow>> plan(
            CsvFrameReader.Result file, Collection<Frame> currentFrames) {
        Map<Long, CsvFrameReader.ValidRow> rows = file.rows().stream()
                .filter(CsvFrameReader.ValidRow.class::isInstance)
                .map(CsvFrameReader.ValidRow.class::cast)
                .collect(java.util.stream.Collectors.toMap(
                        CsvFrameReader.ValidRow::frameId,
                        row -> row,
                        (first, ignored) -> first,
                        LinkedHashMap::new));
        DisjointSets sets = new DisjointSets(rows.keySet());
        for (CsvFrameReader.LinkGroup group : file.linkGroups()) {
            Long first = group.frameIds().stream().filter(rows::containsKey).findFirst().orElse(null);
            if (first != null) {
                group.frameIds().stream().filter(rows::containsKey).forEach(id -> sets.union(first, id));
            }
        }
        for (Frame current : currentFrames) {
            if (!rows.containsKey(current.frameId())) {
                continue;
            }
            for (long linkedId : current.linkedFrameIds()) {
                if (rows.containsKey(linkedId)) {
                    sets.union(current.frameId(), linkedId);
                }
            }
        }
        Map<Long, Long> firstImportedFrameByPeer = new HashMap<>();
        for (Frame current : currentFrames) {
            if (!rows.containsKey(current.frameId())) {
                continue;
            }
            for (long linkedId : current.linkedFrameIds()) {
                Long first = firstImportedFrameByPeer.putIfAbsent(linkedId, current.frameId());
                if (first != null) {
                    sets.union(first, current.frameId());
                }
            }
        }

        Map<Long, List<CsvFrameReader.ValidRow>> groups = new HashMap<>();
        rows.values().forEach(row -> groups
                .computeIfAbsent(sets.find(row.frameId()), ignored -> new ArrayList<>())
                .add(row));
        groups.values().forEach(group -> group.sort(Comparator.comparingLong(CsvFrameReader.ValidRow::frameId)));
        return groups.values().stream()
                .sorted(Comparator.comparingLong(group -> group.getFirst().frameId()))
                .map(List::copyOf)
                .toList();
    }

    private static final class DisjointSets {
        private final Map<Long, Long> parents = new HashMap<>();

        private DisjointSets(Set<Long> ids) {
            ids.forEach(id -> parents.put(id, id));
        }

        private long find(long id) {
            long parent = parents.get(id);
            if (parent != id) {
                parent = find(parent);
                parents.put(id, parent);
            }
            return parent;
        }

        private void union(long first, long second) {
            long firstRoot = find(first);
            long secondRoot = find(second);
            if (firstRoot != secondRoot) {
                long lower = Math.min(firstRoot, secondRoot);
                long upper = Math.max(firstRoot, secondRoot);
                parents.put(upper, lower);
            }
        }
    }
}
