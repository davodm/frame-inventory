package com.global.ct.frameinventory.importing;

import com.global.ct.frameinventory.importing.CsvFrameReader.LinkGroup;
import com.global.ct.frameinventory.importing.CsvFrameReader.ValidRow;
import com.global.ct.frameinventory.importing.CsvFrameRowMapper.RowDraft;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

final class CsvFrameLinkGroups {

    private CsvFrameLinkGroups() {
    }

    static void applyLinkRules(List<RowDraft> drafts, Map<Long, Set<Long>> existingLinks) {
        int previousIssueCount;
        do {
            previousIssueCount = issueCount(drafts);
            Map<Long, RowDraft> validById = validRowsById(drafts);
            Set<Long> rejectedIds = drafts.stream()
                    .filter(draft -> !draft.issues.isEmpty())
                    .map(draft -> draft.frameId)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toSet());
            for (RowDraft draft : validById.values()) {
                Set<Long> desired = draft.validValue.linkedFrameIds();
                for (long linkedId : desired) {
                    if (!existingLinks.containsKey(linkedId) && !validById.containsKey(linkedId)) {
                        draft.issue("linked_frame_ids", "LINKED_FRAME_NOT_FOUND",
                                "each linked frame must exist or be valid in this file");
                    }
                }
                Set<Long> current = existingLinks.getOrDefault(draft.frameId, Set.of());
                if (changesRejectedLink(current, desired, rejectedIds)) {
                    draft.issue("linked_frame_ids", "LINKED_FRAME_REJECTED",
                            "links cannot be changed on a frame whose row was rejected");
                }
            }

            validById = validRowsById(drafts);
            Set<LinkPair> checked = new HashSet<>();
            for (RowDraft draft : validById.values()) {
                for (long linkedId : draft.validValue.linkedFrameIds()) {
                    RowDraft peer = validById.get(linkedId);
                    LinkPair pair = LinkPair.of(draft.frameId, linkedId);
                    if (peer != null && checked.add(pair)
                            && !peer.validValue.linkedFrameIds().contains(draft.frameId)) {
                        draft.issue("linked_frame_ids", "INCONSISTENT_LINKS",
                                "in-file linked frames must declare each other");
                        peer.issue("linked_frame_ids", "INCONSISTENT_LINKS",
                                "in-file linked frames must declare each other");
                    }
                }
            }
        } while (issueCount(drafts) > previousIssueCount);
    }

    private static boolean changesRejectedLink(Set<Long> current, Set<Long> desired, Set<Long> rejectedIds) {
        return desired.stream().anyMatch(id -> rejectedIds.contains(id) && !current.contains(id))
                || current.stream().anyMatch(id -> rejectedIds.contains(id) && !desired.contains(id));
    }

    private static int issueCount(List<RowDraft> drafts) {
        return drafts.stream().mapToInt(draft -> draft.issues.size()).sum();
    }

    private static Map<Long, RowDraft> validRowsById(List<RowDraft> drafts) {
        return drafts.stream()
                .filter(draft -> draft.frameId != null)
                .filter(draft -> draft.validValue != null)
                .filter(draft -> draft.issues.isEmpty())
                .collect(Collectors.toMap(
                        draft -> draft.frameId,
                        Function.identity(),
                        (first, ignored) -> first,
                        LinkedHashMap::new));
    }

    static List<LinkGroup> linkGroups(List<ValidRow> rows) {
        Map<Long, Set<Long>> graph = new LinkedHashMap<>();
        for (ValidRow row : rows) {
            graph.computeIfAbsent(row.frameId(), ignored -> new LinkedHashSet<>());
            for (long linkedId : row.linkedFrameIds()) {
                graph.computeIfAbsent(row.frameId(), ignored -> new LinkedHashSet<>()).add(linkedId);
                graph.computeIfAbsent(linkedId, ignored -> new LinkedHashSet<>()).add(row.frameId());
            }
        }

        List<LinkGroup> groups = new ArrayList<>();
        Set<Long> visited = new HashSet<>();
        for (long frameId : graph.keySet()) {
            if (!visited.add(frameId)) {
                continue;
            }
            Set<Long> group = new LinkedHashSet<>();
            ArrayDeque<Long> pending = new ArrayDeque<>();
            pending.add(frameId);
            while (!pending.isEmpty()) {
                long current = pending.removeFirst();
                group.add(current);
                for (long neighbour : graph.getOrDefault(current, Set.of())) {
                    if (visited.add(neighbour)) {
                        pending.addLast(neighbour);
                    }
                }
            }
            groups.add(new LinkGroup(group));
        }
        return List.copyOf(groups);
    }

    private record LinkPair(long lowerId, long upperId) {
        private static LinkPair of(long firstId, long secondId) {
            return firstId < secondId
                    ? new LinkPair(firstId, secondId)
                    : new LinkPair(secondId, firstId);
        }
    }
}
