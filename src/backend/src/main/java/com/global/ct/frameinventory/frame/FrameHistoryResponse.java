package com.global.ct.frameinventory.frame;

import java.time.Instant;
import java.util.List;

record FrameHistoryResponse(List<Item> items, String nextCursor) {

    static FrameHistoryResponse from(FrameHistoryQuery query, List<FrameChange> changes) {
        boolean hasNext = changes.size() > query.limit();
        List<FrameChange> page = hasNext ? changes.subList(0, query.limit()) : changes;
        String nextCursor = hasNext ? query.cursorAfter(page.getLast()) : null;
        return new FrameHistoryResponse(page.stream().map(Item::from).toList(), nextCursor);
    }

    record Item(
            long id,
            long frameId,
            long frameVersion,
            FrameChangeType type,
            FrameChangeSource source,
            String actor,
            Instant changedAt,
            Long importJobId,
            List<Diff> fieldChanges) {

        private static Item from(FrameChange change) {
            return new Item(change.id(), change.frameId(), change.frameVersion(), change.type(), change.source(),
                    change.actor(), change.changedAt(), change.importJobId(),
                    change.fieldChanges().stream().map(Diff::from).toList());
        }
    }

    record Diff(String field, String label, String from, String to) {

        private static Diff from(FieldChange change) {
            return new Diff(change.field(), change.label(), change.from(), change.to());
        }
    }
}
