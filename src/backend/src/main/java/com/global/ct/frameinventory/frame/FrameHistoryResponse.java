package com.global.ct.frameinventory.frame;

import java.time.Instant;
import java.util.List;

record FrameHistoryResponse(List<Item> items, String nextCursor) {

    static FrameHistoryResponse from(FrameService.HistoryPage page) {
        return new FrameHistoryResponse(page.items().stream().map(Item::from).toList(), page.nextCursor());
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
