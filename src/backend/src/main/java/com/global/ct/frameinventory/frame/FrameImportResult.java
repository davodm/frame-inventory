package com.global.ct.frameinventory.frame;

import java.util.Map;

public record FrameImportResult(Map<Long, FrameImportOutcome> outcomes) {

    public FrameImportResult {
        outcomes = Map.copyOf(outcomes);
    }
}
