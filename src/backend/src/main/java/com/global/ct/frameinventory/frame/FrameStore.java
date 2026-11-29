package com.global.ct.frameinventory.frame;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface FrameStore {

    Frame save(FrameWrite write);

    FrameImportResult importGroup(FrameImportGroup group);

    Optional<Frame> findByFrameId(long frameId);

    boolean existsByFrameId(long frameId);

    List<Frame> findByFrameIds(Collection<Long> frameIds);

    Set<String> findFormatCodes();

    List<Frame> findBatchAfter(long frameIdExclusive, int limit);

    List<FrameVersion> findVersions();

    List<FrameChange> findHistory(long frameId);

    List<FrameChange> findHistory(long frameId, FrameChangeSource source, HistoryPosition before, int limit);

    OptionValues findOptionValues();

    record HistoryPosition(Instant changedAt, long id) {
    }

    record OptionValues(List<ObservedLocation> locations, List<FrameOptions.Format> formats) {
    }

    record ObservedLocation(String region, String town) {
    }
}
