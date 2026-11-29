package com.global.ct.frameinventory.frame;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.Set;

public interface FrameStore {

    Frame save(FrameWrite write);

    FrameImportResult importGroup(FrameImportGroup group);

    Optional<Frame> findByFrameId(long frameId);

    List<Frame> findByFrameIds(Collection<Long> frameIds);

    Set<String> findKnownFormatCodes(Collection<String> formatCodes);

    List<Frame> findBatchAfter(long frameIdExclusive, int limit);

    List<FrameChange> findHistory(long frameId);

    OptionValues findOptionValues();

    record OptionValues(List<ObservedLocation> locations, List<FrameOptions.Format> formats) {
    }

    record ObservedLocation(String region, String town) {
    }
}
